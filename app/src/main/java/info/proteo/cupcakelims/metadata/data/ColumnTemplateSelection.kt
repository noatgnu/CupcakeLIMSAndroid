package info.proteo.cupcakelims.metadata.data

const val COLUMN_TEMPLATE_MIN_QUERY_LENGTH = 3

sealed class ColumnTemplateChoice {
    data class UseTemplate(val template: MetadataColumnTemplateDto) : ColumnTemplateChoice()

    data class UseSchema(val columnName: String, val schema: String) : ColumnTemplateChoice()

    data class AskForSchema(val group: GroupedColumnTemplateDto) : ColumnTemplateChoice()
}

fun resolveColumnTemplateChoice(
    group: GroupedColumnTemplateDto,
    defaultSchema: String
): ColumnTemplateChoice {
    if (group.schemaCount <= 1) {
        val template = group.sampleTemplate
        if (template != null) return ColumnTemplateChoice.UseTemplate(template)
        val onlySchema = group.schemas.singleOrNull()
        if (onlySchema != null) return ColumnTemplateChoice.UseSchema(group.columnName, onlySchema)
        return ColumnTemplateChoice.AskForSchema(group)
    }
    if (defaultSchema.isNotEmpty() && defaultSchema in group.schemas) {
        return ColumnTemplateChoice.UseSchema(group.columnName, defaultSchema)
    }
    return ColumnTemplateChoice.AskForSchema(group)
}

fun groupSubtitle(group: GroupedColumnTemplateDto): String =
    when {
        group.schemaCount > 1 -> "${group.columnType} · ${group.schemaCount} schemas"
        group.schemas.isNotEmpty() -> "${group.columnType} · ${group.schemas.first()}"
        else -> group.columnType
    }
