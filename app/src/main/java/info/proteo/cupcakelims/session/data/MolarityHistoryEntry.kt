package info.proteo.cupcakelims.session.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encodeToString
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

private val isoMillisFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

private val molarityHistoryJson = Json { explicitNulls = false; encodeDefaults = true }

@Serializable(with = MolarityDataValueSerializer::class)
sealed class MolarityDataValue {
    data class NumberValue(val value: Double) : MolarityDataValue()
    data class StringValue(val value: String) : MolarityDataValue()
    object NullValue : MolarityDataValue()
}

object MolarityDataValueSerializer : KSerializer<MolarityDataValue> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("MolarityDataValue", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: MolarityDataValue) {
        val jsonEncoder = encoder as? JsonEncoder ?: error("MolarityDataValue can only be serialized as JSON")
        val element = when (value) {
            is MolarityDataValue.NumberValue -> JsonPrimitive(value.value)
            is MolarityDataValue.StringValue -> JsonPrimitive(value.value)
            MolarityDataValue.NullValue -> JsonNull
        }
        jsonEncoder.encodeJsonElement(element)
    }

    override fun deserialize(decoder: Decoder): MolarityDataValue {
        val jsonDecoder = decoder as? JsonDecoder ?: error("MolarityDataValue can only be deserialized from JSON")
        val element = jsonDecoder.decodeJsonElement()
        return when {
            element == JsonNull -> MolarityDataValue.NullValue
            element is JsonPrimitive && element.doubleOrNull != null -> MolarityDataValue.NumberValue(element.double)
            element is JsonPrimitive -> MolarityDataValue.StringValue(element.content)
            else -> MolarityDataValue.NullValue
        }
    }
}

@Serializable
data class MolarityHistoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val data: Map<String, MolarityDataValue>,
    val operationType: String,
    val result: Double,
    val timestamp: String = isoMillisFormatter.format(Instant.now()),
    val calculatedField: String? = null,
    val scratched: Boolean? = null
)

fun encodeMolarityHistory(history: List<MolarityHistoryEntry>): String =
    molarityHistoryJson.encodeToString(history)
