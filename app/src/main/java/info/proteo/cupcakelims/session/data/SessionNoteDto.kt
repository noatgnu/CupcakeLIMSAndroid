package info.proteo.cupcakelims.session.data

import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import kotlinx.serialization.Serializable

@Serializable
data class SessionAnnotationDto(
    val id: Long,
    val session: Long,
    val annotation: Long? = null,
    val annotationType: String = "text",
    val annotationText: String? = null,
    val scratched: Boolean = false,
    val order: Int = 0,
    val transcription: String? = null,
    val language: String? = null,
    val translation: String? = null,
    val fileUrl: String? = null,
    val metadataTableId: Long? = null,
    val metadataTableName: String? = null,
    val annotationOwner: Long? = null,
    val annotationOwnerUsername: String? = null
)

@Serializable
data class CreateSessionAnnotationRequest(
    val session: Long,
    val order: Int,
    val annotationData: AnnotationDataPayload
)

@Serializable
data class AddSessionAnnotationColumnRequest(
    val name: String,
    val type: String = "characteristics",
    val value: String
)

@Serializable
data class SessionAnnotationColumnAddedResponse(
    val column: MetadataColumnDto
)

@Serializable
data class SessionAnnotationColumnValueRequest(
    val value: String
)

@Serializable
data class SessionAnnotationMessageResponse(
    val message: String? = null
)

@Serializable
data class SetSessionAnnotationMetadataValuePayload(
    val columnName: String,
    val value: String
)
