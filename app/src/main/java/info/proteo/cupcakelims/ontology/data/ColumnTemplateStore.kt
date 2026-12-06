package info.proteo.cupcakelims.ontology.data

import android.database.sqlite.SQLiteDatabase
import info.proteo.cupcakelims.metadata.data.MetadataColumnTemplateDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

const val COLUMN_TEMPLATE_TYPE_KEY = "system"

@Singleton
class ColumnTemplateStore @Inject constructor(
    private val bundleStore: OntologyBundleStore
) {
    fun isAvailable(): Boolean = bundleStore.stateFor(COLUMN_TEMPLATE_TYPE_KEY).isImported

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
