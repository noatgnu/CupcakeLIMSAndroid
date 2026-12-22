package info.proteo.cupcakelims.tutorial.data

import info.proteo.cupcakelims.bench.data.BenchSessionChecklistProgress
import info.proteo.cupcakelims.data.db.CupcakeDatabase
import info.proteo.cupcakelims.metadata.data.MetadataTableDto
import kotlinx.serialization.json.Json
import kotlin.math.abs

object TutorialCompletionEvaluator {
    private val json = Json { ignoreUnknownKeys = true }
    private val reagentTokenRegex = Regex(
        "%[0-9a-zA-Z-]+\\.(name|quantity|scaled_quantity|unit)%",
        RegexOption.IGNORE_CASE
    )

    private sealed class FieldLookup {
        data object Missing : FieldLookup()
        data class Scalar(val value: TutorialFieldValue) : FieldLookup()
        data class Array(val values: List<String>) : FieldLookup()
    }

    suspend fun isComplete(
        completion: TutorialCompletion,
        visibleScreens: Set<String>,
        baselineCount: Int?,
        database: CupcakeDatabase,
        checklistProgress: Map<String, BenchSessionChecklistProgress> = emptyMap()
    ): Boolean = when (completion) {
        is TutorialCompletion.ScreenVisible -> completion.screen in visibleScreens
        is TutorialCompletion.RecordExists ->
            countMatching(completion.entity, completion.whereConditions, database, checklistProgress) >= 1
        is TutorialCompletion.RecordCount -> {
            val current = countMatching(completion.entity, completion.whereConditions, database, checklistProgress)
            val baseline = baselineCount ?: current
            (current - baseline) >= completion.delta
        }
        is TutorialCompletion.FieldEquals ->
            fieldEquals(completion.entity, completion.id, completion.field, completion.value, database, checklistProgress)
        TutorialCompletion.Manual -> false
    }

    suspend fun countMatching(
        entity: String,
        whereConditions: Map<String, TutorialPredicate>,
        database: CupcakeDatabase,
        checklistProgress: Map<String, BenchSessionChecklistProgress> = emptyMap()
    ): Int {
        val records = fetchSnapshots(entity, database, checklistProgress)
        return records.count { matchesAll(it, whereConditions) }
    }

    private suspend fun fieldEquals(
        entity: String,
        id: String,
        field: String,
        value: TutorialFieldValue,
        database: CupcakeDatabase,
        checklistProgress: Map<String, BenchSessionChecklistProgress> = emptyMap()
    ): Boolean {
        val normalizedId = id.lowercase()
        val target = fetchSnapshots(entity, database, checklistProgress).firstOrNull { snapshot ->
            snapshot["id"] == FieldLookup.Scalar(TutorialFieldValue.StringValue(normalizedId))
        } ?: return false
        return matches(target[field] ?: FieldLookup.Missing, TutorialPredicate.Equals(value))
    }

    private fun matchesAll(
        snapshot: Map<String, FieldLookup>,
        conditions: Map<String, TutorialPredicate>
    ): Boolean {
        for ((field, predicate) in conditions) {
            if (!matches(snapshot[field] ?: FieldLookup.Missing, predicate)) {
                return false
            }
        }
        return true
    }

    private fun matches(actual: FieldLookup, predicate: TutorialPredicate): Boolean = when (predicate) {
        is TutorialPredicate.NotNull -> when (actual) {
            FieldLookup.Missing -> !predicate.expectedNonNull
            is FieldLookup.Scalar, is FieldLookup.Array -> predicate.expectedNonNull
        }
        is TutorialPredicate.Contains -> {
            if (actual !is FieldLookup.Array) {
                false
            } else {
                val needle = predicate.value.lowercase()
                actual.values.any { it.lowercase() == needle }
            }
        }
        is TutorialPredicate.Equals -> {
            if (actual !is FieldLookup.Scalar) {
                false
            } else {
                when (val a = actual.value) {
                    is TutorialFieldValue.StringValue ->
                        predicate.value is TutorialFieldValue.StringValue &&
                            a.value.equals(predicate.value.value, ignoreCase = true)
                    is TutorialFieldValue.BoolValue ->
                        predicate.value is TutorialFieldValue.BoolValue && a.value == predicate.value.value
                    is TutorialFieldValue.NumberValue ->
                        predicate.value is TutorialFieldValue.NumberValue &&
                            abs(a.value - predicate.value.value) < 1e-9
                }
            }
        }
    }

    private suspend fun fetchSnapshots(
        entity: String,
        database: CupcakeDatabase,
        checklistProgress: Map<String, BenchSessionChecklistProgress> = emptyMap()
    ): List<Map<String, FieldLookup>> = when (entity) {
        "sessions" -> database.sessionDao().all().map { row ->
            buildMap {
                put("id", FieldLookup.Scalar(TutorialFieldValue.StringValue(row.clientId.lowercase())))
                put("enabled", FieldLookup.Scalar(TutorialFieldValue.BoolValue(row.enabled)))
                put("status", FieldLookup.Scalar(TutorialFieldValue.StringValue(row.status)))
                put("protocolIds", FieldLookup.Array(row.protocolClientIds.map { it.lowercase() }))
                row.name?.let { put("name", FieldLookup.Scalar(TutorialFieldValue.StringValue(it))) }
            }
        }
        "annotations" -> database.stepAnnotationDao().all().map { row ->
            mapOf(
                "id" to FieldLookup.Scalar(TutorialFieldValue.StringValue(row.clientId.lowercase())),
                "sessionId" to FieldLookup.Scalar(TutorialFieldValue.StringValue(row.sessionClientId.lowercase())),
                "stepId" to FieldLookup.Scalar(TutorialFieldValue.StringValue(row.stepClientId.lowercase())),
                "annotationType" to FieldLookup.Scalar(TutorialFieldValue.StringValue(row.annotationType)),
                "text" to FieldLookup.Scalar(TutorialFieldValue.StringValue(row.annotationText)),
                "scratched" to FieldLookup.Scalar(TutorialFieldValue.BoolValue(row.scratched)),
                "isVariation" to FieldLookup.Scalar(TutorialFieldValue.BoolValue(row.annotationText.startsWith("Variation:")))
            )
        }
        "session_annotations" -> database.stepAnnotationDao().all().filter { it.stepClientId.isEmpty() }.map { row ->
            mapOf(
                "id" to FieldLookup.Scalar(TutorialFieldValue.StringValue(row.clientId.lowercase())),
                "sessionId" to FieldLookup.Scalar(TutorialFieldValue.StringValue(row.sessionClientId.lowercase())),
                "annotationType" to FieldLookup.Scalar(TutorialFieldValue.StringValue(row.annotationType)),
                "text" to FieldLookup.Scalar(TutorialFieldValue.StringValue(row.annotationText)),
                "scratched" to FieldLookup.Scalar(TutorialFieldValue.BoolValue(row.scratched))
            )
        }
        "time_keepers" -> database.timeKeeperDao().all().map { row ->
            buildMap {
                put("id", FieldLookup.Scalar(TutorialFieldValue.StringValue(row.clientId.lowercase())))
                put("sessionId", FieldLookup.Scalar(TutorialFieldValue.StringValue(row.sessionClientId.lowercase())))
                put("started", FieldLookup.Scalar(TutorialFieldValue.BoolValue(row.started)))
                put("currentDurationSeconds", FieldLookup.Scalar(TutorialFieldValue.NumberValue(row.currentDuration.toDouble())))
                put("originalDurationSeconds", FieldLookup.Scalar(TutorialFieldValue.NumberValue(row.originalDuration.toDouble())))
                row.stepClientId?.let {
                    put("stepId", FieldLookup.Scalar(TutorialFieldValue.StringValue(it.lowercase())))
                }
            }
        }
        "reagent_actions" -> database.reagentActionDao().all().map { row ->
            buildMap {
                put("id", FieldLookup.Scalar(TutorialFieldValue.StringValue(row.clientId.lowercase())))
                put("storedReagentId", FieldLookup.Scalar(TutorialFieldValue.StringValue(row.storedReagentClientId.lowercase())))
                put("actionType", FieldLookup.Scalar(TutorialFieldValue.StringValue(row.actionType)))
                put("quantity", FieldLookup.Scalar(TutorialFieldValue.NumberValue(row.quantity)))
                row.notes?.let { put("notes", FieldLookup.Scalar(TutorialFieldValue.StringValue(it))) }
            }
        }
        "stored_reagents" -> database.storedReagentDao().getAll().map { row ->
            buildMap {
                put("id", FieldLookup.Scalar(TutorialFieldValue.StringValue(row.clientId.lowercase())))
                put("quantity", FieldLookup.Scalar(TutorialFieldValue.NumberValue(row.quantity)))
                put("currentQuantity", FieldLookup.Scalar(TutorialFieldValue.NumberValue(row.currentQuantity ?: row.quantity)))
                put("reagentName", FieldLookup.Scalar(TutorialFieldValue.StringValue(row.reagentName)))
                put("reagentUnit", FieldLookup.Scalar(TutorialFieldValue.StringValue(row.reagentUnit)))
                put("storageLocationServerId", FieldLookup.Scalar(TutorialFieldValue.StringValue(row.storageLocationServerId.toString())))
                row.barcode?.takeIf { it.isNotBlank() }?.let {
                    put("barcode", FieldLookup.Scalar(TutorialFieldValue.StringValue(it)))
                }
            }
        }
        "projects" -> database.projectDao().all().map { row ->
            buildMap {
                put("id", FieldLookup.Scalar(TutorialFieldValue.StringValue(row.clientId.lowercase())))
                put("name", FieldLookup.Scalar(TutorialFieldValue.StringValue(row.projectName)))
                row.projectDescription?.let {
                    put("description", FieldLookup.Scalar(TutorialFieldValue.StringValue(it)))
                }
            }
        }
        "instrument_jobs" -> database.jobDao().all().map { row ->
            buildMap {
                put("id", FieldLookup.Scalar(TutorialFieldValue.StringValue(row.clientId.lowercase())))
                put("jobType", FieldLookup.Scalar(TutorialFieldValue.StringValue(row.jobType)))
                put("status", FieldLookup.Scalar(TutorialFieldValue.StringValue(row.status)))
                row.jobName?.let { put("jobName", FieldLookup.Scalar(TutorialFieldValue.StringValue(it))) }
                row.projectClientId?.let {
                    put("projectId", FieldLookup.Scalar(TutorialFieldValue.StringValue(it.lowercase())))
                }
            }
        }
        "protocols" -> database.protocolDao().all().map { row ->
            mapOf(
                "id" to FieldLookup.Scalar(TutorialFieldValue.StringValue(row.clientId.lowercase())),
                "title" to FieldLookup.Scalar(TutorialFieldValue.StringValue(row.protocolTitle)),
                "isLocallyAuthored" to FieldLookup.Scalar(TutorialFieldValue.BoolValue(row.isLocallyAuthored))
            )
        }
        "sections" -> database.protocolSectionDao().all().map { row ->
            buildMap {
                put("id", FieldLookup.Scalar(TutorialFieldValue.StringValue(row.clientId.lowercase())))
                put("protocolId", FieldLookup.Scalar(TutorialFieldValue.StringValue(row.protocolClientId.lowercase())))
                row.sectionDescription?.let {
                    put("description", FieldLookup.Scalar(TutorialFieldValue.StringValue(it)))
                }
            }
        }
        "step_reagents" -> database.stepReagentDao().all().map { row ->
            mapOf(
                "id" to FieldLookup.Scalar(TutorialFieldValue.StringValue(row.clientId.lowercase())),
                "stepId" to FieldLookup.Scalar(TutorialFieldValue.StringValue(row.stepClientId.lowercase())),
                "quantity" to FieldLookup.Scalar(TutorialFieldValue.NumberValue(row.quantity)),
                "scalable" to FieldLookup.Scalar(TutorialFieldValue.BoolValue(row.scalable)),
                "scalableFactor" to FieldLookup.Scalar(TutorialFieldValue.NumberValue(row.scalableFactor))
            )
        }
        "steps" -> database.protocolStepDao().all().map { row ->
            buildMap {
                put("id", FieldLookup.Scalar(TutorialFieldValue.StringValue(row.clientId.lowercase())))
                put("sectionId", FieldLookup.Scalar(TutorialFieldValue.StringValue(row.sectionClientId.lowercase())))
                row.stepDuration?.takeIf { it > 0 }?.let {
                    put("durationSeconds", FieldLookup.Scalar(TutorialFieldValue.NumberValue(it.toDouble())))
                }
                put(
                    "hasReagentToken",
                    FieldLookup.Scalar(TutorialFieldValue.BoolValue(reagentTokenRegex.containsMatchIn(row.stepDescription)))
                )
            }
        }
        "metadata_columns" -> database.cachedMetadataTableDao().getAll()
            .mapNotNull { runCatching { json.decodeFromString<MetadataTableDto>(it.payloadJson) }.getOrNull() }
            .flatMap { it.columns }
            .map { column ->
                buildMap {
                    put("name", FieldLookup.Scalar(TutorialFieldValue.StringValue(column.name)))
                    column.value?.takeIf { it.isNotEmpty() }?.let {
                        put("value", FieldLookup.Scalar(TutorialFieldValue.StringValue(it)))
                    }
                }
            }
        "bench_checklist" -> checklistProgress.entries.map { (sessionId, progress) ->
            mapOf(
                "id" to FieldLookup.Scalar(TutorialFieldValue.StringValue(sessionId.lowercase())),
                "sessionId" to FieldLookup.Scalar(TutorialFieldValue.StringValue(sessionId.lowercase())),
                "hasCheckedItems" to FieldLookup.Scalar(TutorialFieldValue.BoolValue(!progress.isEmpty)),
                "completedStepCount" to FieldLookup.Scalar(TutorialFieldValue.NumberValue(progress.completedStepIds.size.toDouble())),
                "completedReagentCount" to FieldLookup.Scalar(TutorialFieldValue.NumberValue(progress.completedReagentIds.size.toDouble()))
            )
        }
        else -> emptyList()
    }
}
