package info.proteo.cupcakelims.metadata.data

data class MetadataTableSummary(
    val tableName: String,
    val sampleCount: Int,
    val columnCount: Int,
    val emptyRequiredCells: Int,
    val staffOnlyCount: Int
)

fun computeMetadataTableSummary(
    tableName: String,
    sampleCount: Int,
    columns: List<MetadataColumnDto>
): MetadataTableSummary {
    val emptyRequired = columns
        .filter { it.mandatory && !it.hidden }
        .sumOf { column ->
            if (column.notApplicable || column.notAvailable) {
                0
            } else {
                val defaultValue = column.value.orEmpty().trim()
                if (sampleCount <= 0) {
                    if (defaultValue.isEmpty()) 1 else 0
                } else {
                    val overrides = mutableMapOf<Int, String>()
                    for (modifier in column.modifiers) {
                        val indices = parseSampleIndices(modifier.samples).orEmpty()
                        for (index in indices) {
                            overrides.putIfAbsent(index, modifier.value)
                        }
                    }
                    var missing = 0
                    for (sampleIndex in 1..sampleCount) {
                        val resolved = (overrides[sampleIndex] ?: defaultValue).trim()
                        if (resolved.isEmpty()) {
                            missing += 1
                        }
                    }
                    missing
                }
            }
        }

    return MetadataTableSummary(
        tableName = tableName,
        sampleCount = sampleCount,
        columnCount = columns.size,
        emptyRequiredCells = emptyRequired,
        staffOnlyCount = columns.count { it.staffOnly }
    )
}
