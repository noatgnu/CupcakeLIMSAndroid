package info.proteo.cupcakelims.transcription.data

object TranslationTermCasing {
    private val tokenPattern = Regex("[A-Za-z0-9]+(?:[-.][A-Za-z0-9]+)*")

    fun restore(source: String, translated: String): String {
        val identifiers = tokenPattern.findAll(source)
            .flatMap { match -> sequenceOf(match.value) + match.value.split('-', '.').asSequence() }
            .filter(::isIdentifier)
            .distinct()
            .sortedByDescending { it.length }
            .toList()
        return identifiers.fold(translated) { text, identifier ->
            Regex("(?<![A-Za-z0-9])${Regex.escape(identifier)}(?![A-Za-z0-9])", RegexOption.IGNORE_CASE)
                .replace(text) { identifier }
        }
    }

    private fun isIdentifier(token: String): Boolean {
        if (token.none { it.isLetter() }) return false
        return token.any { it.isDigit() } || token.count { it.isUpperCase() } >= 2
    }
}
