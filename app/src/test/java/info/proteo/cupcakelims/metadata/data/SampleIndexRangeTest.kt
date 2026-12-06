package info.proteo.cupcakelims.metadata.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SampleIndexRangeTest {

    @Test
    fun parsesCommaSeparatedSingleValues() {
        assertEquals(listOf(1, 3, 5), parseSampleIndices("1, 3, 5"))
    }

    @Test
    fun parsesRangeExpression() {
        assertEquals(listOf(1, 2, 3), parseSampleIndices("1-3"))
    }

    @Test
    fun parsesMixedRangesAndSingleValues() {
        assertEquals(listOf(1, 2, 3, 5, 7, 8, 9), parseSampleIndices("1-3, 5, 7-9"))
    }

    @Test
    fun dedupesAndSortsOutOfOrderInput() {
        assertEquals(listOf(1, 2, 3), parseSampleIndices("3, 1, 2, 1"))
    }

    @Test
    fun blankTextParsesToEmptyList() {
        assertEquals(emptyList<Int>(), parseSampleIndices(""))
        assertEquals(emptyList<Int>(), parseSampleIndices("   "))
    }

    @Test
    fun rejectsNonNumericToken() {
        assertNull(parseSampleIndices("1, abc, 3"))
    }

    @Test
    fun rejectsZeroOrNegativeIndices() {
        assertNull(parseSampleIndices("0"))
        assertNull(parseSampleIndices("-1"))
    }

    @Test
    fun rejectsInvertedRange() {
        assertNull(parseSampleIndices("5-3"))
    }

    @Test
    fun rejectsMalformedRangeWithTooManyParts() {
        assertNull(parseSampleIndices("1-2-3"))
    }

    @Test
    fun formatsConsecutiveRunsAsRanges() {
        assertEquals("1-3, 5, 7-9", formatSampleIndices(listOf(1, 2, 3, 5, 7, 8, 9)))
    }

    @Test
    fun formatsSingleValueWithoutRangeSyntax() {
        assertEquals("4", formatSampleIndices(listOf(4)))
    }

    @Test
    fun formatsEmptyListAsEmptyString() {
        assertEquals("", formatSampleIndices(emptyList()))
    }

    @Test
    fun formatDedupesAndSortsUnorderedInput() {
        assertEquals("1-3", formatSampleIndices(listOf(3, 1, 2, 1)))
    }

    @Test
    fun roundTripsThroughParseAndFormat() {
        val original = "1-3, 5, 7-9"
        val parsed = parseSampleIndices(original)
        assertEquals(original, formatSampleIndices(parsed!!))
    }
}
