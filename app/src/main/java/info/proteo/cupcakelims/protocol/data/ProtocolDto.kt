package info.proteo.cupcakelims.protocol.data

import kotlinx.serialization.Serializable

/**
 * Wire shapes verified against the Django source
 * (`ccrv/serializers.py`, `ccrv/models.py`) — field names are
 * `protocol_title`/`protocol_description` etc., not the simplified
 * `title`/`description` doc 02's `CreateProtocolPayload` implied.
 */
@Serializable
data class StepDto(
    val id: Long,
    val protocol: Long,
    val stepSection: Long? = null,
    val stepDescription: String,
    val stepDuration: Int? = null,
    val order: Int = 0
)

@Serializable
data class SectionDto(
    val id: Long,
    val protocol: Long,
    val sectionDescription: String? = null,
    val sectionDuration: Int? = null,
    val order: Int = 0,
    val steps: List<StepDto> = emptyList()
)

@Serializable
data class ProtocolDto(
    val id: Long,
    val protocolTitle: String,
    val protocolDescription: String? = null,
    val enabled: Boolean = false,
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val sections: List<SectionDto> = emptyList()
)

@Serializable
data class PaginatedResponse<T>(
    val count: Int,
    val next: String? = null,
    val previous: String? = null,
    val results: List<T>
)

@Serializable
data class CreateProtocolRequest(
    val protocolTitle: String,
    val protocolDescription: String?,
    val enabled: Boolean
)

@Serializable
data class CreateSectionRequest(
    val protocol: Long,
    val sectionDescription: String?,
    val order: Int,
    val sectionDuration: Int? = null
)

@Serializable
data class CreateStepRequest(
    val protocol: Long,
    val stepSection: Long,
    val stepDescription: String,
    val order: Int,
    val stepDuration: Int? = null
)

@Serializable
data class UpdateSectionRequest(
    val sectionDescription: String?
)

@Serializable
data class UpdateStepRequest(
    val stepDescription: String,
    val stepDuration: Int? = null
)
