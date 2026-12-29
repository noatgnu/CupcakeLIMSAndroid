package info.proteo.cupcakelims.metadata.data

import info.proteo.cupcakelims.ontology.data.SdrfSchema
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TemplateDraftsTest {

    private fun columnTemplate(id: Long, name: String, columnName: String, type: String, visibility: String, labGroup: Long? = null) =
        MetadataColumnTemplateDto(id = id, name = name, columnName = columnName, columnType = type, visibility = visibility, labGroup = labGroup)

    @Test
    fun `new table template needs a name and, from schemas, at least one schema`() {
        assertFalse(NewTableTemplateDraft().canCreate)
        assertTrue(NewTableTemplateDraft(name = "Plate").canCreate)
        assertFalse(NewTableTemplateDraft(name = "Plate", fromSchemas = true).canCreate)
        assertTrue(NewTableTemplateDraft(name = "Plate", fromSchemas = true, selectedSchemas = setOf("minimum")).canCreate)

        val schemas = listOf(SdrfSchema("ms-proteomics", "MS Proteomics"), SdrfSchema("cell-lines", null))
        assertEquals(listOf("ms-proteomics"), NewTableTemplateDraft(schemaSearch = "proteo").visibleSchemas(schemas).map { it.name })
        assertEquals(2, NewTableTemplateDraft().visibleSchemas(schemas).size)
    }

    @Test
    fun `table template details drop the lab group unless the visibility is lab group`() {
        val template = MetadataTableTemplateDto(id = 4, name = "Plate", description = "Old", labGroup = 9, visibility = "group")
        val draft = TableTemplateDetailsDraft.from(template)
        assertEquals(TemplateVisibility.Group, draft.visibility)
        assertEquals(SaveMetadataTableTemplateRequest("Plate", "Old", 9, "group"), draft.toRequest())

        val madePrivate = draft.copy(visibility = TemplateVisibility.Private, description = "  ")
        assertEquals(SaveMetadataTableTemplateRequest("Plate", null, null, "private"), madePrivate.toRequest())
        assertFalse(draft.copy(labGroupId = null).canSave)
        assertTrue(madePrivate.copy(labGroupId = null).canSave)
    }

    @Test
    fun `new template column trims and leaves blank optional fields out`() {
        val draft = NewTemplateColumnDraft(name = " comment[label] ", type = "comment", ontologyType = " ", defaultValue = "TMT126")
        assertEquals(TemplateColumnDataRequest("comment[label]", "comment", null, "TMT126"), draft.toRequest())
        assertFalse(NewTemplateColumnDraft().canAdd)
    }

    @Test
    fun `column template draft round-trips and builds tags and position`() {
        val template = MetadataColumnTemplateDto(
            id = 3, name = "Organism", columnName = "characteristics[organism]", columnType = "characteristics",
            defaultPosition = 2, ontologyType = "species", tags = listOf("core", "human"), category = "Sample",
            visibility = "group", labGroup = 5, enableTypeahead = false, notAvailable = true, excelValidation = false
        )
        val draft = ColumnTemplateDraft.from(template)
        assertEquals("core, human", draft.tags)
        val request = draft.copy(tags = "core, , human ,mouse", defaultPosition = "x").toRequest()
        assertEquals(listOf("core", "human", "mouse"), request.tags)
        assertNull(request.defaultPosition)
        assertEquals(5L, request.labGroup)
        assertEquals(Triple(false, true, false), Triple(request.enableTypeahead, request.notAvailable, request.excelValidation))
        assertEquals(2, draft.toRequest().defaultPosition)
        assertFalse(draft.copy(columnName = "").canSave)
        assertFalse(draft.copy(labGroupId = null).canSave)
    }

    @Test
    fun `duplicating a column template makes a private copy that keeps the lab group`() {
        val request = ColumnTemplateDraft.duplicateRequest(columnTemplate(3, "Organism", "characteristics[organism]", "characteristics", "public", labGroup = 5))
        assertEquals("Organism (Copy)", request.name)
        assertEquals("characteristics[organism]_copy", request.columnName)
        assertEquals("private", request.visibility)
        assertEquals(5L, request.labGroup)
    }

    @Test
    fun `column template filters search, narrow and sort both ways`() {
        val templates = listOf(
            columnTemplate(1, "beta", "comment[label]", "comment", "public"),
            columnTemplate(2, "Alpha", "characteristics[organism]", "characteristics", "private", labGroup = 7),
            columnTemplate(3, "gamma", "characteristics[organism part]", "characteristics", "group", labGroup = 7)
        )
        assertEquals(listOf(2L, 1L, 3L), ColumnTemplateFilters().apply(templates).map { it.id })
        assertEquals(listOf(3L, 1L, 2L), ColumnTemplateFilters(ascending = false).apply(templates).map { it.id })
        assertEquals(listOf(2L, 3L), ColumnTemplateFilters(search = "ORGANISM").apply(templates).map { it.id })
        assertEquals(listOf(2L, 3L), ColumnTemplateFilters(labGroupId = 7).apply(templates).map { it.id })
        assertEquals(listOf(3L), ColumnTemplateFilters(visibility = TemplateVisibility.Group).apply(templates).map { it.id })
        assertEquals(listOf(2L, 3L, 1L), ColumnTemplateFilters(sort = ColumnTemplateSort.Type).apply(templates).map { it.id })
    }
}
