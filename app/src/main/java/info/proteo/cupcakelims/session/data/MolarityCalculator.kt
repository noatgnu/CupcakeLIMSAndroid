package info.proteo.cupcakelims.session.data

import java.util.Locale

object MolarityUnits {
    val mass: List<Pair<String, Double>> = listOf(
        "ng" to 1.0, "μg" to 1_000.0, "mg" to 1_000_000.0, "g" to 1_000_000_000.0, "kg" to 1_000_000_000_000.0
    )
    val volume: List<Pair<String, Double>> = listOf(
        "nL" to 1.0, "μL" to 1_000.0, "mL" to 1_000_000.0, "L" to 1_000_000_000.0
    )
    val molarity: List<Pair<String, Double>> = listOf(
        "nM" to 1.0, "μM" to 1_000.0, "mM" to 1_000_000.0, "M" to 1_000_000_000.0
    )

    fun convert(value: Double, from: String, to: String, table: List<Pair<String, Double>>): Double {
        val fromFactor = table.firstOrNull { it.first == from }?.second ?: return value
        val toFactor = table.firstOrNull { it.first == to }?.second ?: return value
        return value * fromFactor / toFactor
    }
}

enum class MolarityMode(val wireValue: String, val label: String) {
    DYNAMIC("dynamic", "Solve for missing value"),
    MASS_FROM_VOLUME_AND_CONCENTRATION("massFromVolumeAndConcentration", "Mass from volume + concentration"),
    VOLUME_FROM_MASS_AND_CONCENTRATION("volumeFromMassAndConcentration", "Volume from mass + concentration"),
    CONCENTRATION_FROM_MASS_AND_VOLUME("concentrationFromMassAndVolume", "Concentration from mass + volume"),
    VOLUME_FROM_STOCK_VOLUME_AND_CONCENTRATION("volumeFromStockVolumeAndConcentration", "Dilution (stock → target)")
}

data class MolarityInputs(
    val concentration: Double? = null,
    val concentrationUnit: String = "mM",
    val volume: Double? = null,
    val volumeUnit: String = "mL",
    val molecularWeight: Double? = null,
    val weight: Double? = null,
    val weightUnit: String = "mg",
    val stockConcentration: Double? = null,
    val stockConcentrationUnit: String = "M",
    val targetConcentration: Double? = null,
    val targetConcentrationUnit: String = "M",
    val stockVolume: Double? = null,
    val stockVolumeUnit: String = "mL"
)

sealed class MolarityCalcOutcome {
    data class Success(val entry: MolarityHistoryEntry) : MolarityCalcOutcome()
    data class Failure(val message: String) : MolarityCalcOutcome()
}

private fun num(value: Double?): MolarityDataValue =
    value?.let { MolarityDataValue.NumberValue(it) } ?: MolarityDataValue.NullValue

private fun str(value: String): MolarityDataValue = MolarityDataValue.StringValue(value)

object MolarityCalculator {

    fun calculate(mode: MolarityMode, inputs: MolarityInputs): MolarityCalcOutcome = when (mode) {
        MolarityMode.DYNAMIC -> dynamic(inputs)
        MolarityMode.MASS_FROM_VOLUME_AND_CONCENTRATION -> massFromVolumeAndConcentration(inputs)
        MolarityMode.VOLUME_FROM_MASS_AND_CONCENTRATION -> volumeFromMassAndConcentration(inputs)
        MolarityMode.CONCENTRATION_FROM_MASS_AND_VOLUME -> concentrationFromMassAndVolume(inputs)
        MolarityMode.VOLUME_FROM_STOCK_VOLUME_AND_CONCENTRATION -> volumeFromStockVolumeAndConcentration(inputs)
    }

    private fun dynamic(inputs: MolarityInputs): MolarityCalcOutcome {
        val filledCount = listOfNotNull(
            inputs.concentration, inputs.volume, inputs.molecularWeight, inputs.weight
        ).size
        if (filledCount < 3) return MolarityCalcOutcome.Failure("Please fill at least 3 values to calculate the 4th")

        val calculatedField = when {
            inputs.concentration == null -> "concentration"
            inputs.volume == null -> "volume"
            inputs.molecularWeight == null -> "molecularWeight"
            inputs.weight == null -> "weight"
            else -> return MolarityCalcOutcome.Failure("All fields are filled. Please clear one field to calculate")
        }

        val concentrationInM = inputs.concentration
            ?.let { MolarityUnits.convert(it, inputs.concentrationUnit, "M", MolarityUnits.molarity) } ?: 0.0
        val volumeInL = inputs.volume
            ?.let { MolarityUnits.convert(it, inputs.volumeUnit, "L", MolarityUnits.volume) } ?: 0.0
        val weightInG = inputs.weight
            ?.let { MolarityUnits.convert(it, inputs.weightUnit, "g", MolarityUnits.mass) } ?: 0.0
        val mw = inputs.molecularWeight ?: 0.0

        var concentration = inputs.concentration
        var volume = inputs.volume
        var molecularWeight = inputs.molecularWeight
        var weight = inputs.weight

        val result = when (calculatedField) {
            "weight" -> MolarityUnits.convert(concentrationInM * volumeInL * mw, "g", inputs.weightUnit, MolarityUnits.mass)
                .also { weight = it }
            "volume" -> MolarityUnits.convert(weightInG / (concentrationInM * mw), "L", inputs.volumeUnit, MolarityUnits.volume)
                .also { volume = it }
            "concentration" -> MolarityUnits.convert(weightInG / (volumeInL * mw), "M", inputs.concentrationUnit, MolarityUnits.molarity)
                .also { concentration = it }
            "molecularWeight" -> (weightInG / (concentrationInM * volumeInL))
                .also { molecularWeight = it }
            else -> return MolarityCalcOutcome.Failure("Calculation error")
        }
        if (!result.isFinite()) return MolarityCalcOutcome.Failure("Calculation error")

        return MolarityCalcOutcome.Success(
            MolarityHistoryEntry(
                data = mapOf(
                    "concentration" to num(concentration),
                    "concentrationUnit" to str(inputs.concentrationUnit),
                    "volume" to num(volume),
                    "volumeUnit" to str(inputs.volumeUnit),
                    "molecularWeight" to num(molecularWeight),
                    "weight" to num(weight),
                    "weightUnit" to str(inputs.weightUnit)
                ),
                operationType = "dynamic",
                result = result,
                calculatedField = calculatedField
            )
        )
    }

    private fun massFromVolumeAndConcentration(inputs: MolarityInputs): MolarityCalcOutcome {
        val concentration = inputs.concentration
        val volume = inputs.volume
        val molecularWeight = inputs.molecularWeight
        if (concentration == null || volume == null || molecularWeight == null) {
            return MolarityCalcOutcome.Failure("Please fill all required fields")
        }
        val concentrationInM = MolarityUnits.convert(concentration, inputs.concentrationUnit, "M", MolarityUnits.molarity)
        val volumeInL = MolarityUnits.convert(volume, inputs.volumeUnit, "L", MolarityUnits.volume)
        val mass = concentrationInM * volumeInL * molecularWeight
        val finalWeight = MolarityUnits.convert(mass, "g", inputs.weightUnit, MolarityUnits.mass)
        if (!finalWeight.isFinite()) return MolarityCalcOutcome.Failure("Calculation error")

        return MolarityCalcOutcome.Success(
            MolarityHistoryEntry(
                data = mapOf(
                    "concentration" to num(concentration),
                    "concentrationUnit" to str(inputs.concentrationUnit),
                    "volume" to num(volume),
                    "volumeUnit" to str(inputs.volumeUnit),
                    "molecularWeight" to num(molecularWeight),
                    "weightUnit" to str(inputs.weightUnit)
                ),
                operationType = "massFromVolumeAndConcentration",
                result = finalWeight
            )
        )
    }

    private fun volumeFromMassAndConcentration(inputs: MolarityInputs): MolarityCalcOutcome {
        val weight = inputs.weight
        val concentration = inputs.concentration
        val molecularWeight = inputs.molecularWeight
        if (weight == null || concentration == null || molecularWeight == null) {
            return MolarityCalcOutcome.Failure("Please fill all required fields")
        }
        val weightInG = MolarityUnits.convert(weight, inputs.weightUnit, "g", MolarityUnits.mass)
        val concentrationInM = MolarityUnits.convert(concentration, inputs.concentrationUnit, "M", MolarityUnits.molarity)
        val volumeInL = weightInG / (concentrationInM * molecularWeight)
        val finalVolume = MolarityUnits.convert(volumeInL, "L", inputs.volumeUnit, MolarityUnits.volume)
        if (!finalVolume.isFinite()) return MolarityCalcOutcome.Failure("Calculation error")

        return MolarityCalcOutcome.Success(
            MolarityHistoryEntry(
                data = mapOf(
                    "weight" to num(weight),
                    "weightUnit" to str(inputs.weightUnit),
                    "concentration" to num(concentration),
                    "concentrationUnit" to str(inputs.concentrationUnit),
                    "molecularWeight" to num(molecularWeight),
                    "volumeUnit" to str(inputs.volumeUnit)
                ),
                operationType = "volumeFromMassAndConcentration",
                result = finalVolume
            )
        )
    }

    private fun concentrationFromMassAndVolume(inputs: MolarityInputs): MolarityCalcOutcome {
        val weight = inputs.weight
        val volume = inputs.volume
        val molecularWeight = inputs.molecularWeight
        if (weight == null || volume == null || molecularWeight == null) {
            return MolarityCalcOutcome.Failure("Please fill all required fields")
        }
        val weightInG = MolarityUnits.convert(weight, inputs.weightUnit, "g", MolarityUnits.mass)
        val volumeInL = MolarityUnits.convert(volume, inputs.volumeUnit, "L", MolarityUnits.volume)
        val concentrationInM = weightInG / (volumeInL * molecularWeight)
        val finalConcentration = MolarityUnits.convert(concentrationInM, "M", inputs.concentrationUnit, MolarityUnits.molarity)
        if (!finalConcentration.isFinite()) return MolarityCalcOutcome.Failure("Calculation error")

        return MolarityCalcOutcome.Success(
            MolarityHistoryEntry(
                data = mapOf(
                    "weight" to num(weight),
                    "weightUnit" to str(inputs.weightUnit),
                    "volume" to num(volume),
                    "volumeUnit" to str(inputs.volumeUnit),
                    "molecularWeight" to num(molecularWeight),
                    "concentrationUnit" to str(inputs.concentrationUnit)
                ),
                operationType = "concentrationFromMassAndVolume",
                result = finalConcentration
            )
        )
    }

    private fun volumeFromStockVolumeAndConcentration(inputs: MolarityInputs): MolarityCalcOutcome {
        val stockConcentration = inputs.stockConcentration
        val targetConcentration = inputs.targetConcentration
        val stockVolume = inputs.stockVolume
        if (stockConcentration == null || targetConcentration == null || stockVolume == null) {
            return MolarityCalcOutcome.Failure("Please fill all required fields")
        }
        val stockConcInM = MolarityUnits.convert(stockConcentration, inputs.stockConcentrationUnit, "M", MolarityUnits.molarity)
        val targetConcInM = MolarityUnits.convert(targetConcentration, inputs.targetConcentrationUnit, "M", MolarityUnits.molarity)
        val stockVolumeInL = MolarityUnits.convert(stockVolume, inputs.stockVolumeUnit, "L", MolarityUnits.volume)
        val finalVolumeInL = (stockConcInM * stockVolumeInL) / targetConcInM
        val finalVolume = MolarityUnits.convert(finalVolumeInL, "L", inputs.volumeUnit, MolarityUnits.volume)
        if (!finalVolume.isFinite()) return MolarityCalcOutcome.Failure("Calculation error")

        return MolarityCalcOutcome.Success(
            MolarityHistoryEntry(
                data = mapOf(
                    "stockConcentration" to num(stockConcentration),
                    "stockConcentrationUnit" to str(inputs.stockConcentrationUnit),
                    "targetConcentration" to num(targetConcentration),
                    "targetConcentrationUnit" to str(inputs.targetConcentrationUnit),
                    "stockVolume" to num(stockVolume),
                    "stockVolumeUnit" to str(inputs.stockVolumeUnit),
                    "volumeUnit" to str(inputs.volumeUnit)
                ),
                operationType = "volumeFromStockVolumeAndConcentration",
                result = finalVolume
            )
        )
    }

    fun resultUnit(entry: MolarityHistoryEntry): String = when (entry.operationType) {
        "massFromVolumeAndConcentration" -> stringValue(entry.data["weightUnit"])
        "volumeFromMassAndConcentration", "volumeFromStockVolumeAndConcentration" -> stringValue(entry.data["volumeUnit"])
        "concentrationFromMassAndVolume" -> stringValue(entry.data["concentrationUnit"])
        "dynamic" -> when (entry.calculatedField) {
            "weight" -> stringValue(entry.data["weightUnit"])
            "volume" -> stringValue(entry.data["volumeUnit"])
            "concentration" -> stringValue(entry.data["concentrationUnit"])
            "molecularWeight" -> "g/mol"
            else -> ""
        }
        else -> ""
    }

    fun formatExpression(entry: MolarityHistoryEntry): String {
        val resultText = format3(entry.result)
        val unit = resultUnit(entry)
        fun v(key: String) = numberString(entry.data[key])
        fun u(key: String) = stringValue(entry.data[key])

        return when (entry.operationType) {
            "massFromVolumeAndConcentration" ->
                "Mass = Concentration × Volume × MW = ${v("concentration")} ${u("concentrationUnit")} × ${v("volume")} ${u("volumeUnit")} × ${v("molecularWeight")} g/mol = $resultText $unit"
            "volumeFromMassAndConcentration" ->
                "Volume = Mass / (Concentration × MW) = ${v("weight")} ${u("weightUnit")} / (${v("concentration")} ${u("concentrationUnit")} × ${v("molecularWeight")} g/mol) = $resultText $unit"
            "concentrationFromMassAndVolume" ->
                "Concentration = Mass / (Volume × MW) = ${v("weight")} ${u("weightUnit")} / (${v("volume")} ${u("volumeUnit")} × ${v("molecularWeight")} g/mol) = $resultText $unit"
            "volumeFromStockVolumeAndConcentration" ->
                "Volume = (Stock Conc. × Stock Volume) / Target Conc. = (${v("stockConcentration")} ${u("stockConcentrationUnit")} × ${v("stockVolume")} ${u("stockVolumeUnit")}) / ${v("targetConcentration")} ${u("targetConcentrationUnit")} = $resultText $unit"
            "dynamic" -> when (entry.calculatedField) {
                "weight" ->
                    "Weight = Concentration × Volume × MW = ${v("concentration")} ${u("concentrationUnit")} × ${v("volume")} ${u("volumeUnit")} × ${v("molecularWeight")} g/mol = $resultText $unit"
                "volume" ->
                    "Volume = Weight / (Concentration × MW) = ${v("weight")} ${u("weightUnit")} / (${v("concentration")} ${u("concentrationUnit")} × ${v("molecularWeight")} g/mol) = $resultText $unit"
                "concentration" ->
                    "Concentration = Weight / (Volume × MW) = ${v("weight")} ${u("weightUnit")} / (${v("volume")} ${u("volumeUnit")} × ${v("molecularWeight")} g/mol) = $resultText $unit"
                "molecularWeight" ->
                    "MW = Weight / (Concentration × Volume) = ${v("weight")} ${u("weightUnit")} / (${v("concentration")} ${u("concentrationUnit")} × ${v("volume")} ${u("volumeUnit")}) = $resultText g/mol"
                else -> "Result: $resultText $unit"
            }
            else -> "Result: $resultText $unit"
        }
    }

    private fun format3(value: Double): String = String.format(Locale.US, "%.3f", value)

    private fun numberString(value: MolarityDataValue?): String {
        val number = (value as? MolarityDataValue.NumberValue)?.value ?: return "-"
        return format3(number)
    }

    private fun stringValue(value: MolarityDataValue?): String =
        (value as? MolarityDataValue.StringValue)?.value ?: ""
}
