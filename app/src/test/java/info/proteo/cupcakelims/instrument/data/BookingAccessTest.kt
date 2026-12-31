package info.proteo.cupcakelims.instrument.data

import info.proteo.cupcakelims.data.db.InstanceMetadataEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookingAccessTest {

    private val user = InstanceMetadataEntity(currentUserId = 62, username = "seconduser")
    private val staff = user.copy(isStaff = true)
    private val orbitrap = InstrumentEntity(serverId = 7, name = "Orbitrap", ownerUsername = "testuser")

    @Test
    fun aUserWithoutABookingPermissionCannotBook() {
        assertFalse(BookingAccess(user, emptySet()).canBook(orbitrap))
    }

    @Test
    fun aUserWithABookingPermissionCanBook() {
        assertTrue(BookingAccess(user, setOf(7L)).canBook(orbitrap))
    }

    @Test
    fun theOwnerCanBookWithoutAPermissionRow() {
        assertTrue(BookingAccess(user, emptySet()).canBook(orbitrap.copy(ownerUsername = "SecondUser")))
    }

    @Test
    fun disabledOrClosedInstrumentsAreOnlyForStaff() {
        assertFalse(BookingAccess(user, setOf(7L)).canBook(orbitrap.copy(enabled = false)))
        assertFalse(BookingAccess(user, setOf(7L)).canBook(orbitrap.copy(acceptsBookings = false)))
        assertTrue(BookingAccess(staff, emptySet()).canBook(orbitrap.copy(enabled = false)))
    }

    @Test
    fun missingInstrumentsCannotBeBookedByAnyone() {
        assertFalse(BookingAccess(staff, null).canBook(orbitrap.copy(missingSince = 1L)))
    }

    @Test
    fun unknownPermissionsStillAllowBookingOffline() {
        assertTrue(BookingAccess(user, null).canBook(orbitrap))
        assertTrue(BookingAccess(null, null).canBook(orbitrap))
    }
}
