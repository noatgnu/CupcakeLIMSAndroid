package info.proteo.cupcakelims.session.data

import kotlinx.serialization.Serializable

/** Verified against `ccrv/serializers.py` `SessionSerializer`/`SessionCreateSerializer`. */
@Serializable
data class SessionDto(
    val id: Long,
    val name: String? = null,
    val enabled: Boolean = false,
    val protocols: List<Long> = emptyList(),
    val status: String = "draft",
    val createdAt: String? = null,
    val updatedAt: String? = null
)

@Serializable
data class CreateSessionRequest(
    val name: String?,
    val enabled: Boolean,
    val protocols: List<Long>
)

@Serializable
data class UpdateSessionRequest(
    val name: String?,
    val enabled: Boolean
)

@Serializable
data class StepAnnotationDto(
    val id: Long,
    val session: Long,
    val step: Long,
    val annotationType: String = "text",
    val annotationText: String? = null,
    val scratched: Boolean = false,
    val order: Int = 0
)

@Serializable
data class AnnotationDataPayload(
    val annotationType: String? = null,
    val annotation: String? = null,
    val autoTranscribe: Boolean? = null,
    val scratched: Boolean? = null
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
