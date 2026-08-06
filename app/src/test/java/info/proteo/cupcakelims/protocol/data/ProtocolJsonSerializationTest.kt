package info.proteo.cupcakelims.protocol.data

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolJsonSerializationTest {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        namingStrategy = JsonNamingStrategy.SnakeCase
    }

    @Test
    fun decodesRealCapturedProtocolShape() {
        val body = """
            {
                "id": 42,
                "protocol_title": "Cell Lysis",
                "protocol_description": "Standard lysis buffer prep",
                "enabled": true,
                "created_at": "2026-08-05T12:00:00Z",
                "updated_at": "2026-08-05T12:00:00Z",
                "sections": []
            }
        """.trimIndent()

        val dto = json.decodeFromString<ProtocolDto>(body)

        assertEquals(42L, dto.id)
        assertEquals("Cell Lysis", dto.protocolTitle)
        assertEquals("Standard lysis buffer prep", dto.protocolDescription)
        assertTrue(dto.enabled)
        assertEquals("2026-08-05T12:00:00Z", dto.createdAt)
    }

    @Test
    fun decodesNestedSectionsAndSteps() {
        val body = """
            {
                "id": 1,
                "protocol_title": "Untitled",
                "sections": [
                    {
                        "id": 5,
                        "protocol": 1,
                        "section_description": "Prep",
                        "order": 0,
                        "steps": [
                            {"id": 9, "protocol": 1, "step_section": 5, "step_description": "Mix", "step_duration": 120, "order": 0}
                        ]
                    }
                ]
            }
        """.trimIndent()

        val dto = json.decodeFromString<ProtocolDto>(body)

        assertEquals(1, dto.sections.size)
        assertEquals("Prep", dto.sections[0].sectionDescription)
        assertEquals(1, dto.sections[0].steps.size)
        assertEquals("Mix", dto.sections[0].steps[0].stepDescription)
        assertEquals(120, dto.sections[0].steps[0].stepDuration)
    }

    @Test
    fun ignoresUnknownServerFields() {
        val body = """
            {
                "id": 1,
                "protocol_title": "Untitled",
                "a_field_this_client_does_not_know_about": "should not break decoding"
            }
        """.trimIndent()

        val dto = json.decodeFromString<ProtocolDto>(body)

        assertEquals("Untitled", dto.protocolTitle)
    }

    @Test
    fun encodesCreateRequestWithSnakeCaseKeysAndOmitsNulls() {
        val request = CreateProtocolRequest(protocolTitle = "New Protocol", protocolDescription = null, enabled = false)

        val encoded = json.encodeToString(request)

        assertTrue("expected protocol_title key, got: $encoded", encoded.contains("\"protocol_title\":\"New Protocol\""))
        assertFalse("explicitNulls=false should omit null fields, got: $encoded", encoded.contains("protocol_description"))
    }

    @Test
    fun missingOptionalFieldsFallBackToDeclaredDefaults() {
        val body = """{"id": 7, "protocol_title": "Bare Minimum"}"""

        val dto = json.decodeFromString<ProtocolDto>(body)

        assertNull(dto.protocolDescription)
        assertFalse(dto.enabled)
        assertTrue(dto.sections.isEmpty())
    }
}
