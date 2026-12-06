package info.proteo.cupcakelims.session.data

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculatorHistoryEntryTest {

    @Test
    fun encodesWithCamelCaseKeysNotSnakeCase() {
        val entry = CalculatorHistoryEntry(
            id = "abc-123",
            inputPromptFirstValue = 2.0,
            inputPromptSecondValue = 3.0,
            operation = "+",
            result = 5.0,
            timestamp = "2026-08-08T14:23:01.123Z"
        )

        val json = encodeCalculatorHistory(listOf(entry))

        assertTrue(json.contains("\"inputPromptFirstValue\":2.0"))
        assertTrue(json.contains("\"inputPromptSecondValue\":3.0"))
        assertTrue(json.contains("\"operation\":\"+\""))
        assertTrue(json.contains("\"result\":5.0"))
        assertTrue(json.contains("\"timestamp\":\"2026-08-08T14:23:01.123Z\""))
        assertFalse(json.contains("input_prompt"))
    }

    @Test
    fun omitsNullScratchedField() {
        val entry = CalculatorHistoryEntry(
            id = "abc-123",
            inputPromptFirstValue = 1.0,
            operation = "sqrt",
            result = 1.0,
            timestamp = "2026-08-08T14:23:01.123Z",
            scratched = null
        )

        val json = encodeCalculatorHistory(listOf(entry))

        assertFalse(json.contains("scratched"))
    }

    @Test
    fun alwaysIncludesInputPromptSecondValueEvenWhenItEqualsTheDefaultZero() {
        val unaryEntry = CalculatorHistoryEntry(
            id = "abc-123",
            inputPromptFirstValue = 10.0,
            operation = "sqrt",
            result = 3.1622776601683795,
            timestamp = "2026-08-08T14:23:01.123Z"
        )

        val json = encodeCalculatorHistory(listOf(unaryEntry))

        assertTrue(
            "expected inputPromptSecondValue to always be present, matching iOS's plain JSONEncoder, got: $json",
            json.contains("\"inputPromptSecondValue\":0.0")
        )
    }

    @Test
    fun includesScratchedWhenSet() {
        val entry = CalculatorHistoryEntry(
            id = "abc-123",
            inputPromptFirstValue = 1.0,
            operation = "sqrt",
            result = 1.0,
            timestamp = "2026-08-08T14:23:01.123Z",
            scratched = true
        )

        val json = encodeCalculatorHistory(listOf(entry))

        assertTrue(json.contains("\"scratched\":true"))
    }

    @Test
    fun unaryOperationDefaultsSecondValueToZero() {
        val entry = CalculatorHistoryEntry(inputPromptFirstValue = 9.0, operation = "sqrt", result = 3.0)

        assertEquals(0.0, entry.inputPromptSecondValue, 0.0)
    }

    @Test
    fun roundTripsThroughDecoding() {
        val original = CalculatorHistoryEntry(
            id = "xyz",
            inputPromptFirstValue = 4.0,
            inputPromptSecondValue = 2.0,
            operation = "/",
            result = 2.0,
            timestamp = "2026-08-08T14:23:01.123Z"
        )
        val json = encodeCalculatorHistory(listOf(original))

        val decoded = Json { ignoreUnknownKeys = true }.decodeFromString<List<CalculatorHistoryEntry>>(json)

        assertEquals(listOf(original), decoded)
    }

    @Test
    fun timestampHasExactlyThreeFractionalDigitsAndUtcSuffix() {
        val entry = CalculatorHistoryEntry(inputPromptFirstValue = 1.0, operation = "square", result = 1.0)

        assertTrue(entry.timestamp.matches(Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z""")))
    }
}
