package info.proteo.cupcakelims.metadata.data

import kotlinx.serialization.Serializable

@Serializable
data class FavouriteMetadataOptionDto(
    val id: Long,
    val name: String,
    val type: String,
    val value: String? = null,
    val displayValue: String? = null,
    val userUsername: String? = null,
    val labGroup: Long? = null,
    val labGroupName: String? = null,
    val isGlobal: Boolean = false
)

@Serializable
data class CreateFavouriteMetadataOptionRequest(
    val name: String,
    val type: String,
    val value: String,
    val displayValue: String? = null,
    val labGroup: Long? = null,
    val isGlobal: Boolean = false
)

enum class FavouriteScope { PERSONAL, LAB_GROUP, GLOBAL }
