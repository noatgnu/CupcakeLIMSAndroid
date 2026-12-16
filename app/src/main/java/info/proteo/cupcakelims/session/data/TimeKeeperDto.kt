package info.proteo.cupcakelims.session.data

import kotlinx.serialization.Serializable

@Serializable
data class TimeKeeperDto(
    val id: Long,
    val session: Long? = null,
    val step: Long? = null,
    val started: Boolean = false,
    val startTime: String? = null,
    val currentDuration: Int? = null,
    val originalDuration: Int? = null,
    val user: Long? = null,
    val userUsername: String? = null
)

@Serializable
data class CreateTimeKeeperRequest(
    val session: Long,
    val step: Long?,
    val currentDuration: Int,
    val originalDuration: Int
)

@Serializable
data class TimeKeeperActionResponse(
    val message: String? = null,
    val timeKeeper: TimeKeeperDto
)
