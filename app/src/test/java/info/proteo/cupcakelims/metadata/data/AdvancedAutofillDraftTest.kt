package info.proteo.cupcakelims.metadata.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AdvancedAutofillDraftTest {

    private val complete = AdvancedAutofillDraft(
        templateSamples = "1-2",
        targetSampleCount = "12",
        fillStrategy = AutofillFillStrategy.Interleaved,
        variations = listOf(
            AutofillVariationDraft(columnId = 7, type = AutofillVariationType.Range, start = "1", end = "4", step = "1"),
            AutofillVariationDraft(columnId = 8, type = AutofillVariationType.List, values = "TMT126, TMT127N, ,TMT127C"),
            AutofillVariationDraft(columnId = 9, type = AutofillVariationType.Pattern, pattern = "F{i}", count = "3")
        )
    )

    @Test
    fun `a complete draft becomes the server request`() {
        assertNull(complete.problem(12))
        assertEquals(
            AdvancedAutofillRequestDto(
                templateSamples = listOf(1, 2),
                targetSampleCount = 12,
                variations = listOf(
                    AutofillVariationDto(columnId = 7, type = "range", start = 1, end = 4, step = 1),
                    AutofillVariationDto(columnId = 8, type = "list", values = listOf("TMT126", "TMT127N", "TMT127C")),
                    AutofillVariationDto(columnId = 9, type = "pattern", pattern = "F{i}", count = 3)
                ),
                fillStrategy = "interleaved"
            ),
            complete.toRequest(12)
        )
    }

    @Test
    fun `problems are explained before anything is sent`() {
        assertEquals("Enter template samples, such as 1 or 1-2.", complete.copy(templateSamples = "").problem(12))
        assertEquals("Template samples must be within the table's 12 samples.", complete.copy(templateSamples = "13").problem(12))
        assertEquals("Samples to fill can be at most 10, this table's sample count.", complete.problem(10))
        assertEquals("Choose a column for each variation.", complete.copy(variations = listOf(AutofillVariationDraft())).problem(12))
        assertEquals("Add at least one variation.", complete.copy(variations = emptyList()).problem(12))
        assertNull(complete.copy(templateSamples = "13").toRequest(12))
    }

    @Test
    fun `variations that would give the server no values are incomplete`() {
        val broken = listOf(
            AutofillVariationDraft(columnId = 7, start = "5", end = "1"),
            AutofillVariationDraft(columnId = 7, step = "0"),
            AutofillVariationDraft(columnId = 7, type = AutofillVariationType.List, values = " , "),
            AutofillVariationDraft(columnId = 7, type = AutofillVariationType.Pattern, count = "0")
        )
        broken.forEach { variation ->
            assertEquals(
                variation.toString(),
                "Complete each variation's values.",
                complete.copy(variations = listOf(variation)).problem(12)
            )
        }
    }
}
