package info.proteo.cupcakelims.transcription.data

object ProtocolTranscriptionContext {
    private const val MAX_ADDITIONAL_CONTEXT_CHARACTERS = 150

    fun vocabulary(
        protocolTitles: List<String>,
        sectionDescriptions: List<String>,
        reagentNames: List<String>,
        stepDescriptions: List<String> = emptyList(),
        additionalContextText: String? = null
    ): List<String> {
        val terms = mutableListOf<String>()
        terms.addAll(protocolTitles)
        terms.addAll(sectionDescriptions)
        terms.addAll(reagentNames)
        terms.addAll(stepDescriptions)
        additionalContextText?.let { terms.add(it.take(MAX_ADDITIONAL_CONTEXT_CHARACTERS)) }
        return deduplicated(terms)
    }

    private fun deduplicated(terms: List<String>): List<String> {
        val seen = mutableSetOf<String>()
        val result = mutableListOf<String>()
        for (term in terms) {
            val trimmed = term.trim()
            if (trimmed.isEmpty()) continue
            if (!seen.add(trimmed.lowercase())) continue
            result.add(trimmed)
        }
        return result
    }
}
