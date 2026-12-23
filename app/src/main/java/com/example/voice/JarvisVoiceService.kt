package com.example.voice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.system.JarvisAppStateBus
import com.example.system.JarvisExternalEvent
import java.util.Locale

/**
 * Foreground microphone service listening for "Hey Jarvis" / "Jarvis" where Android permits.
 * Transparently shows a persistent foreground notification as required by Android 14+.
 */
class JarvisVoiceService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var running = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!running) {
            running = true
            startForeground(NOTIF_ID, buildNotification())
            JarvisAppStateBus.setWakeWordActive(true)
            mainHandler.post { startListeningLoop() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        JarvisAppStateBus.setWakeWordActive(false)
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.post {
            runCatching { recognizer?.destroy() }
            recognizer = null
        }
        super.onDestroy()
    }

    private fun startListeningLoop() {
        if (!running) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return
        runCatching {
            recognizer?.destroy()
            val sr = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onError(error: Int) {
                    if (running) mainHandler.postDelayed({ startListeningLoop() }, 900)
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                    handleMatches(matches)
                    if (running) mainHandler.postDelayed({ startListeningLoop() }, 600)
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                    handleMatches(matches)
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.UK.toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
            sr.startListening(intent)
        }.onFailure {
            if (running) mainHandler.postDelayed({ startListeningLoop() }, 1500)
        }
    }

    private var lastTriggerMs = 0L

    private fun handleMatches(matches: List<String>) {
        val hit = matches.firstOrNull {
            val l = it.lowercase(Locale.ROOT)
            "hey jarvis" in l || l == "jarvis" || l.startsWith("jarvis ")
        } ?: return
        val now = System.currentTimeMillis()
        if (now - lastTriggerMs < 3500L) return
        lastTriggerMs = now
        JarvisAppStateBus.emit(JarvisExternalEvent.WakeWordDetected(hit))
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.channel_voice_name),
                NotificationManager.IMPORTANCE_LOW
            )
            (getSystemService(NOTIFICATION_SERVICE) as? NotificationManager)?.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 1, Intent(this, JarvisVoiceService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_jarvis)
            .setContentTitle("Jarvis Wake-Word Active")
            .setContentText("Listening for \"Hey Jarvis\" (foreground mic)")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.action_stop), stopIntent)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "jarvis_voice_channel"
        const val NOTIF_ID = 4101
        const val ACTION_STOP = "com.example.voice.ACTION_STOP_WAKEWORD"
    }
}
