package info.proteo.cupcakelims.transcription.data

object ProtocolTranscriptionContext {
    const val MAX_TERMS = 100

    fun vocabulary(
        protocolTitles: List<String>,
        sectionDescriptions: List<String>,
        reagentNames: List<String>,
        stepDescriptions: List<String> = emptyList(),
        currentStepText: String? = null,
        limit: Int = MAX_TERMS
    ): List<String> = focusedTerms(
        currentStepText = currentStepText,
        reagentNames = reagentNames,
        protocolTexts = protocolTitles + sectionDescriptions + stepDescriptions,
        limit = limit
    )

    fun focusedTerms(
        currentStepText: String?,
        reagentNames: List<String>,
        protocolTexts: List<String>,
        limit: Int = MAX_TERMS
    ): List<String> {
        val collector = TermCollector(limit)
        currentStepText?.let { text -> SpecialistTermExtractor.terms(text).forEach(collector::add) }
        for (name in reagentNames) {
            val cleaned = SpecialistTermExtractor.cleanedReagentName(name)
            if (SpecialistTermExtractor.wordCount(cleaned) <= SpecialistTermExtractor.MAX_TERM_WORDS) {
                collector.add(cleaned)
            } else {
                SpecialistTermExtractor.terms(cleaned).forEach(collector::add)
            }
        }
        rankedByFrequency(protocolTexts.flatMap { SpecialistTermExtractor.terms(it) }).forEach(collector::add)
        return collector.terms
    }

    internal fun rankedByFrequency(terms: List<String>): List<String> {
        val counts = mutableMapOf<String, Int>()
        val firstIndex = mutableMapOf<String, Int>()
        val display = mutableMapOf<String, String>()
        terms.forEachIndexed { index, term ->
            val key = term.lowercase()
            counts[key] = (counts[key] ?: 0) + 1
            if (key !in firstIndex) {
                firstIndex[key] = index
                display[key] = term
            } else if (term == key) {
                display[key] = term
            }
        }
        return counts.keys
            .sortedWith(compareByDescending<String> { counts[it] ?: 0 }.thenBy { firstIndex[it] ?: 0 })
            .mapNotNull { display[it] }
    }

    private class TermCollector(private val limit: Int) {
        val terms = mutableListOf<String>()
        private val seen = mutableSetOf<String>()

        fun add(term: String) {
            if (terms.size >= limit) return
            val trimmed = term.trim()
            if (trimmed.isEmpty()) return
            if (SpecialistTermExtractor.wordCount(trimmed) > SpecialistTermExtractor.MAX_TERM_WORDS) return
            if (seen.add(trimmed.lowercase())) terms.add(trimmed)
        }
    }
}
