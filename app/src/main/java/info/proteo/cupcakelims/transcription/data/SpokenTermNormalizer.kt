package info.proteo.cupcakelims.transcription.data

object SpokenTermNormalizer {
    private const val MAX_WINDOW = 6

    private val units = mapOf(
        "zero" to 0, "oh" to 0, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6,
        "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12, "thirteen" to 13,
        "fourteen" to 14, "fifteen" to 15, "sixteen" to 16, "seventeen" to 17, "eighteen" to 18, "nineteen" to 19
    )

    private val tens = mapOf(
        "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50, "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90
    )

    private val tokenRegex = Regex("[\\p{L}\\p{N}]+")

    private data class Piece(val start: Int, val end: Int, val key: String)

    fun normalize(text: String, terms: List<String>, spokenForms: Map<String, String> = emptyMap()): String {
        val lookup = buildLookup(terms, spokenForms)
        if (lookup.isEmpty() || text.isEmpty()) return text
        val pieces = pieces(text)
        if (pieces.isEmpty()) return text

        val replacements = mutableListOf<Triple<Int, Int, String>>()
        var index = 0
        while (index < pieces.size) {
            var matchedEnd = -1
            var matchedCanonical = ""
            val key = StringBuilder()
            var end = index
            while (end < pieces.size && end - index < MAX_WINDOW) {
                if (end > index && !joinable(text.substring(pieces[end - 1].end, pieces[end].start))) break
                key.append(pieces[end].key)
                lookup[key.toString()]?.let {
                    matchedEnd = end
                    matchedCanonical = it
                }
                end += 1
            }
            if (matchedEnd >= 0) {
                val start = pieces[index].start
                val stop = pieces[matchedEnd].end
                if (text.substring(start, stop) != matchedCanonical) {
                    replacements.add(Triple(start, stop, matchedCanonical))
                }
                index = matchedEnd + 1
            } else {
                index += 1
            }
        }

        val result = StringBuilder(text)
        for ((start, stop, canonical) in replacements.asReversed()) {
            result.replace(start, stop, canonical)
        }
        return result.toString()
    }

    fun key(phrase: String): String = pieces(phrase).joinToString("") { it.key }

    internal fun isEligible(term: String): Boolean =
        term.any { it.isDigit() } || term.contains('-') || term.drop(1).any { it.isUpperCase() }

    private fun buildLookup(terms: List<String>, spokenForms: Map<String, String>): Map<String, String> {
        val lookup = mutableMapOf<String, String>()
        for (term in terms) {
            val trimmed = term.trim()
            if (!isEligible(trimmed)) continue
            val termKey = key(trimmed)
            if (termKey.length < 3 || termKey in lookup) continue
            lookup[termKey] = trimmed
        }
        for ((spoken, canonical) in spokenForms) {
            val spokenKey = key(spoken)
            val trimmed = canonical.trim()
            if (spokenKey.length < 3 || trimmed.isEmpty()) continue
            lookup[spokenKey] = trimmed
        }
        return lookup
    }

    private fun pieces(text: String): List<Piece> {
        val tokens = tokenRegex.findAll(text).map { Triple(it.range.first, it.range.last + 1, it.value.lowercase()) }.toList()
        val pieces = mutableListOf<Piece>()
        var index = 0
        while (index < tokens.size) {
            val (start, end, word) = tokens[index]
            val tensValue = tens[word]
            val unitValue = units[word]
            if (tensValue != null) {
                val next = tokens.getOrNull(index + 1)
                val nextUnit = next?.let { units[it.third] }
                if (next != null && nextUnit != null && nextUnit in 1..9 && joinable(text.substring(end, next.first))) {
                    pieces.add(Piece(start, next.second, (tensValue + nextUnit).toString()))
                    index += 2
                    continue
                }
                pieces.add(Piece(start, end, tensValue.toString()))
            } else if (unitValue != null) {
                pieces.add(Piece(start, end, unitValue.toString()))
            } else {
                pieces.add(Piece(start, end, word))
            }
            index += 1
        }
        return pieces
    }

    private fun joinable(gap: String): Boolean = gap.all { it == ' ' || it == '-' || it == '\u2011' }
}
