package info.proteo.cupcakelims.ontology.data

import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class SdrfSchema(
    val name: String,
    val displayName: String?,
    val description: String? = null,
    val version: String? = null
) {
    val label: String get() = displayName?.takeIf { it.isNotBlank() } ?: name
}

const val SDRF_SCHEMA_TYPE_KEY = "sdrf"

@Singleton
class SdrfSchemaStore @Inject constructor(
    private val bundleStore: OntologyBundleStore
) {
    fun isAvailable(): Boolean = bundleStore.stateFor(SDRF_SCHEMA_TYPE_KEY).isImported

    suspend fun schemas(): List<SdrfSchema> = withContext(Dispatchers.IO) {
        val file = bundleStore.bundleFile(SDRF_SCHEMA_TYPE_KEY)
        if (!file.exists()) return@withContext emptyList()

        runCatching {
            SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                val table = resolveTableName(db) ?: return@use emptyList()
                db.rawQuery(
                    "SELECT name, display_name, description, version FROM \"$table\" ORDER BY name",
                    null
                ).use { cursor ->
                    val rows = mutableListOf<SdrfSchema>()
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(0) ?: continue
                        rows += SdrfSchema(
                            name = name,
                            displayName = cursor.getString(1),
                            description = cursor.getString(2),
                            version = cursor.getString(3)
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
            return names.firstOrNull { it == "schema" } ?: names.firstOrNull()
        }
    }
}
