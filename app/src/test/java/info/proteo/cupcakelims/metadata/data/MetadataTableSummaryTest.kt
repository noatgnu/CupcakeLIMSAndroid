package info.proteo.cupcakelims.metadata.data

import org.junit.Assert.assertEquals
import org.junit.Test

class MetadataTableSummaryTest {
    @Test
    fun computesCountsAndRequiredEmptyCellsAcrossDefaultAndModifiers() {
        val columns = listOf(
            MetadataColumnDto(
                id = 1L,
                name = "characteristics[organism]",
                type = "characteristics",
                columnPosition = 0,
                value = null,
                mandatory = true
            ),
            MetadataColumnDto(
                id = 2L,
                name = "characteristics[tissue]",
                type = "characteristics",
                columnPosition = 1,
                value = null,
                mandatory = true,
                modifiers = listOf(MetadataColumnModifierDto(samples = "1-2", value = "liver"))
            ),
            MetadataColumnDto(
                id = 3L,
                name = "characteristics[disease]",
                type = "characteristics",
                columnPosition = 2,
                value = "normal",
                mandatory = true,
                modifiers = listOf(MetadataColumnModifierDto(samples = "3", value = "   "))
            ),
            MetadataColumnDto(
                id = 4L,
                name = "characteristics[age]",
                type = "characteristics",
                columnPosition = 3,
                value = null,
                notApplicable = true,
                mandatory = true
            ),
            MetadataColumnDto(
                id = 5L,
                name = "comment[internal]",
                type = "comment",
                columnPosition = 4,
                value = null,
                mandatory = true,
                hidden = true,
                staffOnly = true
            ),
            MetadataColumnDto(
                id = 6L,
                name = "comment[instrument]",
                type = "comment",
                columnPosition = 5,
                value = null,
                mandatory = false,
                staffOnly = true
            )
        )

        val summary = computeMetadataTableSummary(
            tableName = "HEp-3 Samples",
            sampleCount = 4,
            columns = columns
        )

        assertEquals("HEp-3 Samples", summary.tableName)
        assertEquals(4, summary.sampleCount)
        assertEquals(6, summary.columnCount)
        assertEquals(4 + 2 + 1, summary.emptyRequiredCells)
        assertEquals(2, summary.staffOnlyCount)
    }

    @Test
    fun handlesZeroSamplesAndNotAvailableRequiredColumn() {
        val columns = listOf(
            MetadataColumnDto(
                id = 10L,
                name = "characteristics[organism]",
                type = "characteristics",
                columnPosition = 0,
                value = "",
                mandatory = true
            ),
            MetadataColumnDto(
                id = 11L,
                name = "characteristics[sex]",
                type = "characteristics",
                columnPosition = 1,
                value = null,
                notAvailable = true,
                mandatory = true
            )
        )

        val summary = computeMetadataTableSummary(
            tableName = "Empty Table",
            sampleCount = 0,
            columns = columns
        )

        assertEquals(2, summary.columnCount)
        assertEquals(1, summary.emptyRequiredCells)
        assertEquals(0, summary.staffOnlyCount)
    }
}
