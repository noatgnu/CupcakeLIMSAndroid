package info.proteo.cupcakelims.instrument.data

import info.proteo.cupcakelims.instrument.ui.ContactDraft
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SupportInformationDraftTest {
    @Test
    fun needsAtLeastOneIdentifyingField() {
        assertFalse(SupportInformationDraft().canSave)
        assertTrue(SupportInformationDraft(serialNumber = "SN-1").canSave)
    }

    @Test
    fun rejectsBadFrequencyAndDates() {
        assertEquals("Enter a whole number of days", SupportInformationDraft(vendorName = "V", maintenanceFrequencyDays = "0").frequencyError)
        assertEquals("Use YYYY-MM-DD", SupportInformationDraft(vendorName = "V", warrantyEndDate = "31/12/2027").dateError)
        assertEquals(
            "The warranty ends before it starts",
            SupportInformationDraft(vendorName = "V", warrantyStartDate = "2027-01-01", warrantyEndDate = "2026-01-01").dateError
        )
        assertNull(SupportInformationDraft(vendorName = "V", warrantyStartDate = "2026-01-01", warrantyEndDate = "2027-01-01").dateError)
    }

    @Test
    fun clearedFieldsAreSentAsNullSoTheServerForgetsThem() {
        val body = SupportInformationDraft(id = 4, vendorName = " Thermo ", maintenanceFrequencyDays = "90").toBody()

        assertEquals(JsonPrimitive("Thermo"), body["vendor_name"])
        assertEquals(JsonPrimitive(90), body["maintenance_frequency_days"])
        assertEquals(JsonNull, body["serial_number"])
        assertEquals(JsonNull, body["warranty_end_date"])
    }

    @Test
    fun warrantyStateFollowsTheEndDate() {
        assertEquals(WarrantyState.None, warrantyState(null, "2026-12-29"))
        assertEquals(WarrantyState.Expired, warrantyState("2026-12-28", "2026-12-29"))
        assertEquals(WarrantyState.EndingSoon, warrantyState("2027-01-15", "2026-12-29"))
        assertEquals(WarrantyState.Active, warrantyState("2027-12-31", "2026-12-29"))
    }

    @Test
    fun contactDraftOnlySendsFilledMethods() {
        val details = ContactDraft(supportId = 1, asVendor = true, name = "Field service", email = "help@example.com").details()

        assertEquals(listOf(CreateContactDetailRequest("Email", "email", "help@example.com")), details)
    }
}
