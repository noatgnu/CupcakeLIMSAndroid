package info.proteo.cupcakelims.protocolsio.data

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolsIOJsonSerializationTest {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        namingStrategy = JsonNamingStrategy.SnakeCase
    }

    @Test
    fun decodesAccountStatusWhenNotConnected() {
        val dto = json.decodeFromString<ProtocolsIOAccountStatusDto>("""{"connected": false}""")

        assertFalse(dto.connected)
        assertNull(dto.username)
    }

    @Test
    fun decodesAccountStatusWhenConnected() {
        val body = """
            {
                "connected": true, "username": "jdoe", "name": "Jane Doe",
                "connected_at": "2026-10-25T00:00:00Z", "last_used_at": null
            }
        """.trimIndent()

        val dto = json.decodeFromString<ProtocolsIOAccountStatusDto>(body)

        assertTrue(dto.connected)
        assertEquals("jdoe", dto.username)
        assertEquals("Jane Doe", dto.name)
    }

    @Test
    fun decodesBrowseFolderItemWithCompoundSnakeCaseKeys() {
        val body = """
            {
                "kind": "folder", "title": "Sample Prep", "guid": "abc", "parent_guid": "root",
                "has_subfolders": true, "workspace": {"id": 1, "title": "My Workspace"}
            }
        """.trimIndent()

        val dto = json.decodeFromString<ProtocolsIOBrowseItemDto>(body)

        assertTrue(dto.isFolder)
        assertEquals("abc", dto.guid)
        assertEquals("root", dto.parentGuid)
        assertEquals(true, dto.hasSubfolders)
        assertEquals("My Workspace", dto.workspace?.title)
    }

    @Test
    fun decodesBrowseProtocolItem() {
        val body = """
            {
                "kind": "protocol", "title": "Extraction Protocol", "id": 55, "uri": "extraction-protocol",
                "protocol_type": "protocol", "importable": true, "workspace": null
            }
        """.trimIndent()

        val dto = json.decodeFromString<ProtocolsIOBrowseItemDto>(body)

        assertFalse(dto.isFolder)
        assertEquals(55L, dto.id)
        assertEquals("extraction-protocol", dto.uri)
        assertEquals("protocol", dto.protocolType)
        assertEquals(true, dto.importable)
    }

    @Test
    fun decodesPageWrapperAroundWorkspaces() {
        val body = """
            {
                "items": [{"uri": "my-lab", "title": "My Lab", "description": "desc"}],
                "page": 1, "total_pages": 1, "total_results": 1, "has_next": false
            }
        """.trimIndent()

        val page = json.decodeFromString<ProtocolsIOPage<ProtocolsIOWorkspaceDto>>(body)

        assertEquals(1, page.items.size)
        assertEquals("My Lab", page.items[0].title)
        assertFalse(page.hasNext)
    }

    @Test
    fun decodesExportWithProtocolsIoPrefixedCompoundKeys() {
        val body = """
            {
                "id": 1, "protocol": 40, "session": null, "variation_hash": "",
                "exported_by": 7, "exported_by_username": "jdoe",
                "protocols_io_id": 555, "protocols_io_guid": "guid-555",
                "protocols_io_uri": "my-protocol", "protocols_io_url": "https://www.protocols.io/view/my-protocol",
                "step_ids": [1, 2, 3], "exported_at": "2026-10-25T00:00:00Z"
            }
        """.trimIndent()

        val dto = json.decodeFromString<ProtocolsIOExportDto>(body)

        assertEquals(40L, dto.protocol)
        assertEquals("guid-555", dto.protocolsIoGuid)
        assertEquals("https://www.protocols.io/view/my-protocol", dto.protocolsIoUrl)
        assertEquals("jdoe", dto.exportedByUsername)
        assertEquals(listOf(1, 2, 3), dto.stepIds)
    }

    @Test
    fun decodesSessionStatusEntryWithNestedRun() {
        val body = """
            {
                "protocol": 40, "protocol_title": "Sample Prep",
                "protocol_export": null, "varied_steps": 2,
                "run": {
                    "id": 3, "session": 9, "protocol": 40, "protocol_title": "Sample Prep",
                    "protocol_export": null, "exported_by": 7, "exported_by_username": "jdoe",
                    "record_id": 77, "record_guid": "run-guid", "record_url": "https://www.protocols.io/run/run-guid",
                    "item_id": 1, "title": "Run", "comment_count": 4,
                    "created_at": "2026-10-25T00:00:00Z", "exported_at": "2026-10-25T00:00:00Z"
                },
                "run_is_current": false
            }
        """.trimIndent()

        val dto = json.decodeFromString<ProtocolsIOSessionExportStatusEntryDto>(body)

        assertEquals(40L, dto.protocol)
        assertEquals(2, dto.variedSteps)
        assertFalse(dto.runIsCurrent)
        assertEquals("run-guid", dto.run?.recordGuid)
        assertEquals(4, dto.run?.commentCount)
    }

    @Test
    fun encodesExportProtocolRequestWithSnakeCaseKeys() {
        val request = ProtocolsIOExportProtocolRequest(target = "some-uri", scalingFactor = 2.0)

        val encoded = json.encodeToString(request)

        assertTrue("expected scaling_factor key, got: $encoded", encoded.contains("\"scaling_factor\":2.0"))
        assertTrue(encoded.contains("\"target\":\"some-uri\""))
    }

    @Test
    fun encodesImportFromAccountRequestWithProtocolKey() {
        val request = ImportProtocolFromAccountRequest(protocol = "my-protocol-uri")

        val encoded = json.encodeToString(request)

        assertEquals("""{"protocol":"my-protocol-uri"}""", encoded)
    }

    @Test
    fun decodesQueuedResponseTaskId() {
        val dto = json.decodeFromString<ProtocolsIOExportQueuedResponse>(
            """{"task_id": "abc-123", "message": "queued"}"""
        )

        assertEquals("abc-123", dto.taskId)
    }
}
