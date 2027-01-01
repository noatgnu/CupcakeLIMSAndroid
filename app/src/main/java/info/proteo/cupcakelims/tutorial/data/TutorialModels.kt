package info.proteo.cupcakelims.tutorial.data

import android.content.Context
import info.proteo.cupcakelims.BuildConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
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

sealed class TutorialCondition {
    data class Leaf(val value: String) : TutorialCondition()
    data class All(val children: List<TutorialCondition>) : TutorialCondition()
    data class AnyOf(val children: List<TutorialCondition>) : TutorialCondition()
    data class Not(val inner: TutorialCondition) : TutorialCondition()
}

sealed class TutorialOptionalOverride<out T> {
    data object Absent : TutorialOptionalOverride<Nothing>()
    data object Clear : TutorialOptionalOverride<Nothing>()
    data class Set<T>(val value: T) : TutorialOptionalOverride<T>()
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

data class TutorialStepVariant(
    val id: String? = null,
    val whenCondition: TutorialCondition,
    val title: String? = null,
    val body: String? = null,
    val anchor: TutorialOptionalOverride<String> = TutorialOptionalOverride.Absent,
    val fallbackAnchor: TutorialOptionalOverride<String> = TutorialOptionalOverride.Absent,
    val completion: TutorialCompletion? = null
)

data class TutorialStep(
    val id: String,
    val title: String,
    val body: String,
    val anchor: String?,
    val anchorOverrides: Map<String, String> = emptyMap(),
    val bodyOverrides: Map<String, String> = emptyMap(),
    val completion: TutorialCompletion,
    val fallbackAnchor: String? = null,
    val whenCondition: TutorialCondition? = null,
    val variants: List<TutorialStepVariant> = emptyList()
) {
    val resolvedAnchor: String?
        get() = anchorOverrides["android"] ?: anchor

    val resolvedFallbackAnchor: String?
        get() = fallbackAnchor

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
    val topic: String? = null,
    val language: String = "en",
    val requires: TutorialCondition? = null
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
    val currentTargetId: String
        get() = if (BuildConfig.FLAVOR == "foss") "android-foss" else "android-play"

    data class Index(
        val version: Int = 1,
        val target: String? = null,
        val language: String = "en",
        val languages: List<String> = listOf("en"),
        val tutorials: List<String>,
        val seedVersion: Int,
        val seedSHA256: String,
        val tokenFallbacks: Map<String, String> = emptyMap()
    )

    fun decodeIndex(jsonText: String): Index {
        val root = Json.parseToJsonElement(jsonText).jsonObject
        val version = root.requiredInt("version")
        if (version != 1 && version != 2) {
            throw TutorialDecodeException("Unsupported tutorial catalog version: $version")
        }
        val target = root["target"]?.jsonPrimitive?.takeIf { it.isString }?.content
        val language = root["language"]?.jsonPrimitive?.takeIf { it.isString }?.content ?: "en"
        val languages = root["languages"]?.jsonArray?.map { it.jsonPrimitive.content } ?: listOf(language)
        val tokenFallbacks = root["tokenFallbacks"]?.jsonObject?.mapValues { (_, v) ->
            v.jsonPrimitive.content
        } ?: emptyMap()
        return Index(
            version = version,
            target = target,
            language = language,
            languages = languages,
            tutorials = root.getValue("tutorials").jsonArray.map { it.jsonPrimitive.content },
            seedVersion = root.requiredInt("seedVersion"),
            seedSHA256 = root.requiredString("seedSHA256"),
            tokenFallbacks = tokenFallbacks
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
        val language = root["language"]?.jsonPrimitive?.takeIf { it.isString }?.content ?: "en"
        val title = root.requiredString("title")
        val summary = root.requiredString("summary")
        val estimatedMinutes = root.requiredInt("estimatedMinutes")
        val requires = root["requires"]?.let { parseCondition(it) }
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
            topic = root["topic"]?.jsonPrimitive?.takeIf { it.isString }?.content,
            language = language,
            requires = requires
        )
    }

    fun loadBundled(context: Context): List<TutorialDefinition> = loadIndex(context).tutorials.map { id ->
        val path = "tutorial/tutorials/$id.json"
        val jsonText = context.assets.open(path).bufferedReader().use { it.readText() }
        decode(jsonText)
    }

    fun parseCondition(element: kotlinx.serialization.json.JsonElement): TutorialCondition {
        if (element is JsonPrimitive && element.isString) {
            val value = element.content
            if (value.isEmpty()) {
                throw TutorialDecodeException("Condition leaf must be non-empty")
            }
            return TutorialCondition.Leaf(value)
        }
        if (element !is JsonObject || element.keys.size != 1) {
            throw TutorialDecodeException("Condition object must have exactly one operator")
        }
        val key = element.keys.first()
        return when (key) {
            "all" -> {
                val items = element.getValue("all").jsonArray.map { parseCondition(it) }
                if (items.isEmpty()) {
                    throw TutorialDecodeException("Condition operator all must be non-empty")
                }
                TutorialCondition.All(items)
            }
            "any" -> {
                val items = element.getValue("any").jsonArray.map { parseCondition(it) }
                if (items.isEmpty()) {
                    throw TutorialDecodeException("Condition operator any must be non-empty")
                }
                TutorialCondition.AnyOf(items)
            }
            "not" -> TutorialCondition.Not(parseCondition(element.getValue("not")))
            else -> throw TutorialDecodeException("Unknown condition operator: $key")
        }
    }

    private fun parseOptionalStringOverride(obj: JsonObject, key: String): TutorialOptionalOverride<String> {
        if (!obj.containsKey(key)) return TutorialOptionalOverride.Absent
        val element = obj.getValue(key)
        if (element is JsonNull) return TutorialOptionalOverride.Clear
        val primitive = element.jsonPrimitive
        if (!primitive.isString) {
            throw TutorialDecodeException("Override $key must be a string or null")
        }
        return TutorialOptionalOverride.Set(primitive.content)
    }

    private fun parseVariant(obj: JsonObject): TutorialStepVariant {
        val whenElement = obj["when"]
            ?: throw TutorialDecodeException("Variant is missing required field: when")
        val id = obj["id"]?.jsonPrimitive?.takeIf { it.isString }?.content
        val title = obj["title"]?.jsonPrimitive?.takeIf { it.isString }?.content
        val body = obj["body"]?.jsonPrimitive?.takeIf { it.isString }?.content
        val anchor = parseOptionalStringOverride(obj, "anchor")
        val fallbackAnchor = parseOptionalStringOverride(obj, "fallbackAnchor")
        val completion = obj["completion"]?.jsonObject?.let { parseCompletion(it) }
        return TutorialStepVariant(
            id = id,
            whenCondition = parseCondition(whenElement),
            title = title,
            body = body,
            anchor = anchor,
            fallbackAnchor = fallbackAnchor,
            completion = completion
        )
    }

    private fun parseStep(obj: JsonObject): TutorialStep {
        val id = obj.requiredString("id")
        val title = obj.requiredString("title")
        val body = obj.requiredString("body")
        val anchor = obj["anchor"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.takeIf { it.isString }?.content
        val fallbackAnchor = obj["fallbackAnchor"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.takeIf { it.isString }?.content
        val whenCondition = obj["when"]?.let { parseCondition(it) }
        val variants = obj["variants"]?.jsonArray?.map { parseVariant(it.jsonObject) } ?: emptyList()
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
            completion = parseCompletion(completionObj),
            fallbackAnchor = fallbackAnchor,
            whenCondition = whenCondition,
            variants = variants
        )
    }

    fun parseCompletion(obj: JsonObject): TutorialCompletion {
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
