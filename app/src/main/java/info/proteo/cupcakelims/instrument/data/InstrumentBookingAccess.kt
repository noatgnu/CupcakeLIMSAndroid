package info.proteo.cupcakelims.instrument.data

import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.db.InstanceMetadataEntity
import javax.inject.Inject
import javax.inject.Singleton

data class BookingAccess(
    val account: InstanceMetadataEntity? = null,
    val bookableInstrumentIds: Set<Long>? = null
) {
    fun canBook(instrument: InstrumentEntity): Boolean {
        if (instrument.missingSince != null) return false
        if (account?.isStaff == true) return true
        if (!instrument.enabled || !instrument.acceptsBookings) return false
        val username = account?.username
        if (username != null && instrument.ownerUsername.equals(username, ignoreCase = true)) return true
        return bookableInstrumentIds?.contains(instrument.serverId) ?: true
    }
}

@Singleton
class InstrumentBookingPermissions @Inject constructor(
    private val databaseProvider: CupcakeDatabaseProvider,
    private val managementRepository: InstrumentManagementRepository
) {
    suspend fun load(instanceId: String?): BookingAccess {
        val account = databaseProvider.databaseFor(instanceId).instanceMetadataDao().get()
        val userId = account?.currentUserId
        if (account?.isStaff == true || userId == null) return BookingAccess(account)
        val ids = managementRepository.bookableInstrumentIds(instanceId, userId).getOrNull()
        return BookingAccess(account, ids)
    }
}
