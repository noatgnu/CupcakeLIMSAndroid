package info.proteo.cupcakelims.asynctask.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class AsyncTaskDto(
    val id: String,
    val taskType: String,
    val taskTypeDisplay: String? = null,
    val status: String,
    val statusDisplay: String? = null,
    val metadataTable: Long? = null,
    val metadataTableName: String? = null,
    val progressPercentage: Double = 0.0,
    val progressDescription: String? = null,
    val createdAt: String? = null,
    val startedAt: String? = null,
    val completedAt: String? = null,
    val duration: Double? = null,
    val errorMessage: String? = null
) {
    val isTerminal: Boolean
        get() = status == "SUCCESS" || status == "FAILURE" || status == "CANCELLED"
}

@Serializable
data class AsyncTaskDownloadUrlDto(
    val downloadUrl: String,
    val filename: String? = null,
    val contentType: String? = null,
    val fileSize: Long? = null
)

@Serializable
data class MetadataExportRequestDto(
    val metadataTableId: Long,
    val metadataColumnIds: List<Long>,
    val sampleNumber: Int,
    val includePools: Boolean = false,
    val includeAnnotationTool: Boolean = false,
    val annotationTool: String? = null
)

@Serializable
data class TaskCreateResponseDto(
    val taskId: String,
    val message: String? = null
)

@Serializable
data class AsyncTaskDetailDto(
    val id: String,
    val taskType: String,
    val status: String,
    val metadataTableId: Long? = null,
    val metadataTableName: String? = null,
    val progressPercentage: Double = 0.0,
    val progressDescription: String? = null,
    val errorMessage: String? = null,
    val result: JsonElement? = null
) {
    val isTerminal: Boolean
        get() = status == "SUCCESS" || status == "FAILURE" || status == "CANCELLED"
}

@Serializable
data class ValidationSchemaDto(
    val name: String,
    val displayName: String? = null,
    val description: String? = null,
    val columnCount: Int = 0,
    val usableAlone: Boolean = true,
    val layer: String? = null,
    val status: String? = null
)

@Serializable
data class TableValidationRequestDto(
    val metadataTableId: Long,
    val schemaNames: List<String>,
    val skipOntology: Boolean,
    val includePools: Boolean,
    val validateSdrfFormat: Boolean
)
