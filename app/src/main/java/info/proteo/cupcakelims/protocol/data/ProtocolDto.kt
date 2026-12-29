package info.proteo.cupcakelims.protocol.data

import kotlinx.serialization.Serializable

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
data class ImportProtocolFromUrlRequest(val url: String)

@Serializable
data class ReagentDto(
    val id: Long,
    val name: String,
    val unit: String
)

@Serializable
data class StepReagentDto(
    val id: Long,
    val step: Long,
    val reagent: ReagentDto,
    val quantity: Double = 0.0,
    val scalable: Boolean = false,
    val scalableFactor: Double = 1.0
)

@Serializable
data class CreateReagentRequest(val name: String, val unit: String)

@Serializable
data class CreateStepReagentRequest(
    val step: Long,
    val reagentId: Long,
    val quantity: Double,
    val scalable: Boolean,
    val scalableFactor: Double
)

@Serializable
data class UpdateStepReagentRequest(
    val quantity: Double,
    val scalable: Boolean,
    val scalableFactor: Double
)

@Serializable
data class ProtocolDto(
    val id: Long,
    val protocolTitle: String,
    val protocolDescription: String? = null,
    val enabled: Boolean = false,
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val sections: List<SectionDto> = emptyList(),
    val owner: Long? = null,
    val ownerUsername: String? = null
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

@Serializable
data class ProtocolRatingDto(
    val id: Long,
    val protocol: Long,
    val user: Long? = null,
    val complexityRating: Int = 0,
    val durationRating: Int = 0
)

@Serializable
data class RateProtocolRequest(
    val protocolId: Long,
    val complexityRating: Int,
    val durationRating: Int
)

@Serializable
data class RateProtocolResponse(
    val message: String? = null,
    val rating: ProtocolRatingDto
)

@Serializable
data class ProtocolExportUrlResponse(val downloadUrl: String)
