package info.proteo.cupcakelims.metadata.data

fun parseSampleIndices(text: String): List<Int>? {
    if (text.isBlank()) return emptyList()
    val result = mutableSetOf<Int>()
    for (rawToken in text.split(",")) {
        val token = rawToken.trim()
        if (token.isEmpty()) continue
        val rangeParts = token.split("-")
        when (rangeParts.size) {
            1 -> {
                val value = rangeParts[0].trim().toIntOrNull() ?: return null
                if (value < 1) return null
                result += value
            }
            2 -> {
                val start = rangeParts[0].trim().toIntOrNull() ?: return null
                val end = rangeParts[1].trim().toIntOrNull() ?: return null
                if (start < 1 || end < start) return null
                result += (start..end)
            }
            else -> return null
        }
    }
    return result.sorted()
}

fun formatSampleIndices(indices: List<Int>): String {
    if (indices.isEmpty()) return ""
    val sorted = indices.distinct().sorted()
    val segments = mutableListOf<String>()
    var rangeStart = sorted[0]
    var rangeEnd = sorted[0]
    for (i in 1 until sorted.size) {
        val current = sorted[i]
        if (current == rangeEnd + 1) {
            rangeEnd = current
        } else {
            segments += if (rangeStart == rangeEnd) "$rangeStart" else "$rangeStart-$rangeEnd"
            rangeStart = current
            rangeEnd = current
        }
    }
    segments += if (rangeStart == rangeEnd) "$rangeStart" else "$rangeStart-$rangeEnd"
    return segments.joinToString(", ")
}
