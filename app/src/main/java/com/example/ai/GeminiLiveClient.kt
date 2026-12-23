package com.example.ai

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt

enum class LiveConnectionState {
    DISCONNECTED, CONNECTING, CONNECTED, ERROR
}

/**
 * Gemini Live bidirectional WebSocket client streaming PCM mic audio in, spoken audio out,
 * live ~1 fps JPEG video/screen frames via sendVideoFrame(), barge-in interrupt, and tool calls.
 */
class GeminiLiveClient(
    private val onTranscript: (role: String, text: String) -> Unit,
    private val onToolCall: suspend (ToolCallRequest) -> ToolExecutionResult,
    private val onError: (String) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .connectTimeout(15, TimeUnit.SECONDS)
        .build()

    private var webSocket: WebSocket? = null
    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var micJob: Job? = null

    private val _state = MutableStateFlow(LiveConnectionState.DISCONNECTED)
    val state: StateFlow<LiveConnectionState> = _state.asStateFlow()

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private var isMicMuted = false
    private var setupComplete = false

    fun connect(apiKey: String, liveModelId: String, systemPrompt: String) {
        if (apiKey.isBlank() || liveModelId.isBlank()) {
            onError("Live session requires a Gemini API key and a discovered Live model.")
            return
        }
        disconnect()
        _state.value = LiveConnectionState.CONNECTING
        setupComplete = false

        val wsUrl = "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=${apiKey.trim()}"
        val request = Request.Builder().url(wsUrl).build()
        initAudioTrack()

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val setupMsg = JSONObject().apply {
                    put("setup", JSONObject().apply {
                        put("model", "models/$liveModelId")
                        put("generationConfig", JSONObject().apply {
                            put("responseModalities", JSONArray().put("AUDIO"))
                            put("speechConfig", JSONObject().apply {
                                put("voiceConfig", JSONObject().apply {
                                    put("prebuiltVoiceConfig", JSONObject().apply {
                                        put("voiceName", "Charon")
                                    })
                                })
                            })
                        })
                        put("systemInstruction", JSONObject().apply {
                            put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
                        })
                        put("tools", JSONArray().put(
                            JSONObject().put("functionDeclarations", JarvisToolDeclarations.buildFunctionDeclarations())
                        ))
                        put("outputAudioTranscription", JSONObject())
                        put("inputAudioTranscription", JSONObject())
                    })
                }
                webSocket.send(setupMsg.toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleServerMessage(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                handleServerMessage(bytes.utf8())
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                _state.value = LiveConnectionState.ERROR
                onError(t.message ?: "Live WebSocket connection failed.")
                stopAudioHardware()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                _state.value = LiveConnectionState.DISCONNECTED
                stopAudioHardware()
            }
        })
    }

    private fun handleServerMessage(raw: String) {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return
        if (root.has("setupComplete")) {
            setupComplete = true
            _state.value = LiveConnectionState.CONNECTED
            startMicStreaming()
            return
        }

        val serverContent = root.optJSONObject("serverContent")
        if (serverContent != null) {
            if (serverContent.optBoolean("interrupted", false)) {
                flushAudioOutput()
                _isSpeaking.value = false
            }
            serverContent.optJSONObject("inputTranscription")?.optString("text")?.let { txt ->
                if (txt.isNotBlank()) onTranscript("user", txt)
            }
            serverContent.optJSONObject("outputTranscription")?.optString("text")?.let { txt ->
                if (txt.isNotBlank()) onTranscript("assistant", txt)
            }
            val modelTurn = serverContent.optJSONObject("modelTurn")
            val parts = modelTurn?.optJSONArray("parts")
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val p = parts.optJSONObject(i) ?: continue
                    val inline = p.optJSONObject("inlineData")
                    if (inline != null && inline.optString("mimeType").startsWith("audio/")) {
                        val pcm = Base64.decode(inline.optString("data"), Base64.DEFAULT)
                        playAudioChunk(pcm)
                    } else if (p.has("text")) {
                        val txt = p.optString("text")
                        if (txt.isNotBlank()) onTranscript("assistant", txt)
                    }
                }
            }
            if (serverContent.optBoolean("turnComplete", false)) {
                _isSpeaking.value = false
            }
        }

        val toolCall = root.optJSONObject("toolCall")
        val functionCalls = toolCall?.optJSONArray("functionCalls")
        if (functionCalls != null) {
            for (i in 0 until functionCalls.length()) {
                val fc = functionCalls.optJSONObject(i) ?: continue
                val callReq = ToolCallRequest(
                    id = fc.optString("id", ""),
                    name = fc.optString("name", ""),
                    argsJson = fc.optJSONObject("args")?.toString() ?: "{}"
                )
                scope.launch {
                    val result = onToolCall(callReq)
                    sendToolResponse(callReq.id, callReq.name, result.outputJson)
                }
            }
        }
    }

    private fun sendToolResponse(id: String, name: String, outputJson: String) {
        val respObj = runCatching { JSONObject(outputJson) }.getOrElse {
            JSONObject().put("result", outputJson)
        }
        val msg = JSONObject().apply {
            put("toolResponse", JSONObject().apply {
                put("functionResponses", JSONArray().put(JSONObject().apply {
                    if (id.isNotBlank()) put("id", id)
                    put("name", name)
                    put("response", respObj)
                }))
            })
        }
        webSocket?.send(msg.toString())
    }

    fun sendVideoFrame(base64Jpeg: String) {
        if (!setupComplete || _state.value != LiveConnectionState.CONNECTED) return
        val msg = JSONObject().apply {
            put("realtimeInput", JSONObject().apply {
                put("mediaChunks", JSONArray().put(JSONObject().apply {
                    put("mimeType", "image/jpeg")
                    put("data", base64Jpeg)
                }))
            })
        }
        webSocket?.send(msg.toString())
    }

    fun sendTextPrompt(text: String) {
        if (!setupComplete || _state.value != LiveConnectionState.CONNECTED) return
        val msg = JSONObject().apply {
            put("clientContent", JSONObject().apply {
                put("turns", JSONArray().put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().put(JSONObject().put("text", text)))
                }))
                put("turnComplete", true)
            })
        }
        webSocket?.send(msg.toString())
    }

    fun interrupt() {
        flushAudioOutput()
        _isSpeaking.value = false
    }

    fun setMicMuted(muted: Boolean) {
        isMicMuted = muted
    }

    @SuppressLint("MissingPermission")
    private fun startMicStreaming() {
        micJob?.cancel()
        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(3200)
        val record = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
        }.getOrNull() ?: return

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return
        }
        audioRecord = record
        record.startRecording()

        micJob = scope.launch {
            val buffer = ByteArray(3200) // ~100ms at 16kHz 16-bit mono
            while (isActive && _state.value == LiveConnectionState.CONNECTED) {
                val read = record.read(buffer, 0, buffer.size)
                if (read > 0 && !isMicMuted) {
                    val rms = computeRms(buffer, read)
                    _amplitude.value = (rms / 6000f).coerceIn(0f, 1f)
                    val b64 = Base64.encodeToString(buffer, 0, read, Base64.NO_WRAP)
                    val msg = JSONObject().apply {
                        put("realtimeInput", JSONObject().apply {
                            put("mediaChunks", JSONArray().put(JSONObject().apply {
                                put("mimeType", "audio/pcm;rate=16000")
                                put("data", b64)
                            }))
                        })
                    }
                    webSocket?.send(msg.toString())
                } else if (isMicMuted) {
                    _amplitude.value = 0f
                }
            }
        }
    }

    private fun initAudioTrack() {
        val sampleRate = 24000
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4800)
        audioTrack = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
                .apply { play() }
        }.getOrNull()
    }

    private fun playAudioChunk(pcm: ByteArray) {
        if (pcm.isEmpty()) return
        _isSpeaking.value = true
        val rms = computeRms(pcm, pcm.size)
        _amplitude.value = (rms / 7000f).coerceIn(0.1f, 1f)
        runCatching { audioTrack?.write(pcm, 0, pcm.size) }
    }

    private fun flushAudioOutput() {
        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.play()
        }
    }

    private fun stopAudioHardware() {
        micJob?.cancel()
        micJob = null
        runCatching {
            audioRecord?.stop()
            audioRecord?.release()
        }
        audioRecord = null
        runCatching {
            audioTrack?.stop()
            audioTrack?.release()
        }
        audioTrack = null
        _amplitude.value = 0f
        _isSpeaking.value = false
    }

    fun disconnect() {
        setupComplete = false
        val ws = webSocket
        webSocket = null
        runCatching { ws?.close(1000, "User stopped live session") }
        stopAudioHardware()
        _state.value = LiveConnectionState.DISCONNECTED
    }

    private fun computeRms(pcm: ByteArray, length: Int): Float {
        var sum = 0.0
        var count = 0
        var i = 0
        while (i + 1 < length) {
            val sample = ((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xFF)).toShort()
            sum += (sample * sample).toDouble()
            count++
            i += 2
        }
        return if (count == 0) 0f else sqrt(sum / count).toFloat()
    }
}
