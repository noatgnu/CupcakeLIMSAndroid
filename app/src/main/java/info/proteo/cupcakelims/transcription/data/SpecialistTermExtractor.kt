package info.proteo.cupcakelims.transcription.data

object SpecialistTermExtractor {
    const val MAX_TERM_WORDS = 4

    private val unitWords = setOf(
        "ml", "µl", "μl", "ul", "nl", "mg", "µg", "μg", "ug", "ng", "kg", "mm", "µm", "μm", "um", "nm", "pm",
        "mol", "mmol", "µmol", "nmol", "rpm", "rcf", "kda", "min", "mins", "sec", "secs", "hr", "hrs",
        "ph", "°c", "kv", "mv", "ma", "khz", "mhz", "ghz", "l", "g", "m", "h", "s", "x"
    )

    private val separatorRegex = Regex("[\\s,;:!?\"“”‘’'`/|=+*<>&…]+")
    private const val EDGE_TRIM = ".,;:-–—_~"
    private val htmlTagRegex = Regex("<[^>]+>")
    private val templateTokenRegex = Regex("\\{\\{[^}]*\\}\\}")
    private val bracketedSuffixRegex = Regex("\\s+[(\\[][^)\\]]*[)\\]]")
    private val stems = listOf("s" to "", "es" to "", "ed" to "", "ed" to "e", "d" to "", "ing" to "", "ing" to "e")

    val commonWords: Set<String> by lazy {
        SpecialistTermExtractor::class.java.getResourceAsStream("/transcription/common-english-words.txt")
            ?.bufferedReader(Charsets.UTF_8)
            ?.useLines { lines -> lines.filter { it.isNotBlank() }.toHashSet() }
            ?: emptySet()
    }

    fun plainText(html: String): String {
        var text = html
        if (text.contains("<")) text = htmlTagRegex.replace(text, " ")
        if (text.contains("{{")) text = templateTokenRegex.replace(text, " ")
        return text
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
    }

    fun terms(text: String): List<String> {
        val tokens = plainText(text).split(separatorRegex).map(::trimmedToken).filter { it.isNotEmpty() }
        val result = mutableListOf<String>()
        var index = 0
        while (index < tokens.size) {
            val token = tokens[index]
            val followedByUnit = index + 2 < tokens.size && tokens[index + 2].lowercase() in unitWords
            val phrase = if (index + 1 < tokens.size && !followedByUnit) numberedPhrase(token, tokens[index + 1]) else null
            if (phrase != null) {
                result.add(phrase)
                index += 2
                continue
            }
            if (isSpecialist(token)) result.add(token)
            index += 1
        }
        return result
    }

    fun cleanedReagentName(name: String): String {
        val words = bracketedSuffixRegex.replace(name, "").split(Regex("\\s+")).filter { it.isNotEmpty() }
        return words.mapIndexed { index, word ->
            if (index > 0 && isTitleCaseCommonWord(word)) word.lowercase() else word
        }.joinToString(" ")
    }

    fun wordCount(term: String): Int = term.split(Regex("\\s+")).count { it.isNotEmpty() }

    fun isSpecialist(token: String): Boolean {
        if (token.count { it.isLetter() } < 2 || token.length < 3) return false
        return isSpecialistPart(token)
    }

    fun isCommonWord(lowercased: String): Boolean {
        val words = commonWords
        if (lowercased in words) return true
        return stems.any { (suffix, replacement) ->
            lowercased.endsWith(suffix) && lowercased.length - suffix.length >= 3 &&
                (lowercased.dropLast(suffix.length) + replacement) in words
        }
    }

    private fun isSpecialistPart(token: String): Boolean {
        val lowercased = token.lowercase()
        if (lowercased in unitWords) return false
        if (token.count { it.isLetter() } < 2) return false
        if (token.any { it.isDigit() }) return true
        if (token.contains("-")) return token.split("-").any { isSpecialistPart(it) }
        if (token.drop(1).any { it.isUpperCase() }) return true
        if (!token.all { it.isLetter() || it in "()[]" }) return false
        return !isCommonWord(lowercased)
    }

    private fun isTitleCaseCommonWord(word: String): Boolean {
        val first = word.firstOrNull() ?: return false
        if (!first.isUpperCase() || !word.all { it.isLetter() } || word.drop(1).any { it.isUpperCase() }) return false
        return isCommonWord(word.lowercase())
    }

    private fun numberedPhrase(first: String, second: String): String? {
        val initial = first.firstOrNull() ?: return null
        val secondInitial = second.firstOrNull() ?: return null
        if (!initial.isUpperCase() || !first.all { it.isLetter() } || first.length < 3) return null
        if (!secondInitial.isDigit() || second.length > 6) return null
        if (!second.any { it.isLetter() } && !isSpecialist(first)) return null
        return "$first $second"
    }

    private fun trimmedToken(raw: String): String {
        var token = raw.trim { it in EDGE_TRIM }
        var changed = true
        while (changed && token.isNotEmpty()) {
            changed = false
            if ((token.last() == ')' || token.last() == ']') && unbalanced(token, closing = true)) {
                token = token.dropLast(1)
                changed = true
            }
            if (token.isNotEmpty() && (token.first() == '(' || token.first() == '[') && unbalanced(token, closing = false)) {
                token = token.drop(1)
                changed = true
            }
            if (token.length >= 2 &&
                ((token.first() == '(' && token.last() == ')') || (token.first() == '[' && token.last() == ']')) &&
                token.drop(1).dropLast(1).none { it in "()[]" }
            ) {
                token = token.drop(1).dropLast(1)
                changed = true
            }
            val trimmed = token.trim { it in EDGE_TRIM }
            if (trimmed != token) {
                token = trimmed
                changed = true
            }
        }
        return token
    }

    private fun unbalanced(token: String, closing: Boolean): Boolean {
        val opens = token.count { it == '(' || it == '[' }
        val closes = token.count { it == ')' || it == ']' }
        return if (closing) closes > opens else opens > closes
    }
}
