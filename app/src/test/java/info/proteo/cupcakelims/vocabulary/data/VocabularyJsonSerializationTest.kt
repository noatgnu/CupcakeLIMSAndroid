package info.proteo.cupcakelims.vocabulary.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VocabularyJsonSerializationTest {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        namingStrategy = JsonNamingStrategy.SnakeCase
    }

    @Test
    fun decodesRealCapturedVocabularyShape() {
        val body = """
            {
                "id": 1, "key": "protocols_io_reagent", "label": "protocols.io Reagent", "kind": "reagent",
                "description": "", "provider": "addon", "storage": "terms", "status": "active",
                "approved": true, "lab_group": null, "lab_group_name": null, "owner": null, "owner_username": null,
                "plugin": null, "plugin_name": null, "sdrf_short_name": "", "live_search": true, "can_manage": false,
                "term_count": 12, "last_loaded_at": null, "last_error": null,
                "created_at": "2026-11-18T00:00:00Z", "updated_at": "2026-11-18T00:00:00Z"
            }
        """.trimIndent()

        val dto = json.decodeFromString<VocabularyDto>(body)

        assertEquals("protocols_io_reagent", dto.key)
        assertEquals("addon", dto.provider)
        assertEquals(12, dto.termCount)
        assertTrue(dto.liveSearch)
    }

    @Test
    fun decodesTermWithSynonymsAndCompoundKeys() {
        val body = """
            {
                "id": 5, "vocabulary": "mondo", "external_id": "MONDO:0005015", "name": "diabetes mellitus",
                "description": "A disease of abnormal carbohydrate metabolism", "synonyms": ["DM"],
                "obsolete": false, "fetched_at": "2026-11-18T00:00:00Z"
            }
        """.trimIndent()

        val dto = json.decodeFromString<VocabularyTermDto>(body)

        assertEquals("mondo", dto.vocabulary)
        assertEquals("MONDO:0005015", dto.externalId)
        assertEquals(listOf("DM"), dto.synonyms)
    }
}
