package com.example.audio

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import java.io.File

private const val TAG = "VoiceRecorder"

class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null

    fun startRecording(): Result<Unit> {
        return try {
            stopAndDiscard()
            val file = File(context.cacheDir, "autoflow_voice_${System.currentTimeMillis()}.m4a")
            val mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mediaRecorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(64_000)
                setAudioSamplingRate(16_000)
                setAudioChannels(1)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            recorder = mediaRecorder
            outputFile = file
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start voice recording", e)
            stopAndDiscard()
            Result.failure(e)
        }
    }

    fun readAmplitudeNormalized(): Float {
        return try {
            val amp = recorder?.maxAmplitude ?: 0
            (amp.toFloat() / 18_000f).coerceIn(0.08f, 1f)
        } catch (_: Exception) {
            0.1f
        }
    }

    fun stopAndReadBytes(): Result<ByteArray> {
        val file = outputFile
        return try {
            recorder?.apply {
                stop()
                release()
            }
            recorder = null
            val bytes = if (file != null && file.exists()) {
                file.readBytes()
            } else {
                ByteArray(0)
            }
            file?.delete()
            outputFile = null
            if (bytes.isEmpty()) {
                Result.failure(IllegalStateException("No audio was captured. Please hold or speak longer and try again."))
            } else {
                Result.success(bytes)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to stop voice recording", e)
            stopAndDiscard()
            Result.failure(IllegalStateException("Recording was too short or interrupted. Please try again."))
        }
    }

    fun stopAndDiscard() {
        try {
            recorder?.stop()
        } catch (_: Exception) {
            // Ignored if recorder never started cleanly
        }
        try {
            recorder?.release()
        } catch (_: Exception) {
            // Ignored
        }
        recorder = null
        outputFile?.delete()
        outputFile = null
    }
}
