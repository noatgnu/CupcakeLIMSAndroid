package info.proteo.cupcakelims.metadata.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FillSeriesSampleIndexTest {

    private val column = MetadataEditableColumn(id = "col-run", name = "comment[data file]", value = "", canEdit = true)

    @Test
    fun `sample index uses each row's own sample number`() {
        val patches = MetadataSpreadsheetEngine.computeFillSeries(
            columns = listOf(column),
            sampleCount = 6,
            range = MetadataCellRange(MetadataCellCoord(0, 3), MetadataCellCoord(0, 5)),
            config = MetadataFillSeriesConfig(template = "run {sample_index}.raw")
        )

        assertEquals(
            listOf(
                MetadataSampleCellChange(3, "run 3.raw"),
                MetadataSampleCellChange(4, "run 4.raw"),
                MetadataSampleCellChange(5, "run 5.raw")
            ),
            patches.single().after
        )
    }

    @Test
    fun `index is an alias and n still counts from start alongside it`() {
        val config = MetadataFillSeriesConfig(template = "S{index}_F{n}", startNumber = 10, step = 5, zeroPadWidth = 2)
        assertTrue(config.usesSampleIndex)
        assertEquals("S03_F10", config.valueAtOffset(0, 3))
        assertEquals("S04_F15", config.valueAtOffset(1, 4))
    }

    @Test
    fun `templates without sample index keep the old counting behaviour`() {
        val config = MetadataFillSeriesConfig(template = "sample ", startNumber = 1)
        assertFalse(config.usesSampleIndex)
        assertEquals("sample 1", config.valueAtOffset(0, 7))
        assertEquals("fraction 2", MetadataFillSeriesConfig(template = "fraction {n}").valueAtOffset(1, 9))
    }
}
