package info.proteo.cupcakelims.transcription.data

object TranscriptionHints {
    const val DEVICE_BIASING_LIMIT = 100

    fun deduplicated(terms: List<String>): List<String> {
        val seen = mutableSetOf<String>()
        return terms.map { it.trim() }.filter { it.isNotEmpty() && seen.add(it.lowercase()) }
    }

    fun deviceBiasingStrings(vocabulary: List<String>): List<String> =
        deduplicated(vocabulary).take(DEVICE_BIASING_LIMIT)

    fun whisperPrompt(vocabulary: List<String>, maxCharacters: Int): String? {
        val accepted = mutableListOf<String>()
        var length = GLOSSARY_PREFIX.length
        for (term in deduplicated(vocabulary)) {
            val added = if (accepted.isEmpty()) term.length else term.length + 2
            if (length + added > maxCharacters) continue
            accepted.add(term)
            length += added
        }
        return if (accepted.isEmpty()) null else GLOSSARY_PREFIX + accepted.joinToString(", ")
    }

    private const val GLOSSARY_PREFIX = "Glossary: "
}
