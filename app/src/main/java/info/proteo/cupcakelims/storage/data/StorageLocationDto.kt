package info.proteo.cupcakelims.storage.data

import kotlinx.serialization.Serializable

@Serializable
data class StorageLocationDto(
    val id: Long,
    val objectName: String,
    val objectType: String = "shelf",
    val objectDescription: String? = null,
    val storedAt: Long? = null,
    val storedAtName: String? = null,
    val canDelete: Boolean = false,
    val userUsername: String? = null,
    val accessLabGroups: List<Long> = emptyList(),
    val pngBase64: String? = null
)

@Serializable
data class CreateStorageLocationRequest(
    val objectName: String,
    val objectType: String,
    val objectDescription: String?,
    val storedAt: Long?
)

@Serializable
data class UpdateStorageLocationAccessRequest(
    val accessLabGroups: List<Long>
)
