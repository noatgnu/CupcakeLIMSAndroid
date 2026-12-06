package info.proteo.cupcakelims.metadata

import info.proteo.cupcakelims.metadata.data.ColumnTemplateChoice
import info.proteo.cupcakelims.metadata.data.GroupedColumnTemplateDto
import info.proteo.cupcakelims.metadata.data.MetadataColumnTemplateDto
import info.proteo.cupcakelims.metadata.data.groupSubtitle
import info.proteo.cupcakelims.metadata.data.resolveColumnTemplateChoice
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ColumnTemplateSelectionTest {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        namingStrategy = JsonNamingStrategy.SnakeCase
    }

    private fun template(id: Long = 1, columnName: String = "characteristics[organism]") =
        MetadataColumnTemplateDto(
            id = id,
            name = "organism",
            columnName = columnName,
            columnType = "characteristics"
        )

    private fun group(
        schemas: List<String>,
        sample: MetadataColumnTemplateDto? = null,
        columnName: String = "characteristics[organism]"
    ) = GroupedColumnTemplateDto(
        columnName = columnName,
        columnType = "characteristics",
        schemaCount = schemas.size,
        schemas = schemas,
        sampleTemplate = sample
    )

    @Test
    fun `decodes the real grouped payload`() {
        val payload = """
            {"column_name":"characteristics[organism]","column_type":"characteristics",
             "schema_count":17,"schemas":["ms-proteomics","human","plants"],
             "template_ids":[1,2,3],
             "sample_template":{"id":664,"name":"organism",
               "column_name":"characteristics[organism]","column_type":"characteristics",
               "source_schema":"human-gut"}}
        """.trimIndent()

        val decoded = json.decodeFromString<GroupedColumnTemplateDto>(payload)

        assertEquals("characteristics[organism]", decoded.columnName)
        assertEquals(17, decoded.schemaCount)
        assertEquals(3, decoded.schemas.size)
        assertEquals(664L, decoded.sampleTemplate!!.id)
    }

    @Test
    fun `a single schema group uses its sample template directly`() {
        val sample = template(id = 664)
        val choice = resolveColumnTemplateChoice(group(listOf("human-gut"), sample), defaultSchema = "")
        assertTrue(choice is ColumnTemplateChoice.UseTemplate)
        assertEquals(664L, (choice as ColumnTemplateChoice.UseTemplate).template.id)
    }

    @Test
    fun `a single schema group without a sample still resolves by schema`() {
        val choice = resolveColumnTemplateChoice(group(listOf("human-gut")), defaultSchema = "")
        assertTrue(choice is ColumnTemplateChoice.UseSchema)
        assertEquals("human-gut", (choice as ColumnTemplateChoice.UseSchema).schema)
    }

    @Test
    fun `the default schema resolves a multi schema group without prompting`() {
        val choice = resolveColumnTemplateChoice(
            group(listOf("ms-proteomics", "human", "plants"), template()),
            defaultSchema = "human"
        )
        assertTrue(choice is ColumnTemplateChoice.UseSchema)
        assertEquals("human", (choice as ColumnTemplateChoice.UseSchema).schema)
    }

    @Test
    fun `a default schema outside the group still prompts`() {
        val choice = resolveColumnTemplateChoice(
            group(listOf("ms-proteomics", "plants"), template()),
            defaultSchema = "human"
        )
        assertTrue(choice is ColumnTemplateChoice.AskForSchema)
    }

    @Test
    fun `no default schema prompts for a multi schema group`() {
        val choice = resolveColumnTemplateChoice(
            group(listOf("ms-proteomics", "plants"), template()),
            defaultSchema = ""
        )
        assertTrue(choice is ColumnTemplateChoice.AskForSchema)
    }

    @Test
    fun `a multi schema group is never silently resolved by its sample template`() {
        val choice = resolveColumnTemplateChoice(
            group(listOf("a", "b", "c"), template(id = 999)),
            defaultSchema = ""
        )
        assertTrue(choice !is ColumnTemplateChoice.UseTemplate)
    }

    @Test
    fun `the subtitle names the schema when there is one and counts when there are many`() {
        assertEquals("characteristics · human-gut", groupSubtitle(group(listOf("human-gut"))))
        assertEquals("characteristics · 3 schemas", groupSubtitle(group(listOf("a", "b", "c"))))
    }
}
