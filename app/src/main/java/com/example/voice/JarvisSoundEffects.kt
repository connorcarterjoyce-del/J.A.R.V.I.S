package com.example.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

class JarvisSoundEffects(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    var enabled: Boolean = true

    fun playWakeChime() {
        if (!enabled) return
        vibrate(longArrayOf(0, 18, 35, 28), intArrayOf(0, 140, 0, 210))
        playTones(listOf(520.0 to 70, 780.0 to 110, 1040.0 to 130))
    }

    fun playActionTick() {
        if (!enabled) return
        vibrateOneShot(12, 90)
        playTones(listOf(980.0 to 35))
    }

    fun playVerifiedChime() {
        if (!enabled) return
        vibrateOneShot(25, 160)
        playTones(listOf(660.0 to 65, 990.0 to 120))
    }

    fun playAlertTone() {
        if (!enabled) return
        vibrate(longArrayOf(0, 40, 40, 50), intArrayOf(0, 220, 0, 255))
        playTones(listOf(440.0 to 90, 392.0 to 120))
    }

    fun playStopTone() {
        if (!enabled) return
        vibrateOneShot(35, 190)
        playTones(listOf(720.0 to 60, 410.0 to 120))
    }

    private fun playTones(notes: List<Pair<Double, Int>>) {
        scope.launch {
            runCatching {
                val sampleRate = 24000
                val totalSamples = notes.sumOf { (sampleRate * it.second) / 1000 }
                val pcm = ShortArray(totalSamples)
                var offset = 0
                notes.forEach { (freq, ms) ->
                    val len = (sampleRate * ms) / 1000
                    for (i in 0 until len) {
                        val t = i.toDouble() / sampleRate
                        val env = exp(-i.toDouble() / (len * 0.65))
                        val value = sin(2.0 * PI * freq * t) * env * 0.25
                        pcm[offset + i] = (value * Short.MAX_VALUE).toInt().toShort()
                    }
                    offset += len
                }
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(pcm.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(pcm, 0, pcm.size)
                track.play()
                val sleepMs = notes.sumOf { it.second }.toLong() + 120L
                Thread.sleep(sleepMs)
                track.release()
            }
        }
    }

    private fun getVibrator(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun vibrateOneShot(ms: Long, amp: Int) {
        runCatching {
            val v = getVibrator() ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(ms, amp.coerceIn(1, 255)))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(ms)
            }
        }
    }

    private fun vibrate(timings: LongArray, amplitudes: IntArray) {
        runCatching {
            val v = getVibrator() ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(timings, -1)
            }
        }
    }
}
