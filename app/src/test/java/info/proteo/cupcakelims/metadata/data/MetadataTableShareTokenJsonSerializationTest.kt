package info.proteo.cupcakelims.metadata.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MetadataTableShareTokenJsonSerializationTest {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        namingStrategy = JsonNamingStrategy.SnakeCase
    }

    @Test
    fun decodesShareTokenWhenTablePresentIsSharable() {
        val body = """
            {
                "id": 7, "name": "Sample Table", "sample_count": 3, "columns": [],
                "can_edit": true, "share_token": "11111111-1111-1111-1111-111111111111"
            }
        """.trimIndent()

        val dto = json.decodeFromString<MetadataTableDto>(body)

        assertEquals("11111111-1111-1111-1111-111111111111", dto.shareToken)
    }

    @Test
    fun shareTokenDefaultsToNullWhenAbsent() {
        val body = """{"id": 7, "name": "Sample Table", "sample_count": 3, "columns": [], "can_edit": true}"""

        val dto = json.decodeFromString<MetadataTableDto>(body)

        assertNull(dto.shareToken)
    }

    @Test
    fun decodesShareTokenResponse() {
        val dto = json.decodeFromString<ShareTokenResponse>(
            """{"share_token": "22222222-2222-2222-2222-222222222222"}"""
        )

        assertEquals("22222222-2222-2222-2222-222222222222", dto.shareToken)
    }
}
