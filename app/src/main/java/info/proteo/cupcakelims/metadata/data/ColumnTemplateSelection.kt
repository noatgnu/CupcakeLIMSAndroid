package info.proteo.cupcakelims.metadata.data

const val COLUMN_TEMPLATE_MIN_QUERY_LENGTH = 3

sealed class ColumnTemplateChoice {
    data class UseTemplate(val template: MetadataColumnTemplateDto) : ColumnTemplateChoice()

    data class UseSchema(val group: GroupedColumnTemplateDto, val schema: String) : ColumnTemplateChoice()

    data class AskForSchema(val group: GroupedColumnTemplateDto, val schemas: List<String>) : ColumnTemplateChoice()
}

fun resolveColumnTemplateChoice(
    group: GroupedColumnTemplateDto,
    defaultSchema: String,
    tableSchemas: Set<String> = emptySet()
): ColumnTemplateChoice {
    val inTable = group.schemas.filter { it in tableSchemas }
    inTable.singleOrNull()?.let { return ColumnTemplateChoice.UseSchema(group, it) }
    if (inTable.size > 1) return ColumnTemplateChoice.AskForSchema(group, inTable)
    if (group.schemaCount <= 1) {
        val template = group.sampleTemplate
        if (template != null) return ColumnTemplateChoice.UseTemplate(template)
        val onlySchema = group.schemas.singleOrNull()
        if (onlySchema != null) return ColumnTemplateChoice.UseSchema(group, onlySchema)
        return ColumnTemplateChoice.AskForSchema(group, group.schemas)
    }
    if (tableSchemas.isEmpty() && defaultSchema.isNotEmpty() && defaultSchema in group.schemas) {
        return ColumnTemplateChoice.UseSchema(group, defaultSchema)
    }
    return ColumnTemplateChoice.AskForSchema(group, group.schemas)
}

fun groupSubtitle(group: GroupedColumnTemplateDto): String =
    when {
        group.schemaCount > 1 -> "${group.columnType} · ${group.schemaCount} schemas"
        group.schemas.isNotEmpty() -> "${group.columnType} · ${group.schemas.first()}"
        else -> group.columnType
    }
