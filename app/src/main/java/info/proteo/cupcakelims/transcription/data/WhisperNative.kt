package info.proteo.cupcakelims.transcription.data

object WhisperNative {

    @Volatile
    private var loaded = false

    @Volatile
    var loadedLibrary: String? = null
        private set

    @Synchronized
    fun ensureLoaded(): Boolean {
        if (loaded) return true
        val candidates = if (ArmCpuFeatures.supportsDotProdAndFp16()) {
            listOf("cupcake_whisper_v82", "cupcake_whisper")
        } else {
            listOf("cupcake_whisper")
        }
        loadedLibrary = candidates.firstOrNull { name -> runCatching { System.loadLibrary(name) }.isSuccess }
        loaded = loadedLibrary != null
        return loaded
    }

    external fun initContext(modelPath: String): Long
    external fun freeContext(contextPtr: Long)
    external fun transcribe(
        contextPtr: Long,
        samples: FloatArray,
        language: String,
        threads: Int,
        initialPrompt: String?,
        translate: Boolean
    ): Int

    external fun segmentCount(contextPtr: Long): Int
    external fun segmentText(contextPtr: Long, index: Int): String
    external fun segmentStartMs(contextPtr: Long, index: Int): Long
    external fun segmentEndMs(contextPtr: Long, index: Int): Long
}
