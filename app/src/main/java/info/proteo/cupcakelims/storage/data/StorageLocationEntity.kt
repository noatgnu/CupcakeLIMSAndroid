package info.proteo.cupcakelims.storage.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "storage_locations")
data class StorageLocationEntity(
    @PrimaryKey val serverId: Long,
    val name: String,
    val objectType: String = "shelf",
    val description: String? = null,
    val parentId: Long? = null,
    val parentName: String? = null,
    val canDelete: Boolean = false,
    val userUsername: String? = null,
    val accessLabGroupsCsv: String = "",
    val pngBase64: String? = null
)
