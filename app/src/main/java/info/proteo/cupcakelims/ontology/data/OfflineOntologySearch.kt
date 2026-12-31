package info.proteo.cupcakelims.ontology.data

import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class OfflineOntologySearch @Inject constructor(
    private val bundleStore: OntologyBundleStore
) {
    suspend fun search(
        text: String,
        enabledTypeKeys: Set<String>,
        matchType: OntologyMatchType,
        limitPerType: Int = 25
    ): List<OntologyBucket> = withContext(Dispatchers.IO) {
        if (text.length < OntologyRegistry.MIN_QUERY_LENGTH) return@withContext emptyList()

        OntologyRegistry.termTypeKeys
            .filter { it in enabledTypeKeys && bundleStore.stateFor(it).isImported }
            .mapNotNull { typeKey ->
                val terms = runCatching { searchOne(typeKey, text, matchType, limitPerType) }
                    .getOrDefault(emptyList())
                if (terms.isEmpty()) null else OntologyBucket(typeKey, terms)
            }
            .sortedBy { OntologyRegistry.displayName(it.typeKey) }
    }

    suspend fun search(
        text: String,
        queries: List<OfflineOntologyQuery>,
        matchType: OntologyMatchType,
        limitPerQuery: Int = 25
    ): Map<OfflineOntologyQuery, List<OntologyTerm>> = withContext(Dispatchers.IO) {
        if (text.length < OntologyRegistry.MIN_QUERY_LENGTH) return@withContext emptyMap()
        queries.distinct()
            .filter { isImported(it.typeKey) }
            .mapNotNull { query ->
                val terms = runCatching { searchOne(query.typeKey, text, matchType, limitPerQuery, query.termType) }
                    .getOrDefault(emptyList())
                if (terms.isEmpty()) null else query to terms
            }
            .toMap()
    }

    fun isImported(typeKey: String): Boolean = bundleStore.stateFor(typeKey).isImported

    private fun searchOne(
        typeKey: String,
        text: String,
        matchType: OntologyMatchType,
        limit: Int,
        termType: String? = null
    ): List<OntologyTerm> {
        val spec = OntologyBundleSchema.columnsFor(typeKey) ?: return emptyList()
        val file = bundleStore.bundleFile(typeKey)
        if (!file.exists()) return emptyList()

        SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            val tableName = resolveTableName(db, typeKey) ?: return emptyList()
            val filterTermType = termType != null && typeKey == "ms_unique_vocabularies"
            val sql = OntologyBundleSchema.buildQuery(tableName, typeKey, limit, filterTermType) ?: return emptyList()
            val pattern = OntologyBundleSchema.likePattern(text, matchType)
            val args = Array(spec.searchColumns.size) { pattern } + listOfNotNull(termType.takeIf { filterTermType })

            db.rawQuery(sql, args).use { cursor ->
                val results = mutableListOf<OntologyTerm>()
                fun column(name: String): String? {
                    val index = cursor.getColumnIndex(name)
                    if (index < 0 || cursor.isNull(index)) return null
                    return cursor.getString(index)?.takeIf { it.isNotBlank() }
                }
                while (cursor.moveToNext()) {
                    val accession = spec.accessionColumn?.let { column(it) }
                    val title = column(spec.titleColumn) ?: accession ?: continue
                    results += OntologyTerm.Simple(
                        id = "$typeKey:${accession ?: title}",
                        typeKey = typeKey,
                        title = title,
                        accession = accession,
                        definition = spec.definitionColumn?.let { column(it) },
                        synonyms = spec.synonymsColumn?.let { column(it) }
                    )
                }
                return results
            }
        }
    }

    private fun resolveTableName(db: SQLiteDatabase, typeKey: String): String? {
        db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'",
            null
        ).use { cursor ->
            val names = mutableListOf<String>()
            while (cursor.moveToNext()) names += cursor.getString(0)
            return names.firstOrNull { it == typeKey } ?: names.firstOrNull()
        }
    }
}
