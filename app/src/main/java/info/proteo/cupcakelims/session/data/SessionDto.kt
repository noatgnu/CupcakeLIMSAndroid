package info.proteo.cupcakelims.session.data

import kotlinx.serialization.Serializable

@Serializable
data class SessionDto(
    val id: Long,
    val name: String? = null,
    val enabled: Boolean = false,
    val protocols: List<Long> = emptyList(),
    val status: String = "draft",
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val projects: List<Long>? = null,
    val owner: Long? = null,
    val ownerUsername: String? = null
)

@Serializable
data class CreateSessionRequest(
    val name: String?,
    val enabled: Boolean,
    val protocols: List<Long>,
    val projects: List<Long>? = null
)

@Serializable
data class UpdateSessionRequest(
    val name: String?,
    val enabled: Boolean,
    val projects: List<Long>? = null
)

@Serializable
data class StepAnnotationDto(
    val id: Long,
    val session: Long,
    val step: Long,
    val annotation: Long? = null,
    val annotationType: String = "text",
    val annotationText: String? = null,
    val fileUrl: String? = null,
    val transcription: String? = null,
    val language: String? = null,
    val translation: String? = null,
    val scratched: Boolean = false,
    val order: Int = 0,
    val annotationOwner: Long? = null,
    val annotationOwnerUsername: String? = null
)

@Serializable
data class AnnotationChunkedUploadResponse(
    val annotationId: Long? = null,
    val stepAnnotationId: Long? = null,
    val sessionAnnotationId: Long? = null,
    val message: String? = null,
    val warning: String? = null
)

@Serializable
data class AnnotationDataPayload(
    val annotationType: String? = null,
    val annotation: String? = null,
    val autoTranscribe: Boolean? = null,
    val scratched: Boolean? = null,
    val transcription: String? = null,
    val language: String? = null,
    val translation: String? = null
)

@Serializable
data class CreateStepAnnotationRequest(
    val session: Long,
    val step: Long,
    val order: Int,
    val annotationData: AnnotationDataPayload
)

@Serializable
data class UpdateStepAnnotationRequest(
    val annotationData: AnnotationDataPayload
)

@Serializable
data class CreateInstrumentUsageStepAnnotationRequest(
    val stepAnnotation: Long,
    val instrumentUsage: Long
)

@Serializable
data class InstrumentUsageStepAnnotationDto(
    val id: Long,
    val stepAnnotation: Long,
    val instrumentUsage: Long
)
