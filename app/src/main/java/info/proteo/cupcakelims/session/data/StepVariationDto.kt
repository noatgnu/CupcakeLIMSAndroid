package info.proteo.cupcakelims.session.data

import kotlinx.serialization.Serializable

@Serializable
data class StepVariationDto(
    val id: Long,
    val step: Long,
    val session: Long? = null,
    val variationDescription: String,
    val variationDuration: Int
)

@Serializable
data class CreateStepVariationRequest(
    val step: Long,
    val session: Long?,
    val variationDescription: String,
    val variationDuration: Int
)
