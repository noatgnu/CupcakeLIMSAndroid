package info.proteo.cupcakelims.ontology.data

import android.database.sqlite.SQLiteDatabase
import info.proteo.cupcakelims.metadata.data.MetadataColumnTemplateDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

const val COLUMN_TEMPLATE_TYPE_KEY = "system"

data class OfflineColumnTemplateRule(
    val columnName: String,
    val ontologyType: String? = null,
    val ontologyOptionsJson: String? = null,
    val inputType: String? = null,
    val unitsJson: String? = null,
    val possibleDefaultValuesJson: String? = null,
    val validatorsJson: String? = null,
    val customValidationRulesJson: String? = null
)

@Singleton
class ColumnTemplateStore @Inject constructor(
    private val bundleStore: OntologyBundleStore
) {
    fun isAvailable(): Boolean = bundleStore.stateFor(COLUMN_TEMPLATE_TYPE_KEY).isImported

    suspend fun rulesByColumnName(columnNames: Collection<String>): Map<String, OfflineColumnTemplateRule> =
        withContext(Dispatchers.IO) {
            val file = bundleStore.bundleFile(COLUMN_TEMPLATE_TYPE_KEY)
            if (!file.exists() || columnNames.isEmpty()) return@withContext emptyMap()
            val normalizedTargets = columnNames.map { it.lowercase() }.toSet()
            runCatching {
                SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                    val table = resolveTableName(db) ?: return@use emptyMap()
                    val availableColumns = tableColumns(db, table)
                    if ("column_name" !in availableColumns) return@use emptyMap()
                    val wanted = listOf(
                        "column_name",
                        "ontology_type",
                        "ontology_options",
                        "input_type",
                        "units",
                        "possible_default_values",
                        "validators",
                        "custom_validation_rules"
                    )
                    val selectExpr = wanted.joinToString(", ") { col ->
                        if (col in availableColumns) "\"$col\"" else "NULL AS \"$col\""
                    }
                    val result = mutableMapOf<String, OfflineColumnTemplateRule>()
                    db.rawQuery("SELECT $selectExpr FROM \"$table\"", null).use { cursor ->
                        while (cursor.moveToNext()) {
                            val name = cursor.getString(0) ?: continue
                            val key = name.lowercase()
                            if (key !in normalizedTargets || key in result) continue
                            result[key] = OfflineColumnTemplateRule(
                                columnName = name,
                                ontologyType = cursor.getString(1),
                                ontologyOptionsJson = cursor.getString(2),
                                inputType = cursor.getString(3),
                                unitsJson = cursor.getString(4),
                                possibleDefaultValuesJson = cursor.getString(5),
                                validatorsJson = cursor.getString(6),
                                customValidationRulesJson = cursor.getString(7)
                            )
                        }
                    }
                    result
                }
            }.getOrDefault(emptyMap())
        }

    suspend fun search(query: String, limit: Int = 25): List<MetadataColumnTemplateDto> =
        withContext(Dispatchers.IO) {
            val file = bundleStore.bundleFile(COLUMN_TEMPLATE_TYPE_KEY)
            if (!file.exists() || query.isBlank()) return@withContext emptyList()

            runCatching {
                SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                    val table = resolveTableName(db) ?: return@use emptyList()
                    val pattern = OntologyBundleSchema.likePattern(query, OntologyMatchType.CONTAINS)
                    db.rawQuery(
                        """SELECT id, name, description, column_name, column_type, default_value,
                                  ontology_type, source_schema
                           FROM "$table"
                           WHERE "name" LIKE ? ESCAPE '\' OR "column_name" LIKE ? ESCAPE '\'
                           ORDER BY column_name LIMIT $limit""",
                        arrayOf(pattern, pattern)
                    ).use { cursor ->
                        val rows = mutableListOf<MetadataColumnTemplateDto>()
                        while (cursor.moveToNext()) {
                            val columnName = cursor.getString(3) ?: continue
                            val columnType = cursor.getString(4) ?: continue
                            rows += MetadataColumnTemplateDto(
                                id = cursor.getLong(0),
                                name = cursor.getString(1) ?: columnName,
                                description = cursor.getString(2),
                                columnName = columnName,
                                columnType = columnType,
                                defaultValue = cursor.getString(5),
                                ontologyType = cursor.getString(6),
                                sourceSchema = cursor.getString(7)
                            )
                        }
                        rows
                    }
                }
            }.getOrDefault(emptyList())
        }

    private fun tableColumns(db: SQLiteDatabase, table: String): Set<String> {
        val cols = mutableSetOf<String>()
        db.rawQuery("PRAGMA table_info(\"$table\")", null).use { cursor ->
            while (cursor.moveToNext()) {
                cursor.getString(1)?.let { cols += it }
            }
        }
        return cols
    }

    private fun resolveTableName(db: SQLiteDatabase): String? {
        db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'",
            null
        ).use { cursor ->
            val names = mutableListOf<String>()
            while (cursor.moveToNext()) names += cursor.getString(0)
            return names.firstOrNull { it == "column_template" } ?: names.firstOrNull()
        }
    }
}
