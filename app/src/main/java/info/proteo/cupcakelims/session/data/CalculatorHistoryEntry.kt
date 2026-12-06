package info.proteo.cupcakelims.session.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

private val isoMillisFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

private val calculatorHistoryJson = Json { explicitNulls = false; encodeDefaults = true }

@Serializable
data class CalculatorHistoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val inputPromptFirstValue: Double,
    val inputPromptSecondValue: Double = 0.0,
    val operation: String,
    val result: Double,
    val timestamp: String = isoMillisFormatter.format(Instant.now()),
    val scratched: Boolean? = null
)

fun encodeCalculatorHistory(history: List<CalculatorHistoryEntry>): String =
    calculatorHistoryJson.encodeToString(history)
