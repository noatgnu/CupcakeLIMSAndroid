package info.proteo.cupcakelims.tutorial.data

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class TutorialDecodeException(message: String) : IllegalArgumentException(message)

sealed class TutorialFieldValue {
    data class StringValue(val value: String) : TutorialFieldValue()
    data class BoolValue(val value: Boolean) : TutorialFieldValue()
    data class NumberValue(val value: Double) : TutorialFieldValue()
}

sealed class TutorialPredicate {
    data class Equals(val value: TutorialFieldValue) : TutorialPredicate()
    data class Contains(val value: String) : TutorialPredicate()
    data class NotNull(val expectedNonNull: Boolean) : TutorialPredicate()
}

sealed class TutorialCompletion {
    data class ScreenVisible(val screen: String) : TutorialCompletion()
    data class RecordExists(
        val entity: String,
        val whereConditions: Map<String, TutorialPredicate>
    ) : TutorialCompletion()
    data class RecordCount(
        val entity: String,
        val whereConditions: Map<String, TutorialPredicate>,
        val delta: Int
    ) : TutorialCompletion()
    data class FieldEquals(
        val entity: String,
        val id: String,
        val field: String,
        val value: TutorialFieldValue
    ) : TutorialCompletion()
    data object Manual : TutorialCompletion()
}

data class TutorialStep(
    val id: String,
    val title: String,
    val body: String,
    val anchor: String?,
    val anchorOverrides: Map<String, String> = emptyMap(),
    val bodyOverrides: Map<String, String> = emptyMap(),
    val completion: TutorialCompletion
) {
    val resolvedAnchor: String?
        get() = anchorOverrides["android"] ?: anchor

    val resolvedBody: String
        get() = bodyOverrides["android"] ?: body
}

data class TutorialDefinition(
    val id: String,
    val version: Int,
    val title: String,
    val summary: String,
    val estimatedMinutes: Int,
    val steps: List<TutorialStep>,
    val topic: String? = null
) {
    fun matchesSearch(query: String): Boolean {
        val terms = query.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (terms.isEmpty()) return true
        val haystack = (listOf(title, summary, topic.orEmpty()) + steps.map { it.title }).joinToString(" ")
        return terms.all { haystack.contains(it, ignoreCase = true) }
    }
}

enum class TutorialStatus(val label: String) {
    NotStarted("Not started"),
    InProgress("In progress"),
    Completed("Completed")
}

data class TutorialTopicGroup(val topic: String, val tutorials: List<TutorialDefinition>) {
    companion object {
        fun grouping(tutorials: List<TutorialDefinition>): List<TutorialTopicGroup> {
            val grouped = LinkedHashMap<String, MutableList<TutorialDefinition>>()
            for (tutorial in tutorials) {
                grouped.getOrPut(tutorial.topic ?: "Other") { mutableListOf() }.add(tutorial)
            }
            return grouped.map { (topic, items) -> TutorialTopicGroup(topic, items) }
        }
    }
}

object TutorialCatalog {
    data class Index(val tutorials: List<String>, val seedVersion: Int, val seedSHA256: String)

    fun decodeIndex(jsonText: String): Index {
        val root = Json.parseToJsonElement(jsonText).jsonObject
        if (root.requiredInt("version") != 1) {
            throw TutorialDecodeException("Unsupported tutorial catalog version")
        }
        return Index(
            tutorials = root.getValue("tutorials").jsonArray.map { it.jsonPrimitive.content },
            seedVersion = root.requiredInt("seedVersion"),
            seedSHA256 = root.requiredString("seedSHA256")
        )
    }

    fun loadIndex(context: Context): Index =
        decodeIndex(context.assets.open("tutorial/tutorials/index.json").bufferedReader().use { it.readText() })

    private val allowedPredicateKeys = setOf("equals", "contains", "notNull")

    fun decode(jsonText: String): TutorialDefinition {
        val root = try {
            Json.parseToJsonElement(jsonText).jsonObject
        } catch (error: Exception) {
            throw TutorialDecodeException("Invalid tutorial JSON: ${error.message}")
        }
        val id = root.requiredString("id")
        val version = root.requiredInt("version")
        val title = root.requiredString("title")
        val summary = root.requiredString("summary")
        val estimatedMinutes = root.requiredInt("estimatedMinutes")
        val stepsArray = root["steps"]?.jsonArray
            ?: throw TutorialDecodeException("Missing required field: steps")
        val steps = stepsArray.map { element -> parseStep(element.jsonObject) }
        return TutorialDefinition(
            id = id,
            version = version,
            title = title,
            summary = summary,
            estimatedMinutes = estimatedMinutes,
            steps = steps,
            topic = root["topic"]?.jsonPrimitive?.takeIf { it.isString }?.content
        )
    }

    fun loadBundled(context: Context): List<TutorialDefinition> = loadIndex(context).tutorials.map { id ->
        val path = "tutorial/tutorials/$id.json"
        val jsonText = context.assets.open(path).bufferedReader().use { it.readText() }
        decode(jsonText)
    }

    private fun parseStep(obj: JsonObject): TutorialStep {
        val id = obj.requiredString("id")
        val title = obj.requiredString("title")
        val body = obj.requiredString("body")
        val anchor = obj["anchor"]?.jsonPrimitive?.takeIf { it.isString }?.content
        val overrides = obj["anchorOverrides"]?.jsonObject?.mapValues { (_, value) ->
            value.jsonPrimitive.content
        } ?: emptyMap()
        val bodyOverrides = obj["bodyOverrides"]?.jsonObject?.mapValues { (_, value) ->
            value.jsonPrimitive.content
        } ?: emptyMap()
        val completionObj = obj["completion"]?.jsonObject
            ?: throw TutorialDecodeException("Missing required field: completion")
        return TutorialStep(
            id = id,
            title = title,
            body = body,
            anchor = anchor,
            anchorOverrides = overrides,
            bodyOverrides = bodyOverrides,
            completion = parseCompletion(completionObj)
        )
    }

    private fun parseCompletion(obj: JsonObject): TutorialCompletion {
        val kind = obj.requiredString("kind")
        return when (kind) {
            "screenVisible" -> {
                val screen = obj.requiredString("screen")
                TutorialCompletion.ScreenVisible(screen = screen)
            }
            "recordExists" -> {
                val entity = obj.requiredString("entity")
                val where = parseWhere(obj["where"]?.jsonObject)
                TutorialCompletion.RecordExists(entity = entity, whereConditions = where)
            }
            "recordCount" -> {
                val entity = obj.requiredString("entity")
                val where = parseWhere(obj["where"]?.jsonObject)
                val delta = obj["delta"]?.jsonPrimitive?.intOrNull ?: 1
                TutorialCompletion.RecordCount(entity = entity, whereConditions = where, delta = delta)
            }
            "fieldEquals" -> {
                val entity = obj.requiredString("entity")
                val id = obj.requiredString("id")
                val field = obj.requiredString("field")
                val valuePrimitive = obj["value"]?.jsonPrimitive
                    ?: throw TutorialDecodeException("Missing required field: value")
                TutorialCompletion.FieldEquals(
                    entity = entity,
                    id = id,
                    field = field,
                    value = parseFieldValue(valuePrimitive)
                )
            }
            "manual" -> TutorialCompletion.Manual
            else -> throw TutorialDecodeException("Unknown tutorial completion kind: $kind")
        }
    }

    private fun parseWhere(obj: JsonObject?): Map<String, TutorialPredicate> {
        if (obj == null) return emptyMap()
        return obj.mapValues { (_, rawPredicate) ->
            val predicateObj = rawPredicate.jsonObject
            for (key in predicateObj.keys) {
                if (key !in allowedPredicateKeys) {
                    throw TutorialDecodeException("Unknown predicate operator: $key")
                }
            }
            when {
                predicateObj.containsKey("equals") -> {
                    TutorialPredicate.Equals(parseFieldValue(predicateObj.getValue("equals").jsonPrimitive))
                }
                predicateObj.containsKey("contains") -> {
                    val needle = predicateObj.getValue("contains").jsonPrimitive
                    if (!needle.isString) {
                        throw TutorialDecodeException("Predicate contains must be a string")
                    }
                    TutorialPredicate.Contains(needle.content)
                }
                predicateObj.containsKey("notNull") -> {
                    val flag = predicateObj.getValue("notNull").jsonPrimitive.booleanOrNull
                        ?: throw TutorialDecodeException("Predicate notNull must be a boolean")
                    TutorialPredicate.NotNull(flag)
                }
                else -> throw TutorialDecodeException("Predicate has no operator")
            }
        }
    }

    private fun parseFieldValue(primitive: JsonPrimitive): TutorialFieldValue {
        if (primitive.isString) {
            return TutorialFieldValue.StringValue(primitive.content)
        }
        primitive.booleanOrNull?.let { return TutorialFieldValue.BoolValue(it) }
        primitive.doubleOrNull?.let { return TutorialFieldValue.NumberValue(it) }
        throw TutorialDecodeException("Unsupported field value: $primitive")
    }

    private fun JsonObject.requiredString(key: String): String {
        val primitive = this[key]?.jsonPrimitive
            ?: throw TutorialDecodeException("Missing required field: $key")
        if (!primitive.isString || primitive.content.isEmpty()) {
            throw TutorialDecodeException("Missing required field: $key")
        }
        return primitive.content
    }

    private fun JsonObject.requiredInt(key: String): Int {
        return this[key]?.jsonPrimitive?.intOrNull
            ?: throw TutorialDecodeException("Missing required integer field: $key")
    }
}
