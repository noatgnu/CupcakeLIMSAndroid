package info.proteo.cupcakelims.metadata.data

import kotlinx.serialization.Serializable

val METADATA_COLUMN_TYPE_OPTIONS = listOf("characteristics", "comment", "factor_value", "source_name", "special")

@Serializable
data class MetadataColumnDto(
    val id: Long,
    val name: String,
    val displayName: String? = null,
    val type: String,
    val columnPosition: Int = 0,
    val value: String? = null,
    val mandatory: Boolean = false,
    val hidden: Boolean = false,
    val readonly: Boolean = false,
    val staffOnly: Boolean = false
)

@Serializable
data class MetadataTableDto(
    val id: Long,
    val name: String? = null,
    val sampleCount: Int = 0,
    val columns: List<MetadataColumnDto> = emptyList(),
    val canEdit: Boolean = false
)

@Serializable
data class AddMetadataColumnRequest(
    val name: String,
    val type: String,
    val value: String?
)

@Serializable
data class AddMetadataColumnResponse(
    val column: MetadataColumnDto
)

@Serializable
data class UpdateMetadataValueRequest(
    val columnId: Long,
    val value: String
)

@Serializable
data class CreateMetadataColumnRequest(
    val metadataTable: Long,
    val name: String,
    val type: String,
    val value: String?
)

@Serializable
data class PatchMetadataColumnValueRequest(
    val value: String
)

@Serializable
data class CreateMetadataTableTemplateRequest(
    val name: String
)

@Serializable
data class MetadataTableTemplateDto(
    val id: Long,
    val name: String,
    val description: String? = null,
    val ownerUsername: String? = null,
    val labGroup: Long? = null,
    val visibility: String = "private",
    val isDefault: Boolean = false,
    val columnCount: Int = 0,
    val schemaNames: List<String> = emptyList(),
    val canEdit: Boolean = false,
    val canDelete: Boolean = false
)

@Serializable
data class MetadataColumnTemplateDto(
    val id: Long,
    val name: String,
    val description: String? = null,
    val columnName: String,
    val columnType: String,
    val defaultValue: String? = null,
    val defaultPosition: Int? = null,
    val ontologyType: String? = null,
    val visibility: String = "private",
    val ownerUsername: String? = null,
    val labGroupName: String? = null,
    val schemaName: String? = null,
    val sourceSchema: String? = null,
    val isActive: Boolean = true,
    val usageCount: Int = 0,
    val tags: List<String> = emptyList(),
    val category: String? = null,
    val canEdit: Boolean = false,
    val canDelete: Boolean = false
)

