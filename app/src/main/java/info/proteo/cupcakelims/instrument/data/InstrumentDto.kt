package info.proteo.cupcakelims.instrument.data

import kotlinx.serialization.Serializable

/**
 * Wire shape verified against the Django source (`ccm/models.py`,
 * `ccm/serializers.py`) — fields are already camelCase on the wire.
 */
@Serializable
data class InstrumentDto(
    val id: Long,
    val instrumentName: String,
    val instrumentDescription: String? = null,
    val enabled: Boolean = true,
    val acceptsBookings: Boolean = true,
    val allowOverlappingBookings: Boolean = false,
    val maintenanceOverdue: Boolean = false,
    val ownerUsername: String? = null,
    val metadataTableId: Long? = null
)

@Serializable
data class CreateInstrumentRequest(
    val instrumentName: String,
    val instrumentDescription: String?,
    val enabled: Boolean,
    val acceptsBookings: Boolean,
    val allowOverlappingBookings: Boolean
)

@Serializable
data class BookingDto(
    val id: Long,
    val instrument: Long,
    val timeStarted: String? = null,
    val timeEnded: String? = null,
    val description: String? = null,
    val maintenance: Boolean = false,
    val approved: Boolean = false
)

@Serializable
data class CreateBookingRequest(
    val instrument: Long,
    val timeStarted: String,
    val timeEnded: String?,
    val description: String,
    val maintenance: Boolean
)

@Serializable
data class MaintenanceLogDto(
    val id: Long,
    val instrument: Long? = null,
    val maintenanceDate: String? = null,
    val maintenanceType: String = "routine",
    val status: String = "pending",
    val maintenanceDescription: String? = null,
    val maintenanceNotes: String? = null
)

@Serializable
data class CreateMaintenanceLogRequest(
    val instrument: Long,
    val maintenanceDate: String?,
    val maintenanceType: String,
    val status: String,
    val maintenanceDescription: String?,
    val maintenanceNotes: String?
)

@Serializable
data class UpdateMaintenanceLogStatusRequest(
    val status: String
)
