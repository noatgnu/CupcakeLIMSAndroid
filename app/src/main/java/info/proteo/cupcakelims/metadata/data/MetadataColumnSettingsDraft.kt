package info.proteo.cupcakelims.metadata.data

data class MetadataColumnSettingsDraft(
    val columnId: Long,
    val name: String,
    val type: String,
    val ontologyType: String,
    val mandatory: Boolean,
    val hidden: Boolean,
    val readonly: Boolean,
    val staffOnly: Boolean
) {
    val typeOptions: List<String> get() = if (type in COLUMN_TYPES) COLUMN_TYPES else COLUMN_TYPES + type

    val canSave: Boolean get() = name.isNotBlank()

    fun toRequest(): UpdateMetadataColumnSettingsRequest = UpdateMetadataColumnSettingsRequest(
        name = name.trim(),
        type = type,
        mandatory = mandatory,
        hidden = hidden,
        readonly = readonly,
        staffOnly = staffOnly,
        ontologyType = ontologyType.trim()
    )

    companion object {
        val COLUMN_TYPES = listOf("characteristics", "comment", "factor_value", "source_name", "special")

        fun from(column: MetadataColumnDto) = MetadataColumnSettingsDraft(
            columnId = column.id,
            name = column.name,
            type = column.type,
            ontologyType = column.ontologyType.orEmpty(),
            mandatory = column.mandatory,
            hidden = column.hidden,
            readonly = column.readonly,
            staffOnly = column.staffOnly
        )
    }
}
