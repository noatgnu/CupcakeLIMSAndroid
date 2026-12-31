package info.proteo.cupcakelims.metadata.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.util.UUID
import kotlin.math.abs

@Serializable
data class LocalSdrfBundledTemplateColumn(
    val name: String,
    val displayName: String? = null,
    val type: String,
    val columnPosition: Int = 0,
    val mandatory: Boolean = false,
    val ontologyType: String? = null,
    val ontologyOptions: List<String>? = null,
    val possibleDefaultValues: List<String>? = null,
    val validatorsJSON: String? = null,
    val inputType: String? = null,
    val units: String? = null,
    val defaultValue: String? = null
)

@Serializable
data class LocalSdrfBundledTemplate(
    val id: String,
    val name: String,
    val schemaNames: List<String> = emptyList(),
    val description: String = "",
    val columns: List<LocalSdrfBundledTemplateColumn> = emptyList()
)

@Serializable
data class LocalSdrfBundledCatalog(
    val version: Int = 1,
    val templates: List<LocalSdrfBundledTemplate> = emptyList()
)

object LocalSdrfTemplateCatalog {
    private val json = Json { ignoreUnknownKeys = true }

    fun loadFromJson(rawJson: String): List<LocalSdrfBundledTemplate> =
        runCatching { json.decodeFromString<LocalSdrfBundledCatalog>(rawJson).templates }
            .getOrDefault(emptyList())

    fun loadFromAssets(context: Context): List<LocalSdrfBundledTemplate> =
        runCatching {
            context.assets.open("sdrf_bundled_templates.json").bufferedReader().use { it.readText() }
        }.map(::loadFromJson).getOrDefault(emptyList())

    fun matchingTemplate(
        schemaHint: String?,
        templates: List<LocalSdrfBundledTemplate>
    ): LocalSdrfBundledTemplate? {
        val hint = schemaHint?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        templates.firstOrNull { tpl -> tpl.id.lowercase() == hint || tpl.name.lowercase() == hint }?.let { return it }
        val tokens = hint.replace("nt=", "")
            .split(',', ';', ' ')
            .filter { it.isNotEmpty() && !it.startsWith("vv=") && !versionToken.matches(it) }
            .toSet()
        if (tokens.isNotEmpty()) {
            val best = templates.mapNotNull { tpl ->
                val schemaSet = tpl.schemaNames.map { it.lowercase() }.toSet()
                val overlap = schemaSet.intersect(tokens).size
                if (overlap == 0) {
                    null
                } else {
                    val exactBonus = if (schemaSet == tokens) 100 else 0
                    tpl to exactBonus + overlap * 10 - abs(schemaSet.size - tokens.size)
                }
            }.maxByOrNull { it.second }?.first
            if (best != null) return best
        }
        return templates.firstOrNull { it.id == "ms-proteomics" }
    }

    private val versionToken = Regex("^v?\\d+(\\.\\d+)*$")
}

@Serializable
data class LocalSdrfColumn(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val displayName: String? = null,
    val type: String = "characteristics",
    val columnPosition: Int = 0,
    val value: String? = null,
    val notApplicable: Boolean = false,
    val notAvailable: Boolean = false,
    val mandatory: Boolean = false,
    val readonly: Boolean = false,
    val hidden: Boolean = false,
    val ontologyType: String? = null,
    val ontologyOptions: List<String> = emptyList(),
    val possibleDefaultValues: List<String> = emptyList(),
    val validatorsJSON: String? = null,
    val inputType: String? = null,
    val units: List<String> = emptyList(),
    val customValidationRulesJSON: String? = null,
    val modifiers: List<MetadataColumnModifierDto> = emptyList()
) {
    val rules: MetadataEditorColumnRules
        get() = MetadataEditorColumnRules.from(asDtoColumn(syntheticId = 0L))

    fun resolvedValues(sampleCount: Int): Map<Int, String> =
        asEditableColumn().resolvedValues(sampleCount)

    fun asEditableColumn(): MetadataEditableColumn =
        MetadataEditableColumn(
            id = id,
            name = name,
            displayName = displayName,
            type = type,
            value = value,
            notApplicable = notApplicable,
            notAvailable = notAvailable,
            modifiers = modifiers.map { MetadataEditableModifier(it.samples, it.value) },
            mandatory = mandatory,
            canEdit = !readonly && !hidden,
            rules = rules
        )

    fun asDtoColumn(syntheticId: Long): MetadataColumnDto {
        val validatorObjects: List<JsonObject>? = validatorsJSON?.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching {
                sdrfJson.parseToJsonElement(raw).jsonArray.mapNotNull { it as? JsonObject }
            }.getOrNull()
        }
        val customRulesObj: JsonObject? = customValidationRulesJSON?.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { sdrfJson.parseToJsonElement(raw).jsonObject }.getOrNull()
        }
        return MetadataColumnDto(
            id = syntheticId,
            name = name,
            displayName = displayName,
            type = type,
            columnPosition = columnPosition,
            value = value,
            notApplicable = notApplicable,
            notAvailable = notAvailable,
            mandatory = mandatory,
            hidden = hidden,
            readonly = readonly,
            staffOnly = false,
            ontologyType = ontologyType,
            ontologyOptions = ontologyOptions.ifEmpty { null },
            possibleDefaultValues = possibleDefaultValues.ifEmpty { null }?.map { JsonPrimitive(it) },
            validators = validatorObjects,
            inputType = inputType,
            units = units.ifEmpty { null },
            customValidationRules = customRulesObj,
            modifiers = modifiers,
            updatedAt = null
        )
    }

    companion object {
        private val sdrfJson = Json { ignoreUnknownKeys = true }
    }
}

@Serializable
sealed interface LocalSdrfAttachmentState {
    val isWaitingToAttach: Boolean get() = this is WaitingToAttach
    val attachedJobClientId: String?
        get() = when (this) {
            is Detached -> null
            is WaitingToAttach -> jobClientId
            is Attached -> jobClientId
        }
    val shortStatusText: String
        get() = when (this) {
            is Detached -> "Local file"
            is WaitingToAttach -> "Waiting to attach to $jobName"
            is Attached -> "Attached to $jobName"
        }
    val badgeText: String?
        get() = when (this) {
            is Detached -> null
            is WaitingToAttach -> "Waiting to attach to $jobName"
            is Attached -> "Attached to $jobName"
        }

    @Serializable
    data object Detached : LocalSdrfAttachmentState

    @Serializable
    data class WaitingToAttach(
        val jobClientId: String,
        val jobName: String,
        val outboxEntryId: String
    ) : LocalSdrfAttachmentState

    @Serializable
    data class Attached(
        val jobClientId: String,
        val jobName: String,
        val jobServerId: Long,
        val metadataTableServerId: Long
    ) : LocalSdrfAttachmentState
}

@Serializable
data class LocalSdrfDocument(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val templateName: String? = null,
    val sampleCount: Int,
    val columns: List<LocalSdrfColumn>,
    val attachmentState: LocalSdrfAttachmentState = LocalSdrfAttachmentState.Detached,
    val localVersion: Int = 1,
    val externalUriString: String? = null,
    val externalDisplayName: String? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val updatedAtEpochMs: Long = System.currentTimeMillis()
) {
    val suggestedFileName: String
        get() {
            val trimmed = name.trim()
            val base = trimmed.ifEmpty { "metadata" }
            val lower = base.lowercase()
            return if (lower.endsWith(".sdrf.tsv") || lower.endsWith(".tsv")) base else "$base.sdrf.tsv"
        }

    fun resizingSamples(newCount: Int): LocalSdrfDocument {
        val target = newCount.coerceAtLeast(1)
        if (target <= sampleCount) return copy(sampleCount = target)
        val oldCount = sampleCount
        val resizedColumns = columns.map { column ->
            val prefix = when (column.name.lowercase()) {
                "source name" -> "sample"
                "assay name" -> "run"
                else -> return@map column
            }
            val used = column.resolvedValues(oldCount).values.map { it.lowercase() }.toMutableSet()
            var number = oldCount
            val changes = ((oldCount + 1)..target).map { sampleIndex ->
                number = maxOf(number + 1, sampleIndex)
                while ("$prefix $number" in used) number += 1
                used += "$prefix $number"
                MetadataSampleCellChange(sampleIndex, "$prefix $number")
            }
            val merged = MetadataSpreadsheetEngine.applyChangesToModifiers(
                column.modifiers.map { MetadataEditableModifier(it.samples, it.value) },
                changes
            )
            column.copy(modifiers = merged.map { MetadataColumnModifierDto(it.samples, it.value) })
        }
        return copy(sampleCount = target, columns = resizedColumns)
    }

    val requiredEmptyCellCount: Int
        get() {
            if (sampleCount <= 0) return 0
            var empty = 0
            for (col in columns) {
                if (!col.mandatory) continue
                val resolved = col.resolvedValues(sampleCount)
                for (idx in 1..sampleCount) {
                    if (resolved[idx].orEmpty().trim().isEmpty()) {
                        empty += 1
                    }
                }
            }
            return empty
        }
}

data class LocalSdrfColumnDiff(
    val columnIndex: Int,
    val columnName: String,
    val changes: List<MetadataSampleCellChange>,
    val occurrence: Int = 1
)

object LocalSdrfTsvCodec {
    fun inferColumnType(header: String): String {
        val lower = header.trim().lowercase()
        return when {
            lower.startsWith("characteristics[") -> "characteristics"
            lower.startsWith("comment[") -> "comment"
            lower.startsWith("factor value[") -> "factor value"
            else -> "special"
        }
    }

    fun inferDisplayName(header: String): String {
        val trimmed = header.trim()
        val open = trimmed.indexOf('[')
        if (open >= 0 && trimmed.endsWith("]")) {
            val inner = trimmed.substring(open + 1, trimmed.length - 1)
            if (inner.isNotEmpty()) return inner
        }
        return trimmed
    }

    fun parse(
        tsv: String,
        name: String,
        templateName: String? = null,
        templates: List<LocalSdrfBundledTemplate> = emptyList()
    ): LocalSdrfDocument {
        val cleaned = if (tsv.startsWith("\uFEFF")) tsv.substring(1) else tsv
        val matrix = parseRawMatrix(cleaned)
        val headerRow = matrix.firstOrNull()
        if (headerRow.isNullOrEmpty()) {
            return LocalSdrfDocument(name = name, templateName = templateName, sampleCount = 0, columns = emptyList())
        }
        val dataRows = matrix.drop(1).filter { row -> row.any { it.trim().isNotEmpty() } }
        val sampleCount = dataRows.size

        var detectedTemplateHint = templateName
        if (detectedTemplateHint == null) {
            val tplColIdx = headerRow.indexOfFirst { it.trim().equals("comment[sdrf template]", ignoreCase = true) }
            if (tplColIdx >= 0) {
                for (row in dataRows) {
                    val candidate = row.getOrNull(tplColIdx)?.trim().orEmpty()
                    if (candidate.isNotEmpty()) {
                        detectedTemplateHint = candidate
                        break
                    }
                }
            }
        }

        val matchedTemplate = LocalSdrfTemplateCatalog.matchingTemplate(detectedTemplateHint, templates)
        val templateRulesByName = linkedMapOf<String, LocalSdrfBundledTemplateColumn>()
        matchedTemplate?.columns?.forEach { tplCol ->
            templateRulesByName.putIfAbsent(tplCol.name.lowercase(), tplCol)
        }

        val columns = headerRow.mapIndexed { colIdx, rawHeader ->
            val header = rawHeader.trim()
            val valuesBySample = HashMap<Int, String>(sampleCount)
            val frequency = linkedMapOf<String, Int>()

            dataRows.forEachIndexed { rowOffset, row ->
                val sampleIndex = rowOffset + 1
                val value = row.getOrNull(colIdx).orEmpty()
                valuesBySample[sampleIndex] = value
                frequency[value] = (frequency[value] ?: 0) + 1
            }

            var dominantValue = ""
            var bestCount = -1
            for ((value, count) in frequency) {
                if (count > bestCount) {
                    bestCount = count
                    dominantValue = value
                }
            }

            var notApplicable = false
            var notAvailable = false
            var storedDefault: String? = dominantValue.ifEmpty { null }
            var modifiers: List<MetadataColumnModifierDto> = emptyList()

            if (sampleCount > 0) {
                val allSame = frequency.size == 1
                if (allSame && dominantValue.equals("not applicable", ignoreCase = true)) {
                    notApplicable = true
                    storedDefault = null
                } else if (allSame && dominantValue.equals("not available", ignoreCase = true)) {
                    notAvailable = true
                    storedDefault = null
                } else {
                    val nonDefaultChanges = mutableListOf<MetadataSampleCellChange>()
                    for (sampleIndex in 1..sampleCount) {
                        val value = valuesBySample[sampleIndex].orEmpty()
                        if (value != dominantValue) {
                            nonDefaultChanges += MetadataSampleCellChange(sampleIndex, value)
                        }
                    }
                    modifiers = MetadataSpreadsheetEngine
                        .applyChangesToModifiers(emptyList(), nonDefaultChanges)
                        .map { MetadataColumnModifierDto(it.samples, it.value) }
                }
            }

            val tplRule = templateRulesByName[header.lowercase()]
            val unitList = tplRule?.units
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()

            LocalSdrfColumn(
                name = header,
                displayName = tplRule?.displayName ?: inferDisplayName(header),
                type = tplRule?.type ?: inferColumnType(header),
                columnPosition = colIdx,
                value = storedDefault,
                notApplicable = notApplicable,
                notAvailable = notAvailable,
                mandatory = tplRule?.mandatory ?: false,
                readonly = false,
                hidden = false,
                ontologyType = tplRule?.ontologyType,
                ontologyOptions = tplRule?.ontologyOptions.orEmpty(),
                possibleDefaultValues = tplRule?.possibleDefaultValues.orEmpty(),
                validatorsJSON = tplRule?.validatorsJSON,
                inputType = tplRule?.inputType,
                units = unitList,
                modifiers = modifiers
            )
        }

        return LocalSdrfDocument(
            name = name,
            templateName = matchedTemplate?.name ?: detectedTemplateHint,
            sampleCount = sampleCount,
            columns = columns
        )
    }

    fun write(document: LocalSdrfDocument, annotationTool: String? = null): String {
        val ordered = document.columns.sortedBy { it.columnPosition }
        if (ordered.isEmpty()) return ""
        var rows: List<List<String>> = buildList(document.sampleCount + 1) {
            add(ordered.map { it.name })
            if (document.sampleCount > 0) {
                val resolvedColumns = ordered.map { it.resolvedValues(document.sampleCount) }
                for (sampleIdx in 1..document.sampleCount) {
                    add(resolvedColumns.map { it[sampleIdx].orEmpty() })
                }
            }
        }
        if (annotationTool != null) rows = SdrfAnnotationTool.applied(annotationTool, rows)
        return rows.joinToString("\n") { row -> row.joinToString("\t") { escapeField(it) } } + "\n"
    }

    fun createFromTemplate(
        template: LocalSdrfBundledTemplate,
        name: String,
        sampleCount: Int
    ): LocalSdrfDocument {
        val clampedSamples = sampleCount.coerceAtLeast(1)
        val columns = template.columns.mapIndexed { idx, tplCol ->
            val unitList = tplCol.units
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()
            var defaultValue = tplCol.defaultValue
            var modifiers: List<MetadataColumnModifierDto> = emptyList()
            if (tplCol.name.equals("source name", ignoreCase = true)) {
                defaultValue = "sample 1"
                if (clampedSamples > 1) {
                    val changes = (2..clampedSamples).map { MetadataSampleCellChange(it, "sample $it") }
                    modifiers = MetadataSpreadsheetEngine
                        .applyChangesToModifiers(emptyList(), changes)
                        .map { MetadataColumnModifierDto(it.samples, it.value) }
                }
            } else if (tplCol.name.equals("assay name", ignoreCase = true)) {
                defaultValue = "run 1"
                if (clampedSamples > 1) {
                    val changes = (2..clampedSamples).map { MetadataSampleCellChange(it, "run $it") }
                    modifiers = MetadataSpreadsheetEngine
                        .applyChangesToModifiers(emptyList(), changes)
                        .map { MetadataColumnModifierDto(it.samples, it.value) }
                }
            }
            LocalSdrfColumn(
                name = tplCol.name,
                displayName = tplCol.displayName ?: inferDisplayName(tplCol.name),
                type = tplCol.type,
                columnPosition = idx,
                value = defaultValue,
                notApplicable = false,
                notAvailable = false,
                mandatory = tplCol.mandatory,
                readonly = false,
                hidden = false,
                ontologyType = tplCol.ontologyType,
                ontologyOptions = tplCol.ontologyOptions.orEmpty(),
                possibleDefaultValues = tplCol.possibleDefaultValues.orEmpty(),
                validatorsJSON = tplCol.validatorsJSON,
                inputType = tplCol.inputType,
                units = unitList,
                modifiers = modifiers
            )
        }
        return LocalSdrfDocument(
            name = name,
            templateName = template.name,
            sampleCount = clampedSamples,
            columns = columns
        )
    }

    fun canCarryOverAsValueChanges(
        uploadedTsv: String,
        currentDocument: LocalSdrfDocument
    ): Boolean {
        val uploaded = parse(uploadedTsv, currentDocument.name)
        if (uploaded.sampleCount != currentDocument.sampleCount) return false
        if (uploaded.columns.size != currentDocument.columns.size) return false
        val uploadedNames = uploaded.columns.sortedBy { it.columnPosition }.map { it.name.lowercase() }
        val currentNames = currentDocument.columns.sortedBy { it.columnPosition }.map { it.name.lowercase() }
        return uploadedNames == currentNames
    }

    fun diffChanges(
        uploadedTsv: String,
        currentDocument: LocalSdrfDocument
    ): List<LocalSdrfColumnDiff> {
        val uploaded = parse(uploadedTsv, currentDocument.name)
        val uploadedCols = uploaded.columns.sortedBy { it.columnPosition }
        val currentCols = currentDocument.columns.sortedBy { it.columnPosition }
        val sampleCount = minOf(uploaded.sampleCount, currentDocument.sampleCount)
        if (sampleCount <= 0) return emptyList()

        val diffs = mutableListOf<LocalSdrfColumnDiff>()
        val count = minOf(uploadedCols.size, currentCols.size)
        val nameCounts = mutableMapOf<String, Int>()
        for (idx in 0 until count) {
            val oldCol = uploadedCols[idx]
            val newCol = currentCols[idx]
            val occurrence = (nameCounts[newCol.name.lowercase()] ?: 0) + 1
            nameCounts[newCol.name.lowercase()] = occurrence
            if (!oldCol.name.equals(newCol.name, ignoreCase = true)) continue
            val oldVals = oldCol.resolvedValues(sampleCount)
            val newVals = newCol.resolvedValues(sampleCount)
            val changes = mutableListOf<MetadataSampleCellChange>()
            for (sampleIdx in 1..sampleCount) {
                val oldVal = oldVals[sampleIdx].orEmpty()
                val newVal = newVals[sampleIdx].orEmpty()
                if (oldVal != newVal) {
                    changes += MetadataSampleCellChange(sampleIdx, newVal)
                }
            }
            if (changes.isNotEmpty()) {
                diffs += LocalSdrfColumnDiff(idx, newCol.name, changes, occurrence)
            }
        }
        return diffs
    }

    fun submitterColumn(diff: LocalSdrfColumnDiff, serverColumns: List<MetadataColumnDto>): MetadataColumnDto? =
        serverColumns
            .filter { !it.staffOnly && it.name.equals(diff.columnName, ignoreCase = true) }
            .sortedBy { it.columnPosition }
            .getOrNull(diff.occurrence - 1)

    private fun parseRawMatrix(text: String): List<List<String>> {
        val normalized = text.replace("\r\n", "\n").replace("\r", "\n")
        if (normalized.isEmpty()) return emptyList()
        val rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < normalized.length) {
            val ch = normalized[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < normalized.length && normalized[i + 1] == '"') {
                        field.append('"')
                        i += 1
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when {
                    ch == '"' && field.isEmpty() -> inQuotes = true
                    ch == '\t' -> {
                        currentRow += field.toString()
                        field.setLength(0)
                    }
                    ch == '\n' -> {
                        currentRow += field.toString()
                        rows += currentRow
                        currentRow = mutableListOf()
                        field.setLength(0)
                    }
                    else -> field.append(ch)
                }
            }
            i += 1
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow += field.toString()
            rows += currentRow
        }
        return rows
    }

    private fun escapeField(value: String): String =
        if ('\t' in value || '\n' in value || '\r' in value || '"' in value) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
}
