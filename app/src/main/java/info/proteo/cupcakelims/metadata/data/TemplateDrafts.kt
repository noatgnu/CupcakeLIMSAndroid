package info.proteo.cupcakelims.metadata.data

import info.proteo.cupcakelims.ontology.data.SdrfSchema

enum class TemplateVisibility(val wireValue: String, val label: String) {
    Private("private", "Private"),
    Group("group", "Lab Group"),
    Public("public", "Public");

    companion object {
        fun from(value: String?): TemplateVisibility = entries.firstOrNull { it.wireValue == value } ?: Private
    }
}

data class NewTableTemplateDraft(
    val fromSchemas: Boolean = false,
    val name: String = "",
    val description: String = "",
    val labGroupId: Long? = null,
    val selectedSchemas: Set<String> = emptySet(),
    val schemaSearch: String = ""
) {
    val canCreate: Boolean get() = name.isNotBlank() && (!fromSchemas || selectedSchemas.isNotEmpty())

    fun visibleSchemas(schemas: List<SdrfSchema>): List<SdrfSchema> {
        val query = schemaSearch.trim()
        if (query.isEmpty()) return schemas
        return schemas.filter { it.name.contains(query, ignoreCase = true) || it.label.contains(query, ignoreCase = true) }
    }
}

data class TableTemplateDetailsDraft(
    val name: String,
    val description: String,
    val visibility: TemplateVisibility,
    val labGroupId: Long?
) {
    val canSave: Boolean get() = name.isNotBlank() && (visibility != TemplateVisibility.Group || labGroupId != null)

    fun toRequest() = SaveMetadataTableTemplateRequest(
        name = name.trim(),
        description = description.trim().ifEmpty { null },
        labGroup = if (visibility == TemplateVisibility.Group) labGroupId else null,
        visibility = visibility.wireValue
    )

    companion object {
        fun from(template: MetadataTableTemplateDto) = TableTemplateDetailsDraft(
            name = template.name,
            description = template.description.orEmpty(),
            visibility = TemplateVisibility.from(template.visibility),
            labGroupId = template.labGroup
        )
    }
}

data class NewTemplateColumnDraft(
    val name: String = "",
    val type: String = "characteristics",
    val ontologyType: String = "",
    val defaultValue: String = "",
    val autoReorder: Boolean = false
) {
    val canAdd: Boolean get() = name.isNotBlank()

    fun toRequest() = TemplateColumnDataRequest(
        name = name.trim(),
        type = type,
        ontologyType = ontologyType.trim().ifEmpty { null },
        value = defaultValue.trim().ifEmpty { null }
    )
}

data class ColumnTemplateDraft(
    val id: Long? = null,
    val name: String = "",
    val description: String = "",
    val category: String = "",
    val tags: String = "",
    val columnName: String = "",
    val columnType: String = "characteristics",
    val defaultPosition: String = "",
    val ontologyType: String = "",
    val defaultValue: String = "",
    val enableTypeahead: Boolean = true,
    val notAvailable: Boolean = false,
    val excelValidation: Boolean = true,
    val visibility: TemplateVisibility = TemplateVisibility.Private,
    val labGroupId: Long? = null
) {
    val canSave: Boolean
        get() = name.isNotBlank() && columnName.isNotBlank() && (visibility != TemplateVisibility.Group || labGroupId != null)

    fun toRequest() = SaveColumnTemplateRequest(
        name = name.trim(),
        description = description.trim().ifEmpty { null },
        columnName = columnName.trim(),
        columnType = columnType,
        ontologyType = ontologyType.trim().ifEmpty { null },
        defaultValue = defaultValue.trim().ifEmpty { null },
        defaultPosition = defaultPosition.trim().toIntOrNull(),
        visibility = visibility.wireValue,
        labGroup = if (visibility == TemplateVisibility.Group) labGroupId else null,
        category = category.trim().ifEmpty { null },
        enableTypeahead = enableTypeahead,
        notAvailable = notAvailable,
        excelValidation = excelValidation,
        tags = tags.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    )

    companion object {
        fun from(template: MetadataColumnTemplateDto) = ColumnTemplateDraft(
            id = template.id,
            name = template.name,
            description = template.description.orEmpty(),
            category = template.category.orEmpty(),
            tags = template.tags.joinToString(", "),
            columnName = template.columnName,
            columnType = template.columnType,
            defaultPosition = template.defaultPosition?.toString().orEmpty(),
            ontologyType = template.ontologyType.orEmpty(),
            defaultValue = template.defaultValue.orEmpty(),
            enableTypeahead = template.enableTypeahead,
            notAvailable = template.notAvailable,
            excelValidation = template.excelValidation,
            visibility = TemplateVisibility.from(template.visibility),
            labGroupId = template.labGroup
        )

        fun duplicateRequest(template: MetadataColumnTemplateDto) = from(template).copy(
            name = "${template.name} (Copy)",
            columnName = "${template.columnName}_copy",
            visibility = TemplateVisibility.Private
        ).toRequest().copy(labGroup = template.labGroup)
    }
}

enum class ColumnTemplateSort(val label: String) {
    Name("Name"),
    ColumnName("Column Name"),
    Type("Type"),
    Visibility("Visibility")
}

data class ColumnTemplateFilters(
    val search: String = "",
    val labGroupId: Long? = null,
    val visibility: TemplateVisibility? = null,
    val sort: ColumnTemplateSort = ColumnTemplateSort.Name,
    val ascending: Boolean = true
) {
    fun apply(templates: List<MetadataColumnTemplateDto>): List<MetadataColumnTemplateDto> {
        val query = search.trim()
        val filtered = templates.filter { template ->
            (query.isEmpty() || template.name.contains(query, true) || template.columnName.contains(query, true)) &&
                (labGroupId == null || template.labGroup == labGroupId) &&
                (visibility == null || template.visibility == visibility.wireValue)
        }
        val key: (MetadataColumnTemplateDto) -> String = when (sort) {
            ColumnTemplateSort.Name -> { t -> t.name }
            ColumnTemplateSort.ColumnName -> { t -> t.columnName }
            ColumnTemplateSort.Type -> { t -> t.columnType }
            ColumnTemplateSort.Visibility -> { t -> t.visibility }
        }
        val sorted = filtered.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, key))
        return if (ascending) sorted else sorted.reversed()
    }
}

val TEMPLATE_SHARE_LEVELS = listOf("view" to "View", "use" to "Use", "edit" to "Edit")
