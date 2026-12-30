package info.proteo.cupcakelims.bench.data

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StubOnDeviceLanguageModel @Inject constructor() : OnDeviceLanguageModel {
    override val isAvailable: Boolean = false

    override suspend fun parseNarration(
        transcript: String,
        slmContext: BenchSLMContext
    ): BenchSLMResult {
        val fallback = BenchNarrationGuards.apply(
            BenchSLMNarrationExtractor.extractFallback(transcript, slmContext),
            transcript
        )
        return BenchSLMResult(
            proposal = fallback,
            engineLabel = "Structured Multi-Clause Parser",
            rawJSON = BenchSLMProposalCodec.encodeJSON(fallback)
        )
    }

    override suspend fun unloadModel() {}
}
