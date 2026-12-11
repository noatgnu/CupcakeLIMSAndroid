package info.proteo.cupcakelims.wear

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File

class WearAudioRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAtMs: Long = 0L

    var isRecording: Boolean = false
        private set

    fun start(actionId: String): Result<File> = runCatching {
        stopInternal(deleteFile = true)
        val dir = pendingAudioDir(context)
        val file = File(dir, "$actionId.m4a")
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
            setAudioSamplingRate(16_000)
            setAudioEncodingBitRate(32_000)
            setOutputFile(file.absolutePath)
            prepare()
            start()
        }
        recorder = mediaRecorder
        outputFile = file
        startedAtMs = System.currentTimeMillis()
        isRecording = true
        file
    }

    fun stop(): Pair<File, Double>? {
        if (!isRecording) return null
        val file = outputFile
        val elapsedSec = ((System.currentTimeMillis() - startedAtMs) / 1000.0).coerceAtLeast(1.0)
        stopInternal(deleteFile = false)
        return if (file != null && file.exists() && file.length() > 0L) {
            file to elapsedSec
        } else {
            null
        }
    }

    fun cancel() {
        stopInternal(deleteFile = true)
    }

    private fun stopInternal(deleteFile: Boolean) {
        val current = recorder
        recorder = null
        isRecording = false
        if (current != null) {
            runCatching { current.stop() }
            runCatching { current.release() }
        }
        if (deleteFile) {
            outputFile?.delete()
        }
        outputFile = null
    }

    companion object {
        fun pendingAudioDir(context: Context): File =
            File(File(context.filesDir, "cupcake_wear"), "pending_audio").apply { mkdirs() }
    }
}
