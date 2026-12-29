package info.proteo.cupcakelims.metadata.data

import info.proteo.cupcakelims.metadata.ui.MetadataTableEditorViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MetadataTableSearchFiltersTest {

    @Test
    fun `default filters send only paging`() {
        assertEquals(mapOf("limit" to "25", "offset" to "0"), MetadataTableSearchFilters().query(25, 0))
    }

    @Test
    fun `every filter maps to the server's query names`() {
        val query = MetadataTableSearchFilters(
            search = " HEp-3 ",
            labGroupId = 7,
            showShared = true,
            adminView = true,
            columnName = "organism",
            columnValue = "Homo sapiens",
            exactColumnMatch = true
        ).query(25, 50)

        assertEquals(
            mapOf(
                "limit" to "25",
                "offset" to "50",
                "search" to "HEp-3",
                "lab_group_id" to "7",
                "show_shared" to "true",
                "admin_view" to "true",
                "column_name" to "organism",
                "column_value" to "Homo sapiens",
                "column_match" to "exact"
            ),
            query
        )
    }

    @Test
    fun `column search defaults to contains and blank column fields are left out`() {
        val query = MetadataTableSearchFilters(columnType = "characteristics", columnName = "  ").query(10, 0)
        assertEquals("contains", query["column_match"])
        assertEquals("characteristics", query["column_type"])
        assertNull(query["column_name"])
    }

    @Test
    fun `the editor key round-trips a table id and ignores job keys`() {
        assertEquals(42L, MetadataTableEditorViewModel.standaloneTableId(MetadataTableEditorViewModel.standaloneKey(42)))
        assertNull(MetadataTableEditorViewModel.standaloneTableId("8a1f8c2e-6a1b-4c39-9a0e-0f7c1e2d3b4a"))
    }
}
