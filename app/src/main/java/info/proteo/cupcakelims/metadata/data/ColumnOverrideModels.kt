package info.proteo.cupcakelims.metadata.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

val columnOverrideJson = Json { ignoreUnknownKeys = true; explicitNulls = false }

@Serializable
data class ColumnOverrideFileHeader(val fileColIndex: Int, val header: String)

@Serializable
data class ColumnOverrideTableColumn(val columnId: Long, val columnName: String, val columnPosition: Int = 0)

@Serializable
data class ColumnOverrideMappingEntry(val fileColIndex: Int, val columnId: Long? = null)

@Serializable
data class ColumnOverrideSuggestion(
    val fileHeaders: List<ColumnOverrideFileHeader> = emptyList(),
    val tableColumns: List<ColumnOverrideTableColumn> = emptyList(),
    val suggestedMapping: List<ColumnOverrideMappingEntry> = emptyList(),
    val fileRowCount: Int = 0,
    val tableSampleCount: Int = 0
)

@Serializable
data class ColumnOverrideModifier(val samples: String = "", val value: String = "")

@Serializable
data class ColumnOverrideMatchedColumn(
    val columnId: Long,
    val columnName: String,
    val fileHeader: String = "",
    val fileColIndex: Int = 0,
    val currentValue: String? = null,
    val newValue: String? = null,
    val currentModifiers: List<ColumnOverrideModifier> = emptyList(),
    val newModifiers: List<ColumnOverrideModifier> = emptyList(),
    val rowsChanged: Int = 0
)

@Serializable
data class ColumnOverrideNewColumn(
    val fileHeader: String,
    val fileColIndex: Int = 0,
    val columnType: String = "",
    val newValue: String? = null,
    val warning: String = ""
)

@Serializable
data class ColumnOverridePreview(
    val columnsMatched: List<ColumnOverrideMatchedColumn> = emptyList(),
    val columnsToAdd: List<ColumnOverrideNewColumn> = emptyList(),
    val warnings: List<String> = emptyList(),
    val sampleCountMismatch: Boolean = false,
    val fileRowCount: Int = 0
) {
    val changesAnything: Boolean
        get() = columnsMatched.isNotEmpty() || columnsToAdd.isNotEmpty()
}

@Serializable
data class ColumnOverrideCommitResult(
    val message: String = "",
    val columnsUpdated: Int = 0,
    val columnsAdded: Int = 0,
    val warnings: List<String> = emptyList()
)

enum class ColumnOverrideAlgorithm(val wireValue: String, val label: String) {
    Name("name", "Match by column name"),
    Position("position", "Match by position"),
    None("none", "Map nothing (choose each column)")
}

sealed interface ColumnOverrideChoice {
    data class Existing(val columnId: Long) : ColumnOverrideChoice
    data object CreateNew : ColumnOverrideChoice
    data object Ignore : ColumnOverrideChoice
}

data class ColumnOverrideOptions(
    val updateValue: Boolean = true,
    val updateModifiers: Boolean = true,
    val normalizeOntology: Boolean = true
)

data class ColumnOverrideMapping(
    val headers: List<ColumnOverrideFileHeader>,
    val tableColumns: List<ColumnOverrideTableColumn>,
    val choices: Map<Int, ColumnOverrideChoice>
) {
    val mappedCount: Int
        get() = choices.values.count { it !is ColumnOverrideChoice.Ignore }

    val newColumnCount: Int
        get() = choices.values.count { it is ColumnOverrideChoice.CreateNew }

    fun choiceFor(fileColIndex: Int): ColumnOverrideChoice = choices[fileColIndex] ?: ColumnOverrideChoice.Ignore

    fun with(fileColIndex: Int, choice: ColumnOverrideChoice): ColumnOverrideMapping {
        val cleared = if (choice is ColumnOverrideChoice.Existing) {
            choices.mapValues { (index, existing) ->
                if (index != fileColIndex && existing == choice) ColumnOverrideChoice.Ignore else existing
            }
        } else {
            choices
        }
        return copy(choices = cleared + (fileColIndex to choice))
    }

    fun label(choice: ColumnOverrideChoice): String = when (choice) {
        is ColumnOverrideChoice.Existing -> tableColumns.firstOrNull { it.columnId == choice.columnId }?.columnName ?: "Column ${choice.columnId}"
        ColumnOverrideChoice.CreateNew -> "Create new column"
        ColumnOverrideChoice.Ignore -> "Ignore"
    }

    fun toWire(): String = JsonArray(
        headers.mapNotNull { header ->
            when (val choice = choiceFor(header.fileColIndex)) {
                ColumnOverrideChoice.Ignore -> null
                ColumnOverrideChoice.CreateNew -> JsonObject(mapOf("fileColIndex" to JsonPrimitive(header.fileColIndex), "columnId" to JsonNull))
                is ColumnOverrideChoice.Existing -> JsonObject(
                    mapOf("fileColIndex" to JsonPrimitive(header.fileColIndex), "columnId" to JsonPrimitive(choice.columnId))
                )
            }
        }
    ).toString()

    companion object {
        fun from(suggestion: ColumnOverrideSuggestion): ColumnOverrideMapping {
            val known = suggestion.tableColumns.map { it.columnId }.toSet()
            val choices = suggestion.fileHeaders.associate { header ->
                val entry = suggestion.suggestedMapping.firstOrNull { it.fileColIndex == header.fileColIndex }
                header.fileColIndex to when {
                    entry == null -> ColumnOverrideChoice.Ignore
                    entry.columnId == null -> ColumnOverrideChoice.CreateNew
                    entry.columnId in known -> ColumnOverrideChoice.Existing(entry.columnId)
                    else -> ColumnOverrideChoice.Ignore
                }
            }
            return ColumnOverrideMapping(suggestion.fileHeaders, suggestion.tableColumns, choices)
        }
    }
}

@Serializable
data class ServerSchemaDto(
    val id: Long,
    val name: String,
    val displayName: String? = null,
    val usableAlone: Boolean = true,
    val layer: String? = null
)

@Serializable
data class ReorderBySchemaRequest(val schemaIds: List<Long>)

@Serializable
data class ReorderBySchemaResponse(val taskId: String? = null, val message: String? = null)
