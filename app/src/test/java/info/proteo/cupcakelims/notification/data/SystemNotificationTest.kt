package info.proteo.cupcakelims.notification.data

import info.proteo.cupcakelims.core.network.NetworkModule
import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemNotificationTest {
    private val json = NetworkModule.provideJson()

    private val page = """
        {"count": 4, "next": null, "previous": null, "results": [
          {"id": "a", "title": "Maintenance Completed: Orbitrap", "message": "Done", "notification_type": "maintenance",
           "priority": "normal", "sender": null, "sender_username": null, "is_read": false,
           "created_at": "2026-12-05T18:12:38.273526Z", "related_object_type": "instrument", "object_id": 1,
           "data": {"maintenance_type": "Routine"}},
          {"id": "b", "title": "Hello", "message": "From a person", "notification_type": "user", "priority": "normal",
           "sender": 7, "is_read": false, "created_at": "2026-12-30T10:00:00Z", "data": {}},
          {"id": "c", "title": "Low Stock Alert: Trypsin", "message": "2 left", "notification_type": "inventory",
           "priority": "high", "sender": null, "is_read": true, "created_at": "2026-12-29T16:27:56Z",
           "related_object_type": "storedreagent", "object_id": 3, "data": {"link": "/reagents/3"}},
          {"id": "d", "title": "Usage approved", "message": "Approved", "notification_type": "system",
           "priority": "normal", "sender": null, "is_read": false, "created_at": "2026-12-28T09:00:00Z",
           "related_object_type": "instrumentusage", "object_id": 12, "data": {}}
        ]}
    """.trimIndent()

    private fun decode(): List<SystemNotificationDto> =
        json.decodeFromString<PaginatedResponse<SystemNotificationDto>>(page).results

    @Test
    fun keepsOnlyNotificationsWithoutASenderNewestFirst() {
        val kept = systemOnly(decode())
        assertEquals(listOf("c", "d", "a"), kept.map { it.id })
        assertFalse(kept.any { it.sender != null })
    }

    @Test
    fun decodesTheServerShape() {
        val first = decode().first()
        assertEquals("maintenance", first.notificationType)
        assertFalse(first.isRead)
        assertEquals(1L, first.objectId)
        assertTrue(first.createdInstant != null)
    }

    @Test
    fun linksInstrumentsAndStoredReagentsOnly() {
        val byId = decode().associateBy { it.id }
        assertEquals(SystemNotificationTarget.Instrument(1), byId.getValue("a").target)
        assertEquals(SystemNotificationTarget.StoredReagent(3), byId.getValue("c").target)
        assertNull(byId.getValue("d").target)
        assertNull(byId.getValue("b").target)
    }
}
