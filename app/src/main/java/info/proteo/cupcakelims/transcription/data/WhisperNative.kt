package info.proteo.cupcakelims.transcription.data

object WhisperNative {

    @Volatile
    private var loaded = false

    @Synchronized
    fun ensureLoaded(): Boolean {
        if (loaded) return true
        loaded = runCatching { System.loadLibrary("cupcake_whisper") }.isSuccess
        return loaded
    }

    external fun initContext(modelPath: String): Long
    external fun freeContext(contextPtr: Long)
    external fun transcribe(
        contextPtr: Long,
        samples: FloatArray,
        language: String,
        threads: Int,
        initialPrompt: String?
    ): Int

    external fun segmentCount(contextPtr: Long): Int
    external fun segmentText(contextPtr: Long, index: Int): String
    external fun segmentStartMs(contextPtr: Long, index: Int): Long
    external fun segmentEndMs(contextPtr: Long, index: Int): Long
}
