package info.proteo.cupcakelims.bench.data

data class BenchSLMResult(
    val proposal: BenchSLMToolProposal,
    val engineLabel: String,
    val rawJSON: String,
    val fallbackReason: String? = null
)

interface OnDeviceLanguageModel {
    val isAvailable: Boolean
    suspend fun parseNarration(transcript: String, slmContext: BenchSLMContext): BenchSLMResult
    suspend fun unloadModel()
}
