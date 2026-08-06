package info.proteo.cupcakelims.metadata.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MetadataTemplateJsonSerializationTest {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        namingStrategy = JsonNamingStrategy.SnakeCase
    }

    @Test
    fun decodesRealCapturedTableTemplateShape() {
        val body = """
            {
                "id": 42,
                "name": "SDRF Human Template",
                "description": "Loaded from schema",
                "owner_username": "testuser",
                "lab_group": 3,
                "visibility": "group",
                "is_default": false,
                "column_count": 66,
                "schema_names": ["human", "ms-proteomics"],
                "can_edit": true,
                "can_delete": false
            }
        """.trimIndent()

        val dto = json.decodeFromString<MetadataTableTemplateDto>(body)

        assertEquals(42L, dto.id)
        assertEquals("SDRF Human Template", dto.name)
        assertEquals("testuser", dto.ownerUsername)
        assertEquals(3L, dto.labGroup)
        assertEquals("group", dto.visibility)
        assertEquals(66, dto.columnCount)
        assertEquals(listOf("human", "ms-proteomics"), dto.schemaNames)
        assertTrue(dto.canEdit)
        assertFalse(dto.canDelete)
    }

    @Test
    fun tableTemplateFallsBackToDeclaredDefaultsForOptionalFields() {
        val body = """{"id": 1, "name": "Blank Template"}"""

        val dto = json.decodeFromString<MetadataTableTemplateDto>(body)

        assertNull(dto.description)
        assertNull(dto.labGroup)
        assertEquals("private", dto.visibility)
        assertEquals(0, dto.columnCount)
        assertTrue(dto.schemaNames.isEmpty())
    }

    @Test
    fun decodesRealCapturedColumnTemplateShape() {
        val body = """
            {
                "id": 1001,
                "name": "assay name",
                "column_name": "assay name",
                "column_type": "special",
                "default_value": null,
                "ontology_type": null,
                "visibility": "global",
                "owner_username": null,
                "lab_group_name": null,
                "schema_name": "base",
                "source_schema": "base",
                "is_active": true,
                "usage_count": 12,
                "tags": ["identity"],
                "category": "core"
            }
        """.trimIndent()

        val dto = json.decodeFromString<MetadataColumnTemplateDto>(body)

        assertEquals(1001L, dto.id)
        assertEquals("assay name", dto.columnName)
        assertEquals("special", dto.columnType)
        assertEquals("base", dto.schemaName)
        assertEquals(12, dto.usageCount)
        assertEquals(listOf("identity"), dto.tags)
    }

    @Test
    fun ignoresUnknownServerFieldsOnColumnTemplate() {
        val body = """
            {
                "id": 2,
                "name": "custom",
                "column_name": "custom",
                "column_type": "characteristics",
                "excel_validation": true,
                "custom_validation_rules": {},
                "api_enhancements": {}
            }
        """.trimIndent()

        val dto = json.decodeFromString<MetadataColumnTemplateDto>(body)

        assertEquals("custom", dto.columnName)
    }
}
