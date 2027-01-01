package info.proteo.cupcakelims.metadata

import info.proteo.cupcakelims.metadata.data.AddMetadataColumnRequest
import info.proteo.cupcakelims.metadata.data.ColumnTemplateChoice
import info.proteo.cupcakelims.metadata.data.ColumnTemplateLookup
import info.proteo.cupcakelims.metadata.data.CreateMetadataColumnRequest
import info.proteo.cupcakelims.metadata.data.GroupedColumnTemplateDto
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import info.proteo.cupcakelims.metadata.data.MetadataColumnTemplateDto
import info.proteo.cupcakelims.metadata.data.QueuedAddMetadataColumnPayload
import info.proteo.cupcakelims.metadata.data.resolveColumnTemplateChoice
import info.proteo.cupcakelims.metadata.data.templateIdToSend
import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ColumnTemplateLookupTest {

    private fun template(id: Long, schemaId: Long?, schema: String?, columnName: String = "characteristics[organism]", type: String = "characteristics") =
        MetadataColumnTemplateDto(
            id = id,
            name = "t$id",
            columnName = columnName,
            columnType = type,
            schema = schemaId,
            sourceSchema = schema
        )

    private val templates = listOf(
        template(11, 1, "human"),
        template(12, 1, "human", columnName = "characteristics[disease]"),
        template(20, 2, "cell-lines", columnName = "characteristics[cell line]"),
        template(30, 3, "plants"),
        template(31, 1, "human", columnName = "characteristics[organism part]"),
        template(50, null, null, columnName = "comment[instrument]", type = "comment")
    )

    private val fetched = mutableListOf<Long>()

    private val lookup = ColumnTemplateLookup(
        getTemplate = { id -> fetched += id; templates.first { it.id == id } },
        listInSchema = { schemaId, _, _ ->
            val found = templates.filter { it.schema == schemaId }
            PaginatedResponse(found.size, null, null, found)
        },
        search = { query, _, _ ->
            val found = templates.filter { it.columnName.contains(query, ignoreCase = true) }
            PaginatedResponse(found.size, null, null, found)
        }
    )

    private fun column(id: Long, template: Long?) = MetadataColumnDto(id = id, name = "c$id", type = "characteristics", template = template)

    @Test
    fun `table schemas come from the templates of its linked columns`() = runTest {
        val schemas = lookup.tableSchemas(listOf(column(1, 11), column(2, 12), column(3, null), column(4, 20)))

        assertEquals(setOf("human", "cell-lines"), schemas)
        assertEquals(2, fetched.size)
    }

    @Test
    fun `a table with no linked columns has no schemas`() = runTest {
        assertTrue(lookup.tableSchemas(listOf(column(1, null))).isEmpty())
    }

    @Test
    fun `the template in a schema must match the column exactly`() = runTest {
        assertEquals(30L, lookup.templateInSchema("characteristics[organism]", "characteristics", "plants")?.id)
        assertEquals(11L, lookup.templateInSchema("characteristics[organism]", "characteristics", "human")?.id)
        assertNull(lookup.templateInSchema("characteristics[organism]", "comment", "human"))
    }

    @Test
    fun `a queued column links only when one version fits`() = runTest {
        val humanTable = listOf(column(1, 11))
        assertEquals(50L, lookup.queuedTemplateId("comment[instrument]", "comment", humanTable))
        assertEquals(11L, lookup.queuedTemplateId("characteristics[organism]", "characteristics", humanTable))
        assertNull(lookup.queuedTemplateId("characteristics[organism]", "characteristics", emptyList()))
    }

    private fun payload(templateId: Long? = null, linkTemplate: Boolean = false) = QueuedAddMetadataColumnPayload(
        scope = "table",
        ownerServerId = 5,
        tableId = 5,
        name = "characteristics[organism]",
        type = "characteristics",
        localColumnId = -1,
        templateId = templateId,
        linkTemplate = linkTemplate
    )

    @Test
    fun `a queued column keeps its template, looks one up only when asked, and custom columns stay unlinked`() = runTest {
        val humanTable = listOf(column(1, 11))
        assertEquals(30L, payload(templateId = 30).templateIdToSend(lookup, humanTable))
        assertEquals(11L, payload(linkTemplate = true).templateIdToSend(lookup, humanTable))
        assertNull(payload().templateIdToSend(lookup, humanTable))
    }

    private fun group(schemas: List<String>) = GroupedColumnTemplateDto(
        columnName = "characteristics[organism]",
        columnType = "characteristics",
        schemaCount = schemas.size,
        schemas = schemas,
        sampleTemplate = null
    )

    @Test
    fun `the table's schemas decide the version before the default schema`() {
        val one = resolveColumnTemplateChoice(group(listOf("human", "plants")), defaultSchema = "plants", tableSchemas = setOf("human"))
        assertEquals("human", (one as ColumnTemplateChoice.UseSchema).schema)

        val several = resolveColumnTemplateChoice(group(listOf("human", "plants", "cell-lines")), defaultSchema = "", tableSchemas = setOf("human", "cell-lines"))
        assertEquals(listOf("human", "cell-lines"), (several as ColumnTemplateChoice.AskForSchema).schemas)

        val none = resolveColumnTemplateChoice(group(listOf("plants", "vertebrates")), defaultSchema = "plants", tableSchemas = setOf("human"))
        assertEquals(listOf("plants", "vertebrates"), (none as ColumnTemplateChoice.AskForSchema).schemas)

        val noTableSchemas = resolveColumnTemplateChoice(group(listOf("plants", "vertebrates")), defaultSchema = "plants", tableSchemas = emptySet())
        assertEquals("plants", (noTableSchemas as ColumnTemplateChoice.UseSchema).schema)
    }

    @Test
    fun `new column requests carry the template link`() {
        val json = Json {
            explicitNulls = false
            namingStrategy = JsonNamingStrategy.SnakeCase
        }
        val create = json.encodeToString(
            CreateMetadataColumnRequest.serializer(),
            CreateMetadataColumnRequest(5, "characteristics[organism]", "characteristics", null, template = 11)
        )
        assertTrue(create, create.contains("\"template\":11"))
        val add = json.encodeToString(
            AddMetadataColumnRequest.serializer(),
            AddMetadataColumnRequest("comment[instrument]", "comment", null, templateId = 50)
        )
        assertTrue(add, add.contains("\"template_id\":50"))
        val unlinked = json.encodeToString(
            AddMetadataColumnRequest.serializer(),
            AddMetadataColumnRequest("comment[x]", "comment", null)
        )
        assertTrue(unlinked, !unlinked.contains("template"))
    }
}
