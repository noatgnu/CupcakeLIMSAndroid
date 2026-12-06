package info.proteo.cupcakelims.session.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MolarityCalculatorTest {

    private fun success(outcome: MolarityCalcOutcome): MolarityHistoryEntry {
        assertTrue("expected success but was $outcome", outcome is MolarityCalcOutcome.Success)
        return (outcome as MolarityCalcOutcome.Success).entry
    }

    private fun failure(outcome: MolarityCalcOutcome): String {
        assertTrue("expected failure but was $outcome", outcome is MolarityCalcOutcome.Failure)
        return (outcome as MolarityCalcOutcome.Failure).message
    }

    @Test
    fun `unit conversion matches the iOS base-factor table`() {
        assertEquals(1000.0, MolarityUnits.convert(1.0, "μg", "ng", MolarityUnits.mass), 1e-9)
        assertEquals(0.001, MolarityUnits.convert(1.0, "mg", "g", MolarityUnits.mass), 1e-12)
        assertEquals(1.0, MolarityUnits.convert(1000.0, "mL", "L", MolarityUnits.volume), 1e-12)
        assertEquals(1e-3, MolarityUnits.convert(1.0, "mM", "M", MolarityUnits.molarity), 1e-15)
    }

    @Test
    fun `unknown unit leaves the value untouched`() {
        assertEquals(5.0, MolarityUnits.convert(5.0, "furlong", "g", MolarityUnits.mass), 1e-12)
        assertEquals(5.0, MolarityUnits.convert(5.0, "g", "furlong", MolarityUnits.mass), 1e-12)
    }

    @Test
    fun `mass from volume and concentration`() {
        val entry = success(
            MolarityCalculator.calculate(
                MolarityMode.MASS_FROM_VOLUME_AND_CONCENTRATION,
                MolarityInputs(
                    concentration = 100.0, concentrationUnit = "mM",
                    volume = 10.0, volumeUnit = "mL",
                    molecularWeight = 58.44, weightUnit = "mg"
                )
            )
        )
        assertEquals("massFromVolumeAndConcentration", entry.operationType)
        assertEquals(58.44, entry.result, 1e-9)
        assertEquals(MolarityDataValue.StringValue("mg"), entry.data["weightUnit"])
    }

    @Test
    fun `volume from mass and concentration`() {
        val entry = success(
            MolarityCalculator.calculate(
                MolarityMode.VOLUME_FROM_MASS_AND_CONCENTRATION,
                MolarityInputs(
                    concentration = 100.0, concentrationUnit = "mM",
                    volumeUnit = "mL",
                    molecularWeight = 58.44,
                    weight = 58.44, weightUnit = "mg"
                )
            )
        )
        assertEquals("volumeFromMassAndConcentration", entry.operationType)
        assertEquals(10.0, entry.result, 1e-9)
    }

    @Test
    fun `concentration from mass and volume`() {
        val entry = success(
            MolarityCalculator.calculate(
                MolarityMode.CONCENTRATION_FROM_MASS_AND_VOLUME,
                MolarityInputs(
                    concentrationUnit = "mM",
                    volume = 10.0, volumeUnit = "mL",
                    molecularWeight = 58.44,
                    weight = 58.44, weightUnit = "mg"
                )
            )
        )
        assertEquals("concentrationFromMassAndVolume", entry.operationType)
        assertEquals(100.0, entry.result, 1e-9)
    }

    @Test
    fun `dilution solves C1V1 equals C2V2`() {
        val entry = success(
            MolarityCalculator.calculate(
                MolarityMode.VOLUME_FROM_STOCK_VOLUME_AND_CONCENTRATION,
                MolarityInputs(
                    volumeUnit = "mL",
                    stockConcentration = 1.0, stockConcentrationUnit = "M",
                    targetConcentration = 100.0, targetConcentrationUnit = "mM",
                    stockVolume = 5.0, stockVolumeUnit = "mL"
                )
            )
        )
        assertEquals("volumeFromStockVolumeAndConcentration", entry.operationType)
        assertEquals(50.0, entry.result, 1e-9)
    }

    @Test
    fun `dynamic solves whichever single field is missing`() {
        val base = MolarityInputs(
            concentration = 100.0, concentrationUnit = "mM",
            volume = 10.0, volumeUnit = "mL",
            molecularWeight = 58.44,
            weight = 58.44, weightUnit = "mg"
        )

        val forWeight = success(MolarityCalculator.calculate(MolarityMode.DYNAMIC, base.copy(weight = null)))
        assertEquals("weight", forWeight.calculatedField)
        assertEquals(58.44, forWeight.result, 1e-9)

        val forVolume = success(MolarityCalculator.calculate(MolarityMode.DYNAMIC, base.copy(volume = null)))
        assertEquals("volume", forVolume.calculatedField)
        assertEquals(10.0, forVolume.result, 1e-9)

        val forConcentration = success(MolarityCalculator.calculate(MolarityMode.DYNAMIC, base.copy(concentration = null)))
        assertEquals("concentration", forConcentration.calculatedField)
        assertEquals(100.0, forConcentration.result, 1e-9)

        val forMw = success(MolarityCalculator.calculate(MolarityMode.DYNAMIC, base.copy(molecularWeight = null)))
        assertEquals("molecularWeight", forMw.calculatedField)
        assertEquals(58.44, forMw.result, 1e-9)
    }

    @Test
    fun `dynamic writes the computed value back into the data map`() {
        val entry = success(
            MolarityCalculator.calculate(
                MolarityMode.DYNAMIC,
                MolarityInputs(
                    concentration = 100.0, concentrationUnit = "mM",
                    volume = 10.0, volumeUnit = "mL",
                    molecularWeight = 58.44,
                    weight = null, weightUnit = "mg"
                )
            )
        )
        assertEquals(MolarityDataValue.NumberValue(58.44), entry.data["weight"])
    }

    @Test
    fun `dynamic rejects fewer than three filled values`() {
        val message = failure(
            MolarityCalculator.calculate(
                MolarityMode.DYNAMIC,
                MolarityInputs(concentration = 100.0, volume = 10.0)
            )
        )
        assertEquals("Please fill at least 3 values to calculate the 4th", message)
    }

    @Test
    fun `dynamic rejects a fully filled form`() {
        val message = failure(
            MolarityCalculator.calculate(
                MolarityMode.DYNAMIC,
                MolarityInputs(concentration = 1.0, volume = 1.0, molecularWeight = 1.0, weight = 1.0)
            )
        )
        assertEquals("All fields are filled. Please clear one field to calculate", message)
    }

    @Test
    fun `division by zero is reported as a calculation error`() {
        val message = failure(
            MolarityCalculator.calculate(
                MolarityMode.VOLUME_FROM_MASS_AND_CONCENTRATION,
                MolarityInputs(concentration = 0.0, molecularWeight = 58.44, weight = 10.0)
            )
        )
        assertEquals("Calculation error", message)
    }

    @Test
    fun `missing required fields are rejected per mode`() {
        listOf(
            MolarityMode.MASS_FROM_VOLUME_AND_CONCENTRATION,
            MolarityMode.VOLUME_FROM_MASS_AND_CONCENTRATION,
            MolarityMode.CONCENTRATION_FROM_MASS_AND_VOLUME,
            MolarityMode.VOLUME_FROM_STOCK_VOLUME_AND_CONCENTRATION
        ).forEach { mode ->
            assertEquals(
                "mode $mode",
                "Please fill all required fields",
                failure(MolarityCalculator.calculate(mode, MolarityInputs()))
            )
        }
    }

    @Test
    fun `operation type wire values match the iOS strings`() {
        assertEquals("dynamic", MolarityMode.DYNAMIC.wireValue)
        assertEquals("massFromVolumeAndConcentration", MolarityMode.MASS_FROM_VOLUME_AND_CONCENTRATION.wireValue)
        assertEquals("volumeFromMassAndConcentration", MolarityMode.VOLUME_FROM_MASS_AND_CONCENTRATION.wireValue)
        assertEquals("concentrationFromMassAndVolume", MolarityMode.CONCENTRATION_FROM_MASS_AND_VOLUME.wireValue)
        assertEquals(
            "volumeFromStockVolumeAndConcentration",
            MolarityMode.VOLUME_FROM_STOCK_VOLUME_AND_CONCENTRATION.wireValue
        )
    }

    @Test
    fun `micro prefixed units use greek small letter mu`() {
        listOf(MolarityUnits.mass, MolarityUnits.volume, MolarityUnits.molarity)
            .flatten()
            .map { it.first }
            .filter { it.length > 1 && !it[0].isLetterOrDigit() || it.startsWith("μ") }
            .forEach { assertTrue("$it should start with U+03BC", it.startsWith("μ")) }
        assertTrue(MolarityUnits.mass.any { it.first == "μg" })
        assertTrue(MolarityUnits.volume.any { it.first == "μL" })
        assertTrue(MolarityUnits.molarity.any { it.first == "μM" })
    }

    @Test
    fun `format expression mirrors the iOS wording`() {
        val entry = success(
            MolarityCalculator.calculate(
                MolarityMode.VOLUME_FROM_STOCK_VOLUME_AND_CONCENTRATION,
                MolarityInputs(
                    volumeUnit = "mL",
                    stockConcentration = 1.0, stockConcentrationUnit = "M",
                    targetConcentration = 100.0, targetConcentrationUnit = "mM",
                    stockVolume = 5.0, stockVolumeUnit = "mL"
                )
            )
        )
        assertEquals(
            "Volume = (Stock Conc. × Stock Volume) / Target Conc. = (1.000 M × 5.000 mL) / 100.000 mM = 50.000 mL",
            MolarityCalculator.formatExpression(entry)
        )
    }

    @Test
    fun `result unit resolves per operation type`() {
        val dilution = success(
            MolarityCalculator.calculate(
                MolarityMode.VOLUME_FROM_STOCK_VOLUME_AND_CONCENTRATION,
                MolarityInputs(
                    volumeUnit = "L",
                    stockConcentration = 1.0, targetConcentration = 1.0, stockVolume = 1.0
                )
            )
        )
        assertEquals("L", MolarityCalculator.resultUnit(dilution))

        val mass = success(
            MolarityCalculator.calculate(
                MolarityMode.MASS_FROM_VOLUME_AND_CONCENTRATION,
                MolarityInputs(concentration = 1.0, volume = 1.0, molecularWeight = 1.0, weightUnit = "kg")
            )
        )
        assertEquals("kg", MolarityCalculator.resultUnit(mass))
    }

    @Test
    fun `encoded history keeps zero valued numbers`() {
        val entry = MolarityHistoryEntry(
            id = "fixed-id",
            data = mapOf(
                "concentration" to MolarityDataValue.NumberValue(0.0),
                "concentrationUnit" to MolarityDataValue.StringValue("mM"),
                "volume" to MolarityDataValue.NullValue
            ),
            operationType = "dynamic",
            result = 0.0,
            timestamp = "2026-01-01T00:00:00.000Z",
            calculatedField = "weight"
        )
        val json = encodeMolarityHistory(listOf(entry))
        assertTrue(json, json.contains("\"concentration\":0.0"))
        assertTrue(json, json.contains("\"result\":0.0"))
        assertTrue(json, json.contains("\"volume\":null"))
        assertTrue(json, json.contains("\"calculatedField\":\"weight\""))
    }
}
