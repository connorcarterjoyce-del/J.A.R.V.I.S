package com.example.media

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.util.Base64
import java.io.File

data class RecordedMemoFile(
    val file: File,
    val durationSec: Int
)

/**
 * Records AAC/MP4 voice memos into app-private storage (no broad storage permission needed).
 */
class VoiceMemoRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAtMs: Long = 0L

    val isRecording: Boolean
        get() = recorder != null

    fun start(): Result<File> = runCatching {
        stopAndDiscard()
        val dir = File(context.filesDir, "memos").apply { mkdirs() }
        val file = File(dir, "memo_${System.currentTimeMillis()}.m4a")
        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        mr.setAudioSource(MediaRecorder.AudioSource.MIC)
        mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        mr.setAudioEncodingBitRate(96_000)
        mr.setAudioSamplingRate(16_000)
        mr.setOutputFile(file.absolutePath)
        mr.prepare()
        mr.start()
        recorder = mr
        outputFile = file
        startedAtMs = System.currentTimeMillis()
        file
    }

    fun stop(): RecordedMemoFile? {
        val mr = recorder ?: return null
        val file = outputFile
        val elapsedSec = ((System.currentTimeMillis() - startedAtMs) / 1000L).toInt().coerceAtLeast(1)
        runCatching { mr.stop() }
        runCatching { mr.release() }
        recorder = null
        outputFile = null
        return if (file != null && file.exists() && file.length() > 0L) {
            RecordedMemoFile(file, elapsedSec)
        } else null
    }

    fun stopAndDiscard() {
        val mr = recorder ?: return
        runCatching { mr.stop() }
        runCatching { mr.release() }
        runCatching { outputFile?.delete() }
        recorder = null
        outputFile = null
    }

    companion object {
        fun readFileBase64(path: String, maxBytes: Int = 8_000_000): String? = runCatching {
            val f = File(path)
            if (!f.exists() || f.length() > maxBytes) return null
            Base64.encodeToString(f.readBytes(), Base64.NO_WRAP)
        }.getOrNull()
    }
}
