package info.proteo.cupcakelims.ui

import info.proteo.cupcakelims.ui.search.filterBySearch
import info.proteo.cupcakelims.ui.search.matchesSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListSearchTest {

    private data class Row(val title: String, val description: String?)

    private val rows = listOf(
        Row("Bacterial Transformation", "Heat shock protocol"),
        Row("Western Blot", null),
        Row("western blot v2", "Repeat of the above"),
        Row("Plasmid Prep", "Miniprep")
    )

    @Test
    fun `an empty query keeps every row`() {
        assertEquals(rows, filterBySearch(rows, "") { listOf(it.title, it.description) })
        assertEquals(rows, filterBySearch(rows, "   ") { listOf(it.title, it.description) })
    }

    @Test
    fun `matching is case insensitive`() {
        val result = filterBySearch(rows, "WESTERN") { listOf(it.title, it.description) }
        assertEquals(listOf("Western Blot", "western blot v2"), result.map { it.title })
    }

    @Test
    fun `a query matches any of the supplied fields`() {
        val result = filterBySearch(rows, "miniprep") { listOf(it.title, it.description) }
        assertEquals(listOf("Plasmid Prep"), result.map { it.title })
    }

    @Test
    fun `null fields are skipped rather than throwing`() {
        val result = filterBySearch(rows, "blot") { listOf(it.title, it.description) }
        assertEquals(2, result.size)
    }

    @Test
    fun `surrounding whitespace in the query is ignored`() {
        val result = filterBySearch(rows, "  plasmid  ") { listOf(it.title, it.description) }
        assertEquals(listOf("Plasmid Prep"), result.map { it.title })
    }

    @Test
    fun `a query with no matches yields an empty list`() {
        assertTrue(filterBySearch(rows, "chromatography") { listOf(it.title) }.isEmpty())
    }

    @Test
    fun `matchesSearch reports per row across fields`() {
        assertTrue(matchesSearch("heat", "Bacterial Transformation", "Heat shock protocol"))
        assertFalse(matchesSearch("heat", "Western Blot", null))
        assertTrue(matchesSearch("", "anything"))
    }
}
