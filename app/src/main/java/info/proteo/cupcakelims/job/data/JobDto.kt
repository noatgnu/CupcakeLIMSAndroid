package info.proteo.cupcakelims.job.data

import info.proteo.cupcakelims.metadata.data.MetadataTableDto
import kotlinx.serialization.Serializable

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
    val project: Long? = null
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
data class UpdateFunderCostCenterRequest(
    val funder: String?,
    val costCenter: String?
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
