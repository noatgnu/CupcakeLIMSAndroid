package info.proteo.cupcakelims.asynctask.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

data class ValidationIssue(
    val schema: String?,
    val row: Int?,
    val column: String?,
    val value: String?,
    val message: String,
    val code: String?,
    val level: String?,
    val suggestion: String?
) {
    val location: String?
        get() = when {
            row != null && column != null -> "Row $row, $column"
            column != null -> column
            row != null -> "Row $row"
            else -> null
        }

    companion object {
        private val suggestionSplit = Regex("\\n\\s*→\\s*Suggestion:\\s*")
        private val schemaPrefix = Regex("^\\[([a-z0-9][a-z0-9_-]*)]\\s+")
        private val rowColumn = Regex("^\\[Row (\\d+), Column '(.*?)']\\s*")
        private val columnOnly = Regex("^\\[Column '(.*?)']\\s*")
        private val rowOnly = Regex("^\\[Row (\\d+)]\\s*")
        private val valuePart = Regex("^Value: \"(.*?)\"\\s+")
        private val levelPart = Regex("\\s*\\[(ERROR|WARNING|INFO|CRITICAL|DEBUG)]$")
        private val codePart = Regex("\\s*\\(([A-Z][A-Z0-9_]+)\\)$")

        fun parse(raw: String, schema: String? = null): ValidationIssue {
            val pieces = raw.split(suggestionSplit, limit = 2)
            var text = pieces[0].trim()
            val suggestion = pieces.getOrNull(1)?.trim()?.ifEmpty { null }
            var resolvedSchema = schema
            if (resolvedSchema == null) {
                schemaPrefix.find(text)?.let {
                    resolvedSchema = it.groupValues[1]
                    text = text.substring(it.range.last + 1)
                }
            }
            var row: Int? = null
            var column: String? = null
            rowColumn.find(text)?.let {
                row = it.groupValues[1].toIntOrNull()
                column = it.groupValues[2]
                text = text.substring(it.range.last + 1)
            } ?: columnOnly.find(text)?.let {
                column = it.groupValues[1]
                text = text.substring(it.range.last + 1)
            } ?: rowOnly.find(text)?.let {
                row = it.groupValues[1].toIntOrNull()
                text = text.substring(it.range.last + 1)
            }
            var value: String? = null
            valuePart.find(text)?.let {
                value = it.groupValues[1]
                text = text.substring(it.range.last + 1)
            }
            var level: String? = null
            levelPart.find(text)?.let {
                level = it.groupValues[1]
                text = text.substring(0, it.range.first)
            }
            var code: String? = null
            codePart.find(text)?.let {
                code = it.groupValues[1]
                text = text.substring(0, it.range.first)
            }
            return ValidationIssue(
                schema = resolvedSchema,
                row = row,
                column = column,
                value = value,
                message = text.trim().ifEmpty { raw.trim() },
                code = code,
                level = level,
                suggestion = suggestion
            )
        }
    }
}

data class SchemaValidationResult(
    val schemaName: String,
    val success: Boolean,
    val errors: List<ValidationIssue>,
    val warnings: List<ValidationIssue>
)

data class TableValidationReport(
    val success: Boolean,
    val totalSchemas: Int,
    val passedSchemas: Int,
    val failedSchemas: Int,
    val schemas: List<SchemaValidationResult>,
    val generalErrors: List<ValidationIssue>,
    val generalWarnings: List<ValidationIssue>,
    val tableName: String?,
    val timestamp: String?
) {
    val errorCount: Int
        get() = schemas.sumOf { it.errors.size } + generalErrors.size

    val warningCount: Int
        get() = schemas.sumOf { it.warnings.size } + generalWarnings.size

    companion object {
        fun from(result: JsonElement?): TableValidationReport? {
            val obj = result as? JsonObject ?: return null
            val schemas = (obj["schema_results"] as? JsonArray).orEmpty().mapNotNull { element ->
                val entry = element as? JsonObject ?: return@mapNotNull null
                val name = entry.string("schema_name") ?: return@mapNotNull null
                SchemaValidationResult(
                    schemaName = name,
                    success = entry.bool("success") ?: false,
                    errors = entry.strings("errors").map { ValidationIssue.parse(it, name) },
                    warnings = entry.strings("warnings").map { ValidationIssue.parse(it, name) }
                )
            }
            val summary = obj["summary"] as? JsonObject
            val general = if (schemas.isEmpty()) obj.strings("errors").map { ValidationIssue.parse(it) } else emptyList()
            val generalWarnings = if (schemas.isEmpty()) obj.strings("warnings").map { ValidationIssue.parse(it) } else emptyList()
            return TableValidationReport(
                success = obj.bool("success") ?: (schemas.isNotEmpty() && schemas.all { it.success }),
                totalSchemas = summary?.int("total_schemas") ?: schemas.size,
                passedSchemas = summary?.int("passed_schemas") ?: schemas.count { it.success },
                failedSchemas = summary?.int("failed_schemas") ?: schemas.count { !it.success },
                schemas = schemas,
                generalErrors = general,
                generalWarnings = generalWarnings,
                tableName = obj.string("metadata_table_name"),
                timestamp = obj.string("validation_timestamp")
            )
        }

        private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

        private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

        private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

        private fun JsonObject.strings(key: String): List<String> =
            (this[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    }
}
