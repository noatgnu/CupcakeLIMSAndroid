package info.proteo.cupcakelims.instrument.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "instruments")
data class InstrumentEntity(
    @PrimaryKey val serverId: Long,
    val name: String,
    val description: String? = null,
    val enabled: Boolean = true,
    val acceptsBookings: Boolean = true,
    val allowOverlappingBookings: Boolean = false,
    val maintenanceOverdue: Boolean = false,
    val ownerUsername: String? = null,
    val metadataTableId: Long? = null,
    val missingSince: Long? = null
)

internal fun instrumentEntityFrom(dto: InstrumentDto) = InstrumentEntity(
    serverId = dto.id,
    name = dto.instrumentName,
    description = dto.instrumentDescription,
    enabled = dto.enabled,
    acceptsBookings = dto.acceptsBookings,
    allowOverlappingBookings = dto.allowOverlappingBookings,
    maintenanceOverdue = dto.maintenanceOverdue,
    ownerUsername = dto.ownerUsername,
    metadataTableId = dto.metadataTableId
)
