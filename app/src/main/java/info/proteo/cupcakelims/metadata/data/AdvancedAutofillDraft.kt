package info.proteo.cupcakelims.metadata.data

enum class AutofillFillStrategy(val wireValue: String, val label: String) {
    CartesianProduct("cartesian_product", "Cartesian Product"),
    Sequential("sequential", "Sequential"),
    Interleaved("interleaved", "Interleaved")
}

enum class AutofillVariationType(val wireValue: String, val label: String) {
    Range("range", "Range"),
    List("list", "List"),
    Pattern("pattern", "Pattern")
}

data class AutofillVariationDraft(
    val columnId: Long? = null,
    val type: AutofillVariationType = AutofillVariationType.Range,
    val start: String = "1",
    val end: String = "10",
    val step: String = "1",
    val values: String = "",
    val pattern: String = "{i}",
    val count: String = "10"
) {
    fun toDto(): AutofillVariationDto? {
        val column = columnId ?: return null
        return when (type) {
            AutofillVariationType.Range -> {
                val first = start.trim().toIntOrNull() ?: return null
                val last = end.trim().toIntOrNull()?.takeIf { it >= first } ?: return null
                val increment = step.trim().ifEmpty { "1" }.toIntOrNull()?.takeIf { it >= 1 } ?: return null
                AutofillVariationDto(columnId = column, type = type.wireValue, start = first, end = last, step = increment)
            }
            AutofillVariationType.List -> {
                val items = values.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                if (items.isEmpty()) return null
                AutofillVariationDto(columnId = column, type = type.wireValue, values = items)
            }
            AutofillVariationType.Pattern -> {
                if (pattern.isBlank()) return null
                val repeat = count.trim().toIntOrNull()?.takeIf { it >= 1 } ?: return null
                AutofillVariationDto(columnId = column, type = type.wireValue, pattern = pattern, count = repeat)
            }
        }
    }
}

data class AdvancedAutofillDraft(
    val templateSamples: String = "1",
    val targetSampleCount: String = "",
    val fillStrategy: AutofillFillStrategy = AutofillFillStrategy.CartesianProduct,
    val variations: List<AutofillVariationDraft> = listOf(AutofillVariationDraft())
) {
    fun problem(sampleCount: Int): String? {
        val templates = parseSampleIndices(templateSamples)
        if (templates.isNullOrEmpty()) return "Enter template samples, such as 1 or 1-2."
        if (templates.any { it > sampleCount }) return "Template samples must be within the table's $sampleCount samples."
        val target = targetSampleCount.trim().toIntOrNull()
        if (target == null || target < 1) return "Enter how many samples to fill."
        if (target > sampleCount) return "Samples to fill can be at most $sampleCount, this table's sample count."
        if (variations.isEmpty()) return "Add at least one variation."
        if (variations.any { it.columnId == null }) return "Choose a column for each variation."
        if (variations.any { it.toDto() == null }) return "Complete each variation's values."
        return null
    }

    fun toRequest(sampleCount: Int): AdvancedAutofillRequestDto? {
        if (problem(sampleCount) != null) return null
        return AdvancedAutofillRequestDto(
            templateSamples = parseSampleIndices(templateSamples).orEmpty(),
            targetSampleCount = targetSampleCount.trim().toInt(),
            variations = variations.mapNotNull { it.toDto() },
            fillStrategy = fillStrategy.wireValue
        )
    }
}
