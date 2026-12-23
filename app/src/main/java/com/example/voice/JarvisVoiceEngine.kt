package com.example.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.core.JarvisSettings
import com.example.core.PronunciationSanitizer
import com.example.core.SecureKeyStore
import com.example.core.TtsEnginePreference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Voice engine with ElevenLabs studio British male TTS (eleven_turbo_v2_5)
 * and automatic local Android UK male TTS fallback scoring candidate voices.
 */
class JarvisVoiceEngine(
    private val context: Context,
    private val keyStore: SecureKeyStore,
    private val ducking: AudioDuckingController
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var mediaPlayer: MediaPlayer? = null
    private var pendingCallback: (() -> Unit)? = null

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _activeVoiceLabel = MutableStateFlow("Initialising UK TTS...")
    val activeVoiceLabel: StateFlow<String> = _activeVoiceLabel.asStateFlow()

    init {
        initAndroidTts()
    }

    private fun initAndroidTts() {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                selectBestBritishMaleVoice()
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _isSpeaking.value = true
                    }

                    override fun onDone(utteranceId: String?) {
                        finishSpeech(invokeCallback = true)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        finishSpeech(invokeCallback = false)
                    }
                })
            } else {
                _activeVoiceLabel.value = "TTS unavailable"
            }
        }
    }

    private fun selectBestBritishMaleVoice() {
        val engine = tts ?: return
        val voices = runCatching { engine.voices }.getOrNull().orEmpty()
        val best = voices.maxByOrNull { scoreBritishMaleVoice(it) }
        if (best != null && scoreBritishMaleVoice(best) > 0) {
            engine.voice = best
            _activeVoiceLabel.value = "UK TTS: ${best.name}"
        } else {
            engine.language = Locale.UK
            _activeVoiceLabel.value = "UK TTS (default)"
        }
    }

    fun speak(
        rawText: String,
        settings: JarvisSettings,
        onComplete: (() -> Unit)? = null
    ) {
        val sanitized = PronunciationSanitizer.sanitizeForSpeech(rawText)
        if (sanitized.isBlank()) {
            onComplete?.invoke()
            return
        }
        stop()
        pendingCallback = onComplete
        ducking.requestDuck()

        val quiet = PronunciationSanitizer.isQuietHour(settings, Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
        val elevenKey = keyStore.getSecret(SecureKeyStore.SLOT_ELEVENLABS_API_KEY)
        val shouldTryEleven = elevenKey.isNotBlank() && settings.ttsEngine != TtsEnginePreference.ANDROID

        if (shouldTryEleven) {
            scope.launch {
                val played = tryElevenLabs(sanitized, elevenKey, settings.elevenLabsVoiceId, quiet)
                if (!played) {
                    withContext(Dispatchers.Main) { speakWithAndroidTts(sanitized, settings, quiet) }
                }
            }
        } else {
            speakWithAndroidTts(sanitized, settings, quiet)
        }
    }

    private suspend fun tryElevenLabs(
        text: String,
        apiKey: String,
        voiceId: String,
        quiet: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        val vid = voiceId.ifBlank { JarvisSettings.DEFAULT_ELEVENLABS_VOICE_ID }
        val payload = JSONObject().apply {
            put("text", text)
            put("model_id", JarvisSettings.DEFAULT_ELEVENLABS_MODEL)
            put("voice_settings", JSONObject().apply {
                put("stability", if (quiet) 0.72 else 0.58)
                put("similarity_boost", 0.78)
                put("style", if (quiet) 0.08 else 0.22)
            })
        }
        val req = Request.Builder()
            .url("https://api.elevenlabs.io/v1/text-to-speech/$vid")
            .header("xi-api-key", apiKey.trim())
            .header("Accept", "audio/mpeg")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        return@withContext runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use false
                val bytes = resp.body?.bytes() ?: return@use false
                val temp = File(context.cacheDir, "jarvis_tts_${System.currentTimeMillis()}.mp3")
                temp.writeBytes(bytes)
                withContext(Dispatchers.Main) {
                    _activeVoiceLabel.value = "ElevenLabs: $vid"
                    playMp3(temp, if (quiet) 0.55f else 1.0f)
                }
                true
            }
        }.getOrDefault(false)
    }

    private fun playMp3(file: File, volume: Float) {
        runCatching {
            mediaPlayer?.release()
            mediaPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(file.absolutePath)
                setVolume(volume, volume)
                setOnPreparedListener {
                    _isSpeaking.value = true
                    it.start()
                }
                setOnCompletionListener {
                    file.delete()
                    finishSpeech(invokeCallback = true)
                }
                setOnErrorListener { _, _, _ ->
                    file.delete()
                    finishSpeech(invokeCallback = false)
                    true
                }
                prepareAsync()
            }
        }.onFailure {
            file.delete()
            finishSpeech(invokeCallback = false)
        }
    }

    private fun speakWithAndroidTts(text: String, settings: JarvisSettings, quiet: Boolean) {
        val engine = tts
        if (engine == null || !ttsReady) {
            finishSpeech(invokeCallback = false)
            return
        }
        val pitch = if (quiet) (settings.ttsPitch * 0.94f).coerceAtLeast(0.6f) else settings.ttsPitch
        val rate = if (quiet) (settings.ttsRate * 0.92f).coerceAtLeast(0.75f) else settings.ttsRate
        engine.setPitch(pitch)
        engine.setSpeechRate(rate)
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, if (quiet) 0.55f else 1.0f)
        }
        val id = UUID.randomUUID().toString()
        _isSpeaking.value = true
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, id)
    }

    fun stop() {
        pendingCallback = null
        runCatching { tts?.stop() }
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        _isSpeaking.value = false
        ducking.abandonDuck()
    }

    fun shutdown() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
    }

    private fun finishSpeech(invokeCallback: Boolean) {
        _isSpeaking.value = false
        ducking.abandonDuck()
        val cb = pendingCallback
        pendingCallback = null
        if (invokeCallback) cb?.invoke()
    }

    companion object {
        fun scoreBritishMaleVoice(voice: Voice): Int {
            val name = voice.name.lowercase(Locale.ROOT)
            val locale = voice.locale
            var score = 0
            if (locale.language.equals("en", true)) score += 10
            if (locale.country.equals("GB", true)) score += 40
            if ("en-gb" in name || "gb-" in name) score += 25
            if ("male" in name || "gbd" in name || "gbb" in name || "daniel" in name || "arthur" in name || "george" in name || "rjs" in name) score += 25
            if ("female" in name || "gba" in name || "gbc" in name || "serena" in name || "kate" in name) score -= 20
            if (!voice.isNetworkConnectionRequired) score += 8
            return score
        }
    }
}
