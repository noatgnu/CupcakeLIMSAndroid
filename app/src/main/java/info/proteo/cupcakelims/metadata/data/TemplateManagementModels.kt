package info.proteo.cupcakelims.metadata.data

import kotlinx.serialization.Serializable

@Serializable
data class SaveMetadataTableTemplateRequest(
    val name: String,
    val description: String?,
    val labGroup: Long?,
    val visibility: String
)

@Serializable
data class CreateTableTemplateFromSchemaRequest(
    val name: String,
    val schemas: List<String>,
    val description: String?,
    val labGroup: Long?,
    val visibility: String
)

@Serializable
data class DuplicateMetadataTableTemplateRequest(
    val name: String,
    val description: String?,
    val userColumnIds: List<Long>,
    val visibility: String
)

@Serializable
data class TemplateColumnDataRequest(
    val name: String,
    val type: String,
    val ontologyType: String?,
    val value: String?
)

@Serializable
data class AddTemplateColumnRequest(
    val columnData: TemplateColumnDataRequest,
    val autoReorder: Boolean?
)

@Serializable
data class AddTemplateColumnResponse(
    val message: String? = null,
    val column: MetadataColumnDto
)

@Serializable
data class TemplateColumnIdRequest(val columnId: Long)

@Serializable
data class ReorderTemplateColumnRequest(val columnId: Long, val newPosition: Int)

@Serializable
data class DuplicateTemplateColumnRequest(val columnId: Long, val newName: String)

@Serializable
data class DuplicateTemplateColumnResponse(
    val message: String? = null,
    val column: MetadataColumnDto
)

@Serializable
data class SyncTemplateFromSchemasRequest(
    val addNew: Boolean,
    val updateExisting: Boolean,
    val removeOrphans: Boolean
)

@Serializable
data class SyncTemplateFromSchemasResponse(
    val message: String? = null,
    val added: Int = 0,
    val updated: Int = 0,
    val removed: Int = 0
)

@Serializable
data class TemplateColumnIdsRequest(val columnIds: List<Long>)

@Serializable
data class BulkUpdateTemplateStaffOnlyRequest(val columnIds: List<Long>, val staffOnly: Boolean)

@Serializable
data class TemplateMessageResponse(val message: String? = null)

@Serializable
data class SaveColumnTemplateRequest(
    val name: String,
    val description: String?,
    val columnName: String,
    val columnType: String,
    val ontologyType: String?,
    val defaultValue: String?,
    val defaultPosition: Int?,
    val visibility: String,
    val labGroup: Long?,
    val category: String?,
    val enableTypeahead: Boolean,
    val notAvailable: Boolean,
    val excelValidation: Boolean,
    val tags: List<String>
)

@Serializable
data class ColumnTemplateShareDto(
    val id: Long,
    val template: Long,
    val user: Long,
    val userUsername: String,
    val sharedByUsername: String? = null,
    val permissionLevel: String
)

@Serializable
data class ShareColumnTemplateRequest(val userId: Long, val permissionLevel: String)

@Serializable
data class UnshareColumnTemplateRequest(val userId: Long)
