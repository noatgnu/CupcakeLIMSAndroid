package info.proteo.cupcakelims.session.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MolarityHistoryEntryTest {

    @Test
    fun encodesDilutionEntryWithExactIosFieldNamesAndTypes() {
        val entry = MolarityHistoryEntry(
            id = "abc-123",
            data = mapOf(
                "stockConcentration" to MolarityDataValue.NumberValue(5.0),
                "stockConcentrationUnit" to MolarityDataValue.StringValue("M"),
                "targetConcentration" to MolarityDataValue.NumberValue(1.0),
                "targetConcentrationUnit" to MolarityDataValue.StringValue("mM"),
                "stockVolume" to MolarityDataValue.NumberValue(10.0),
                "stockVolumeUnit" to MolarityDataValue.StringValue("mL"),
                "volumeUnit" to MolarityDataValue.StringValue("mL")
            ),
            operationType = "volumeFromStockVolumeAndConcentration",
            result = 50000.0,
            timestamp = "2026-08-08T14:23:01.123Z"
        )

        val json = encodeMolarityHistory(listOf(entry))

        assertTrue(json.contains("\"operationType\":\"volumeFromStockVolumeAndConcentration\""))
        assertTrue(json.contains("\"stockConcentration\":5.0"))
        assertTrue(json.contains("\"stockConcentrationUnit\":\"M\""))
        assertTrue(json.contains("\"result\":50000.0"))
        assertFalse("calculatedField should be omitted when null, matching iOS's optional-nil-omission", json.contains("calculatedField"))
        assertFalse("scratched should be omitted when null", json.contains("scratched"))
    }

    @Test
    fun numberValuesAreEncodedUnquotedAndStringValuesQuoted() {
        val entry = MolarityHistoryEntry(
            data = mapOf("x" to MolarityDataValue.NumberValue(2.5), "y" to MolarityDataValue.StringValue("mL")),
            operationType = "test",
            result = 1.0
        )

        val json = encodeMolarityHistory(listOf(entry))

        assertTrue(json.contains("\"x\":2.5"))
        assertTrue(json.contains("\"y\":\"mL\""))
    }
}
