package info.proteo.cupcakelims.job.data

import info.proteo.cupcakelims.metadata.data.MetadataTableDto
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
data class JobDto(
    val id: Long,
    val jobName: String? = null,
    val jobType: String = "analysis",
    val status: String = "draft",
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val submittedAt: String? = null,
    val completedAt: String? = null,
    val funder: String? = null,
    val costCenter: String? = null,
    val labGroup: Long? = null,
    val labGroupName: String? = null,
    val staffUsernames: List<String> = emptyList(),
    val metadataTable: Long? = null,
    val metadataTableName: String? = null,
    val canEditStaffOnlyColumns: Boolean = false,
    val project: Long? = null,
    val userUsername: String? = null,
    val instrument: Long? = null
)

@Serializable
data class InstrumentUsageJobAnnotationDto(
    val id: Long,
    val instrumentJobAnnotation: Long,
    val instrumentUsage: Long
)

@Serializable
data class CreateInstrumentUsageJobAnnotationRequest(
    val instrumentJobAnnotation: Long,
    val instrumentUsage: Long
)

@Serializable
data class UpdateJobInstrumentRequest(
    val instrument: Long
)

@Serializable
data class ProjectColumnHistory(
    val values: List<String> = emptyList(),
    val sessionAnnotationValues: List<String> = emptyList()
)

@Serializable
data class CreateJobRequest(
    val jobName: String?,
    val jobType: String,
    val project: Long? = null
)

@Serializable
data class UpdateLabGroupRequest(
    val labGroup: Long?
)

@Serializable
data class UpdateStaffRequest(
    val staff: List<Long>
)

@Serializable
data class JobActionResponse(
    val message: String? = null,
    val job: JobDto
)

@Serializable
data class CreateMetadataFromTemplateRequest(
    val templateId: Long,
    val sampleCount: Int
)

@Serializable
data class CreateMetadataFromTemplateResponse(
    val message: String? = null,
    val metadataTable: MetadataTableDto,
    val jobId: Long
)

@Serializable
data class JobNoteDto(
    val id: Long,
    val instrumentJob: Long,
    val annotation: Long? = null,
    val annotationText: String? = null,
    val annotationType: String? = null,
    val role: String = "user",
    val order: Int = 0,
    val annotationUser: String? = null,
    val transcribed: Boolean? = null,
    val transcription: String? = null,
    val language: String? = null,
    val translation: String? = null,
    val scratched: Boolean? = null,
    val fileUrl: String? = null,
    val canEdit: Boolean? = null,
    val canDelete: Boolean? = null,
    val createdAt: String? = null
)

@Serializable
data class JobNoteTextData(
    val annotationType: String = "text",
    val annotation: String,
    val autoTranscribe: Boolean = false
)

@Serializable
data class CreateJobNoteRequest(
    val instrumentJob: Long,
    val annotationData: JobNoteTextData,
    val role: String? = null
)

@Serializable
data class JobNoteTranscriptionData(
    val transcription: String?,
    val language: String?,
    val translation: String?
)

@Serializable
data class UpdateJobNoteTranscriptionRequest(
    val annotationData: JobNoteTranscriptionData
)

@Serializable
data class UpdateJobNoteScratchedRequest(
    val scratched: Boolean
)

@Serializable
data class JobNoteUploadResponse(
    val annotationId: Long? = null,
    val instrumentJobAnnotationId: Long? = null,
    val message: String? = null,
    val warning: String? = null,
    val error: String? = null
)

@Serializable
data class JobDetailsDto(
    val id: Long,
    val jobName: String? = null,
    val sampleNumber: Int? = null,
    val searchEngine: String? = null,
    val searchEngineVersion: String? = null,
    val method: String? = null,
    val location: String? = null,
    val canEdit: Boolean = false
)

data class JobDetailsUpdate(
    val jobName: String,
    val sampleNumber: Int,
    val searchEngine: String?,
    val searchEngineVersion: String?,
    val method: String?,
    val location: String?
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("job_name", jobName)
        put("sample_number", sampleNumber)
        put("search_engine", searchEngine)
        put("search_engine_version", searchEngineVersion)
        put("method", method)
        put("location", location)
    }
}

@Serializable
data class JobAutocompleteFields(
    val funders: List<String> = emptyList(),
    val costCenters: List<String> = emptyList(),
    val searchEngines: Map<String, List<String>> = emptyMap()
) {
    val searchEngineNames: List<String>
        get() = searchEngines.keys.sortedWith(String.CASE_INSENSITIVE_ORDER)

    fun versionsFor(searchEngine: String): List<String> {
        val trimmed = searchEngine.trim()
        return searchEngines.entries.firstOrNull { it.key.equals(trimmed, ignoreCase = true) }?.value.orEmpty()
    }
}

fun fundingJson(funder: String?, costCenter: String?): JsonObject = buildJsonObject {
    put("funder", funder)
    put("cost_center", costCenter)
}
