package com.agypocket.app.util

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/**
 * Lightweight native AAC/M4A voice recorder for sending authentic audio directly
 * to Gemini multimodal models (bypasses buggy system speech-to-text completely!).
 * 16kHz / 32kbps mono -> ~4 KB/sec (15s voice prompt ≈ 60 KB).
 */
class AudioRecorderHelper(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAtMs: Long = 0L

    fun start(): Result<File> = runCatching {
        stopInternal(deleteFile = true)
        val dir = File(context.cacheDir, "voice_notes").apply { mkdirs() }
        val file = File(dir, "voice_${System.currentTimeMillis() % 100000}.m4a")

        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        mr.setAudioSource(MediaRecorder.AudioSource.MIC)
        mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        mr.setAudioSamplingRate(16000)
        mr.setAudioEncodingBitRate(32000)
        mr.setAudioChannels(1)
        mr.setOutputFile(file.absolutePath)
        mr.prepare()
        mr.start()

        recorder = mr
        outputFile = file
        startedAtMs = System.currentTimeMillis()
        file
    }

    fun stopAndGetFile(): Pair<File, Int>? {
        val elapsedSec = (((System.currentTimeMillis() - startedAtMs) / 1000L).toInt()).coerceAtLeast(1)
        val file = outputFile
        stopInternal(deleteFile = false)
        return if (file != null && file.isFile && file.length() > 512) {
            file to elapsedSec
        } else {
            runCatching { file?.delete() }
            null
        }
    }

    fun cancel() {
        stopInternal(deleteFile = true)
    }

    private fun stopInternal(deleteFile: Boolean) {
        val mr = recorder
        recorder = null
        if (mr != null) {
            runCatching { mr.stop() }
            runCatching { mr.reset() }
            runCatching { mr.release() }
        }
        if (deleteFile) {
            runCatching { outputFile?.delete() }
            outputFile = null
        }
    }
}
