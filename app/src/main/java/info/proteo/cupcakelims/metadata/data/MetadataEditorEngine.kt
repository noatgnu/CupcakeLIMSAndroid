package info.proteo.cupcakelims.metadata.data

import info.proteo.cupcakelims.ontology.data.OfflineColumnTemplateRule
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class MetadataValidatorSpec(
    val type: String,
    val values: List<String> = emptyList(),
    val units: List<String> = emptyList(),
    val pattern: String? = null,
    val format: String? = null,
    val specialValues: List<String> = emptyList(),
    val ontologies: List<String> = emptyList(),
    val prefix: String? = null
)

data class MetadataEditorColumnRules(
    val ontologyType: String? = null,
    val ontologyOptions: List<String> = emptyList(),
    val inputType: String? = null,
    val units: List<String> = emptyList(),
    val possibleDefaultValues: List<String> = emptyList(),
    val validators: List<MetadataValidatorSpec> = emptyList(),
    val customPattern: String? = null,
    val customAccessionFormat: String? = null,
    val customSpecialValues: List<String> = emptyList()
) {
    val isOntologyColumn: Boolean
        get() = !ontologyType.isNullOrBlank() ||
            ontologyOptions.isNotEmpty() ||
            inputType == "ontology" ||
            validators.any { it.type == "ontology" }

    val effectiveAllowedValues: List<String>
        get() {
            validators.firstOrNull { it.type == "values" && it.values.isNotEmpty() }?.let { return it.values }
            if (inputType == "select" && possibleDefaultValues.isNotEmpty()) return possibleDefaultValues
            return emptyList()
        }

    val effectiveUnits: List<String>
        get() {
            validators.firstOrNull { it.type == "number_with_unit" && it.units.isNotEmpty() }?.let { return it.units }
            return units
        }

    val effectivePattern: String?
        get() {
            validators.firstOrNull { it.type == "pattern" && !it.pattern.isNullOrBlank() }?.let { return it.pattern }
            return customPattern?.takeIf { it.isNotBlank() }
        }

    val effectiveAccessionFormat: String?
        get() {
            validators.firstOrNull { it.type == "accession" && !it.format.isNullOrBlank() }?.let { return it.format }
            return customAccessionFormat?.takeIf { it.isNotBlank() }
        }

    val effectiveSpecialValues: List<String>
        get() = customSpecialValues + validators.flatMap { it.specialValues }

    val accessionPrefix: String?
        get() = validators.firstOrNull { it.type == "accession" && !it.prefix.isNullOrBlank() }?.prefix

    val semverPrefix: String?
        get() = validators.firstOrNull { it.type == "semver" && !it.prefix.isNullOrBlank() }?.prefix

    val effectiveOntologyKeys: List<String>
        get() {
            val keys = linkedSetOf<String>()
            ontologyType?.takeIf { it.isNotBlank() }?.let { keys += it }
            ontologyOptions.filter { it.isNotBlank() }.forEach { keys += it }
            validators.filter { it.type == "ontology" }.forEach { spec ->
                spec.ontologies.filter { it.isNotBlank() }.forEach { keys += it }
            }
            return keys.toList()
        }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun from(
            column: MetadataColumnDto,
            offlineTemplate: OfflineColumnTemplateRule? = null
        ): MetadataEditorColumnRules {
            val colValidators = parseValidatorObjects(column.validators.orEmpty())
            val templateValidators = parseValidatorsJson(offlineTemplate?.validatorsJson)
            val customRules = column.customValidationRules ?: parseObjectJson(offlineTemplate?.customValidationRulesJson)
            val templateOptions = parseStringListJson(offlineTemplate?.ontologyOptionsJson)
            val templateUnits = parseStringListJson(offlineTemplate?.unitsJson)
            val templateDefaults = parseStringListJson(offlineTemplate?.possibleDefaultValuesJson)
            val colDefaults = column.possibleDefaultValues.orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }

            return MetadataEditorColumnRules(
                ontologyType = column.ontologyType?.takeIf { it.isNotBlank() } ?: offlineTemplate?.ontologyType,
                ontologyOptions = column.ontologyOptions?.takeIf { it.isNotEmpty() } ?: templateOptions,
                inputType = column.inputType?.takeIf { it.isNotBlank() } ?: offlineTemplate?.inputType,
                units = column.units?.takeIf { it.isNotEmpty() } ?: templateUnits,
                possibleDefaultValues = colDefaults.ifEmpty { templateDefaults },
                validators = colValidators.ifEmpty { templateValidators },
                customPattern = customRules?.get("pattern")?.let { (it as? JsonPrimitive)?.contentOrNull },
                customAccessionFormat = customRules?.get("accession_format")?.let { (it as? JsonPrimitive)?.contentOrNull },
                customSpecialValues = customRules?.get("special_values")?.let(::extractStringList).orEmpty()
            )
        }

        private fun parseStringListJson(raw: String?): List<String> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                json.parseToJsonElement(raw).jsonArray.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            }.getOrDefault(emptyList())
        }

        private fun parseObjectJson(raw: String?): JsonObject? {
            if (raw.isNullOrBlank()) return null
            return runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
        }

        private fun parseValidatorsJson(raw: String?): List<MetadataValidatorSpec> {
            if (raw.isNullOrBlank()) return emptyList()
            val objects = runCatching {
                json.parseToJsonElement(raw).jsonArray.mapNotNull { it as? JsonObject }
            }.getOrDefault(emptyList())
            return parseValidatorObjects(objects)
        }

        private fun parseValidatorObjects(objects: List<JsonObject>): List<MetadataValidatorSpec> =
            objects.mapNotNull { obj ->
                val type = (obj["type"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                val params = obj["params"] as? JsonObject
                MetadataValidatorSpec(
                    type = type,
                    values = params?.get("values")?.let(::extractStringList).orEmpty(),
                    units = params?.get("units")?.let(::extractStringList).orEmpty(),
                    pattern = params?.get("pattern")?.let { (it as? JsonPrimitive)?.contentOrNull },
                    format = params?.get("format")?.let { (it as? JsonPrimitive)?.contentOrNull },
                    specialValues = params?.get("special_values")?.let(::extractStringList).orEmpty(),
                    ontologies = params?.get("ontologies")?.let(::extractStringList).orEmpty(),
                    prefix = params?.get("prefix")?.let { (it as? JsonPrimitive)?.contentOrNull }
                )
            }

        private fun extractStringList(element: JsonElement): List<String> =
            (element as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
    }
}

sealed interface MetadataPendingColumnScope {
    fun isPending(sampleIndex: Int): Boolean
    fun merged(other: MetadataPendingColumnScope): MetadataPendingColumnScope

    data object AllSamples : MetadataPendingColumnScope {
        override fun isPending(sampleIndex: Int): Boolean = true
        override fun merged(other: MetadataPendingColumnScope): MetadataPendingColumnScope = AllSamples
    }

    data class Samples(val indices: Set<Int>) : MetadataPendingColumnScope {
        override fun isPending(sampleIndex: Int): Boolean = sampleIndex in indices
        override fun merged(other: MetadataPendingColumnScope): MetadataPendingColumnScope = when (other) {
            AllSamples -> AllSamples
            is Samples -> Samples(indices + other.indices)
        }
    }
}

enum class MetadataCellVisualState {
    FILLED,
    EMPTY_OPTIONAL,
    EMPTY_REQUIRED,
    INVALID,
    NOT_APPLICABLE,
    LOCKED,
    WAITING_TO_SYNC,
    SYNC_CONFLICT
}

data class MetadataCellEvaluation(
    val value: String,
    val state: MetadataCellVisualState,
    val validationError: String?,
    val isLocked: Boolean,
    val isPendingSync: Boolean,
    val hasSyncConflict: Boolean
) {
    val needsAttention: Boolean
        get() = state == MetadataCellVisualState.EMPTY_REQUIRED || validationError != null || hasSyncConflict
}

data class MetadataValueGroup(
    val id: String,
    val value: String,
    val sampleIndices: List<Int>,
    val rangeLabel: String,
    val state: MetadataCellVisualState,
    val validationError: String?,
    val needsAttention: Boolean
) {
    val displayValue: String
        get() = if (value.trim().isEmpty()) "(Empty)" else value

    val summaryLine: String
        get() = "$displayValue, $rangeLabel"
}

data class MetadataColumnGroupsSummary(
    val columnId: Long,
    val groups: List<MetadataValueGroup>,
    val isCollapsedUniquePerSample: Boolean,
    val collapsedLabel: String,
    val filledCount: Int,
    val emptyRequiredCount: Int,
    val invalidCount: Int,
    val notApplicableCount: Int,
    val lockedCount: Int,
    val waitingToSyncCount: Int,
    val syncConflictCount: Int,
    val needsAttention: Boolean
) {
    fun accessibilitySummary(columnTitle: String, sampleCount: Int): String {
        val parts = mutableListOf("$columnTitle: $sampleCount samples", "$filledCount filled")
        if (emptyRequiredCount > 0) parts += "$emptyRequiredCount required empty"
        if (invalidCount > 0) parts += "$invalidCount invalid"
        if (notApplicableCount > 0) parts += "$notApplicableCount not applicable"
        if (lockedCount > 0) parts += "$lockedCount locked"
        if (waitingToSyncCount > 0) parts += "$waitingToSyncCount waiting to sync"
        if (syncConflictCount > 0) parts += "$syncConflictCount sync conflict"
        return parts.joinToString(", ")
    }
}

object MetadataEditorEngine {
    private val specialSentinels = setOf("not applicable", "not available", "anonymized", "pooled")
    private val numberWithUnitRegex = Regex("""^-?\d+(?:\.\d+)?\s*([A-Za-z%/µμ°][A-Za-z0-9%/µμ°._-]*)?$""")
    private val semverRegex = Regex("""^\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?(?:\+[0-9A-Za-z.-]+)?$""")
    private val namedAccessionPatterns = mapOf(
        "biosample" to """^SAM[NED][A-Z]?\d+$""",
        "cellosaurus" to """^CVCL_[A-Z0-9]{4}$"""
    )
    private val regexCache = java.util.concurrent.ConcurrentHashMap<String, Regex>()

    private fun cachedRegex(pattern: String): Regex? =
        regexCache[pattern] ?: runCatching { Regex(pattern) }.getOrNull()?.also { regexCache[pattern] = it }

    fun accessionPattern(rules: MetadataEditorColumnRules): String? {
        rules.effectiveAccessionFormat?.let { format ->
            namedAccessionPatterns[format.lowercase()]?.let { return it }
            return if (format.startsWith("^") || format.endsWith("$")) format else null
        }
        return rules.accessionPrefix?.let { "^(?:$it)\\d+$" }
    }

    fun canEditCell(
        tableCanEdit: Boolean,
        tableIsLocked: Boolean,
        contextEditable: Boolean,
        readonly: Boolean,
        hidden: Boolean,
        staffOnly: Boolean,
        canEditStaffOnlyColumns: Boolean
    ): Boolean {
        if (!contextEditable || !tableCanEdit || tableIsLocked || readonly || hidden) return false
        return !staffOnly || canEditStaffOnlyColumns
    }

    fun resolvedValues(column: MetadataColumnDto, sampleCount: Int): Map<Int, String> {
        if (sampleCount <= 0) return emptyMap()
        val defaultValue = when {
            !column.value.isNullOrEmpty() -> column.value
            column.notApplicable -> "not applicable"
            column.notAvailable -> "not available"
            else -> ""
        }
        val overrides = mutableMapOf<Int, String>()
        for (modifier in column.modifiers) {
            for (index in parseSampleIndices(modifier.samples).orEmpty()) {
                overrides.putIfAbsent(index, modifier.value)
            }
        }
        val result = LinkedHashMap<Int, String>(sampleCount)
        for (sampleIndex in 1..sampleCount) {
            result[sampleIndex] = overrides[sampleIndex] ?: defaultValue
        }
        return result
    }

    fun validateValue(
        rawValue: String,
        rules: MetadataEditorColumnRules,
        ontologyLookup: ((String, List<String>) -> Boolean)? = null
    ): String? {
        val trimmed = rawValue.trim()
        if (trimmed.isEmpty()) return null
        val lowered = trimmed.lowercase()
        if (lowered in specialSentinels) return null
        if (rules.effectiveSpecialValues.any { it.equals(trimmed, ignoreCase = true) }) return null

        val allowedValues = rules.effectiveAllowedValues
        if (allowedValues.isNotEmpty() && allowedValues.none { it.equals(trimmed, ignoreCase = true) }) {
            return "Must be one of: ${allowedValues.take(5).joinToString(", ")}"
        }

        val isNumberWithUnit = rules.inputType == "number_with_unit" ||
            rules.validators.any { it.type == "number_with_unit" }
        if (isNumberWithUnit) {
            val match = numberWithUnitRegex.matchEntire(trimmed) ?: return "Expected a numeric value"
            val validUnits = rules.effectiveUnits
            if (validUnits.isNotEmpty()) {
                val unit = match.groupValues[1]
                if (unit.isEmpty()) return "Expected a unit (${validUnits.joinToString(", ")})"
                if (validUnits.none { it.equals(unit, ignoreCase = true) }) {
                    return "Unit must be one of: ${validUnits.joinToString(", ")}"
                }
            }
        }

        rules.effectivePattern?.let { pattern ->
            val regex = cachedRegex(pattern)
            if (regex != null && !regex.containsMatchIn(trimmed)) {
                return "Does not match required pattern"
            }
        }

        val isSemver = rules.inputType == "semver" || rules.validators.any { it.type == "semver" }
        val semver = rules.semverPrefix?.let { cachedRegex("^(?:${Regex.escape(it)})?" + semverRegex.pattern.removePrefix("^")) } ?: semverRegex
        if (isSemver && !semver.matches(trimmed)) {
            return "Expected semantic version (e.g. 1.0.0)"
        }

        val isAccession = rules.inputType == "accession" || rules.validators.any { it.type == "accession" }
        if (isAccession) {
            val regex = accessionPattern(rules)?.let(::cachedRegex)
            if (regex != null && !regex.containsMatchIn(trimmed)) {
                return "Expected accession format"
            }
        }

        if (rules.isOntologyColumn) {
            if (trimmed.contains("NT=") || trimmed.contains("AC=")) {
                val pairs = trimmed.split(";").map { it.trim() }
                val hasNT = pairs.any { it.startsWith("NT=") && it.length > 3 }
                if (!hasNT) return "Missing ontology term name (NT=...)"
            } else if (ontologyLookup != null) {
                val keys = rules.effectiveOntologyKeys
                if (keys.isNotEmpty() && !ontologyLookup(trimmed, keys)) {
                    return "Not found in ${keys.joinToString("/")} ontology"
                }
            }
        }

        return null
    }

    fun evaluateCell(
        value: String,
        mandatory: Boolean,
        hidden: Boolean,
        canEdit: Boolean,
        isPendingSync: Boolean,
        hasSyncConflict: Boolean,
        rules: MetadataEditorColumnRules,
        ontologyLookup: ((String, List<String>) -> Boolean)? = null
    ): MetadataCellEvaluation {
        val trimmed = value.trim()
        val lowered = trimmed.lowercase()
        val isNA = lowered == "not applicable" || lowered == "not available"
        val validationError = if (isNA) null else validateValue(trimmed, rules, ontologyLookup)
        val isLocked = !canEdit

        val state = when {
            hasSyncConflict -> MetadataCellVisualState.SYNC_CONFLICT
            validationError != null -> MetadataCellVisualState.INVALID
            trimmed.isEmpty() && mandatory && !hidden -> MetadataCellVisualState.EMPTY_REQUIRED
            isPendingSync -> MetadataCellVisualState.WAITING_TO_SYNC
            isNA -> MetadataCellVisualState.NOT_APPLICABLE
            isLocked -> MetadataCellVisualState.LOCKED
            trimmed.isEmpty() -> MetadataCellVisualState.EMPTY_OPTIONAL
            else -> MetadataCellVisualState.FILLED
        }

        return MetadataCellEvaluation(
            value = value,
            state = state,
            validationError = validationError,
            isLocked = isLocked,
            isPendingSync = isPendingSync,
            hasSyncConflict = hasSyncConflict
        )
    }

    fun formatSampleRanges(indices: List<Int>): String {
        val sorted = indices.distinct().sorted()
        if (sorted.isEmpty()) return "no samples"
        if (sorted.size == 1) return "sample ${sorted[0]}"
        val segments = mutableListOf<String>()
        var start = sorted[0]
        var prev = sorted[0]
        for (i in 1 until sorted.size) {
            val current = sorted[i]
            if (current == prev + 1) {
                prev = current
            } else {
                segments += if (start == prev) "$start" else "$start to $prev"
                start = current
                prev = current
            }
        }
        segments += if (start == prev) "$start" else "$start to $prev"
        return "samples ${segments.joinToString(", ")}"
    }

    private data class CellEvalCacheKey(val value: String, val isPending: Boolean)

    fun buildGroups(
        column: MetadataColumnDto,
        sampleCount: Int,
        canEdit: Boolean,
        isPendingSync: Boolean = false,
        pendingScope: MetadataPendingColumnScope? = null,
        hasSyncConflict: Boolean,
        rules: MetadataEditorColumnRules,
        ontologyLookup: ((String, List<String>) -> Boolean)? = null
    ): MetadataColumnGroupsSummary {
        val effectiveCount = maxOf(sampleCount, 1)
        val valuesBySample = if (sampleCount > 0) {
            resolvedValues(column, sampleCount)
        } else {
            mapOf(1 to column.value.orEmpty())
        }

        val orderedKeys = mutableListOf<CellEvalCacheKey>()
        val indicesByKey = linkedMapOf<CellEvalCacheKey, MutableList<Int>>()
        var filledCount = 0
        var emptyRequiredCount = 0
        var invalidCount = 0
        var notApplicableCount = 0
        var lockedCount = 0
        var waitingToSyncCount = 0
        var syncConflictCount = 0
        var columnNeedsAttention = hasSyncConflict

        for (sampleIndex in 1..effectiveCount) {
            val value = valuesBySample[sampleIndex].orEmpty()
            val cellPending = pendingScope?.isPending(sampleIndex) ?: isPendingSync
            val key = CellEvalCacheKey(value, cellPending)
            val list = indicesByKey.getOrPut(key) {
                orderedKeys += key
                mutableListOf()
            }
            list += sampleIndex
        }

        val evaluationByKey = mutableMapOf<CellEvalCacheKey, MetadataCellEvaluation>()
        for (key in orderedKeys) {
            val eval = evaluateCell(
                value = key.value,
                mandatory = column.mandatory,
                hidden = column.hidden,
                canEdit = canEdit,
                isPendingSync = key.isPending,
                hasSyncConflict = hasSyncConflict,
                rules = rules,
                ontologyLookup = ontologyLookup
            )
            evaluationByKey[key] = eval
            val count = indicesByKey[key]?.size ?: 0
            if (eval.needsAttention) columnNeedsAttention = true
            when (eval.state) {
                MetadataCellVisualState.FILLED -> filledCount += count
                MetadataCellVisualState.EMPTY_OPTIONAL -> Unit
                MetadataCellVisualState.EMPTY_REQUIRED -> emptyRequiredCount += count
                MetadataCellVisualState.INVALID -> invalidCount += count
                MetadataCellVisualState.NOT_APPLICABLE -> notApplicableCount += count
                MetadataCellVisualState.LOCKED -> lockedCount += count
                MetadataCellVisualState.WAITING_TO_SYNC -> waitingToSyncCount += count
                MetadataCellVisualState.SYNC_CONFLICT -> syncConflictCount += count
            }
        }

        val groups = orderedKeys.mapIndexed { offset, key ->
            val indices = indicesByKey[key].orEmpty()
            val eval = evaluationByKey[key] ?: evaluateCell(
                value = key.value,
                mandatory = column.mandatory,
                hidden = column.hidden,
                canEdit = canEdit,
                isPendingSync = key.isPending,
                hasSyncConflict = hasSyncConflict,
                rules = rules,
                ontologyLookup = ontologyLookup
            )
            MetadataValueGroup(
                id = "${column.id}_${offset}_${indices.firstOrNull() ?: 0}",
                value = key.value,
                sampleIndices = indices,
                rangeLabel = formatSampleRanges(indices),
                state = eval.state,
                validationError = eval.validationError,
                needsAttention = eval.needsAttention
            )
        }

        val isCollapsedUnique = sampleCount > 1 && groups.size == sampleCount
        return MetadataColumnGroupsSummary(
            columnId = column.id,
            groups = groups,
            isCollapsedUniquePerSample = isCollapsedUnique,
            collapsedLabel = "$sampleCount different values",
            filledCount = filledCount,
            emptyRequiredCount = emptyRequiredCount,
            invalidCount = invalidCount,
            notApplicableCount = notApplicableCount,
            lockedCount = lockedCount,
            waitingToSyncCount = waitingToSyncCount,
            syncConflictCount = syncConflictCount,
            needsAttention = columnNeedsAttention
        )
    }

    fun evaluateColumn(
        column: MetadataColumnDto,
        sampleCount: Int,
        canEdit: Boolean,
        isPendingSync: Boolean = false,
        pendingScope: MetadataPendingColumnScope? = null,
        hasSyncConflict: Boolean,
        rules: MetadataEditorColumnRules,
        ontologyLookup: ((String, List<String>) -> Boolean)? = null
    ): Map<Int, MetadataCellEvaluation> {
        if (sampleCount <= 0) return emptyMap()
        val valuesBySample = resolvedValues(column, sampleCount)
        val evaluationByKey = HashMap<CellEvalCacheKey, MetadataCellEvaluation>()
        val result = LinkedHashMap<Int, MetadataCellEvaluation>(sampleCount)
        for (sampleIndex in 1..sampleCount) {
            val value = valuesBySample[sampleIndex].orEmpty()
            val cellPending = pendingScope?.isPending(sampleIndex) ?: isPendingSync
            val key = CellEvalCacheKey(value, cellPending)
            result[sampleIndex] = evaluationByKey.getOrPut(key) {
                evaluateCell(
                    value = value,
                    mandatory = column.mandatory,
                    hidden = column.hidden,
                    canEdit = canEdit,
                    isPendingSync = cellPending,
                    hasSyncConflict = hasSyncConflict,
                    rules = rules,
                    ontologyLookup = ontologyLookup
                )
            }
        }
        return result
    }

    fun sampleLabels(columns: List<MetadataColumnDto>, sampleCount: Int): Map<Int, String> {
        if (sampleCount <= 0) return emptyMap()
        val sourceCol = columns.firstOrNull { it.name.equals("source name", ignoreCase = true) }
        val sourceValues = sourceCol?.let { resolvedValues(it, sampleCount) }.orEmpty()
        val labels = LinkedHashMap<Int, String>(sampleCount)
        for (index in 1..sampleCount) {
            val source = sourceValues[index].orEmpty().trim()
            labels[index] = if (source.isEmpty()) "Sample $index" else "$index · $source"
        }
        return labels
    }
}
