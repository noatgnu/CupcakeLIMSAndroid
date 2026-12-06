package info.proteo.cupcakelims.project.data

import kotlinx.serialization.Serializable

@Serializable
data class ProjectDto(
    val id: Long,
    val projectName: String,
    val projectDescription: String? = null,
    val ownerUsername: String? = null,
    val sessionCount: Int = 0,
    val activeSessionCount: Int = 0,
    val createdAt: String? = null
)

@Serializable
data class CreateProjectRequest(
    val projectName: String,
    val projectDescription: String?
)

@Serializable
data class UpdateProjectRequest(
    val projectName: String,
    val projectDescription: String?
)
