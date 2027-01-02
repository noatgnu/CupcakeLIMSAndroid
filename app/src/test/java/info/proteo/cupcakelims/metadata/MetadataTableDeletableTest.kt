package info.proteo.cupcakelims.metadata

import info.proteo.cupcakelims.metadata.data.MetadataTableListItemDto
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MetadataTableDeletableTest {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        namingStrategy = JsonNamingStrategy.SnakeCase
    }

    private fun decode(extra: String) =
        json.decodeFromString<MetadataTableListItemDto>("""{"id": 1, "name": "Table", "can_edit": true$extra}""")

    @Test
    fun `an editor share can edit but not delete`() {
        val table = decode(""", "can_delete": false""")
        assertTrue(table.canEdit)
        assertFalse(table.isDeletable)
    }

    @Test
    fun `servers without can_delete fall back to can_edit`() {
        assertTrue(decode("").isDeletable)
    }
}
