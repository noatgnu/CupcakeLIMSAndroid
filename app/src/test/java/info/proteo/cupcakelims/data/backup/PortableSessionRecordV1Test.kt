package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.session.data.SessionEntity
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class PortableSessionRecordV1Test {
    @Test
    fun preservesSourceAndNotebookIdentifiersWithoutRounding() {
        val session = SessionEntity(
            clientId = "00000000-0000-0000-0000-000000000001",
            serverId = Long.MAX_VALUE,
            name = "Offline session",
            protocolServerIds = listOf(42),
            protocolClientIds = listOf("A0000000-0000-0000-0000-000000000001"),
            projectIds = listOf(7),
            isLocallyAuthored = true,
            createdAt = 1_500
        )
        val record = PortableSessionRecordV1.from(session)
        assertEquals(listOf("a0000000-0000-0000-0000-000000000001"), record.protocolIds)
        assertEquals(listOf("42"), record.source.protocolServerIds)
        assertEquals(listOf("7"), record.source.projectServerIds)
        assertEquals("9223372036854775807", record.source.serverId)
        assertEquals(true, record.isLocallyAuthored)
        assertEquals(1_500L, record.createdAtUnixMs)
        assertEquals(record, PortableSessionRecordV1.decode(Json.encodeToString(record)))
    }

    @Test
    fun decodesOlderOptionalFieldsAndRejectsInvalidSourceIds() {
        val json = """{"id":"00000000-0000-0000-0000-000000000001","enabled":false,"status":"draft","createdAtUnixMs":0,"protocolIds":[],"source":{"protocolServerIds":["42"]}}"""
        val record = PortableSessionRecordV1.decode(json)
        assertNull(record.source.projectServerIds)
        assertNull(record.isRunning)
        assertThrows(IllegalArgumentException::class.java) {
            PortableSessionRecordV1.decode(json.replace("\"42\"", "\"042\""))
        }
    }

    @Test
    fun encodesAndValidatesOptionalChecklistProgressFields() {
        val stepId = "10000000-0000-4000-8000-000000000015"
        val reagentId = "10000000-0000-4000-8000-000000000019"
        val session = SessionEntity(
            clientId = "00000000-0000-4000-8000-000000000001",
            name = "Checklist Session",
            enabled = true,
            status = "active",
            createdAt = 1_500
        )

        val emptyRecord = PortableSessionRecordV1.from(session)
        assertNull(emptyRecord.completedStepIds)
        assertNull(emptyRecord.completedStepReagentIds)

        val populated = PortableSessionRecordV1.from(
            session = session,
            completedStepIds = listOf(stepId.uppercase()),
            completedStepReagentIds = listOf(reagentId)
        )
        assertEquals(listOf(stepId), populated.completedStepIds)
        assertEquals(listOf(reagentId), populated.completedStepReagentIds)
        assertEquals(populated, PortableSessionRecordV1.decode(Json.encodeToString(populated)))

        val badJson = """{"id":"00000000-0000-4000-8000-000000000001","enabled":true,"status":"active","createdAtUnixMs":0,"protocolIds":[],"completedStepIds":["not-a-uuid"],"source":{"protocolServerIds":[]}}"""
        assertThrows(IllegalArgumentException::class.java) {
            PortableSessionRecordV1.decode(badJson)
        }
    }
}
