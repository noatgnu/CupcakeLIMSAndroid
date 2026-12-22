package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.transcription.data.TranscriptionTermEntity
import info.proteo.cupcakelims.transcription.data.TranscriptionTermScope
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class PortableTranscriptionTermRecordV1Test {
    private val projectClientId = "10000000-0000-4000-8000-000000000002"

    @Test
    fun projectTermRoundTripsAndKeepsOnlyItsOwnParent() {
        val entity = TranscriptionTermEntity(
            clientId = "10000000-0000-4000-8000-000000000041",
            serverId = 702,
            text = "LRRK2",
            spokenForm = "lark two",
            scope = TranscriptionTermScope.PROJECT.wireValue,
            projectClientId = projectClientId,
            projectServerId = 101,
            protocolServerId = 55,
            canEdit = false,
            pendingUpdate = true,
            createdAt = 1765632000001
        )
        val record = PortableTranscriptionTermRecordV1.from(entity, projectClientId, "10000000-0000-4000-8000-000000000013")
        assertNull(record.protocolId)
        assertNull(record.protocolServerId)
        val decoded = PortableTranscriptionTermRecordV1.decode(Json.encodeToString(record))
        assertEquals(record, decoded)
        assertEquals("101", decoded.projectServerId)
        assertEquals("lark two", decoded.spokenForm)
    }

    @Test
    fun recordsWhoseScopeDoesNotMatchTheirParentAreRejected() {
        val base = """"id":"10000000-0000-4000-8000-000000000042","text":"Superdex 75","spokenForm":"","canEdit":true,""" +
            """"pendingDeletion":false,"pendingUpdate":false,"createdAtUnixMs":1"""
        PortableTranscriptionTermRecordV1.decode("""{$base,"scope":"global"}""")
        assertThrows(IllegalArgumentException::class.java) {
            PortableTranscriptionTermRecordV1.decode("""{$base,"scope":"project","protocolId":"10000000-0000-4000-8000-000000000013"}""")
        }
        assertThrows(IllegalArgumentException::class.java) {
            PortableTranscriptionTermRecordV1.decode("""{$base,"scope":"protocol"}""")
        }
        assertThrows(IllegalArgumentException::class.java) {
            PortableTranscriptionTermRecordV1.decode("""{$base,"scope":"lab"}""")
        }
    }
}
