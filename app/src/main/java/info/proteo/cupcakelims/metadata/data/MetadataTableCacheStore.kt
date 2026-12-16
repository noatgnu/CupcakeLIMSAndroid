package info.proteo.cupcakelims.metadata.data

import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MetadataTableCacheStore @Inject constructor(
    private val databaseProvider: CupcakeDatabaseProvider
) {
    private val json = Json { ignoreUnknownKeys = true }

    private fun dao(instanceId: String?) = databaseProvider.databaseFor(instanceId).cachedMetadataTableDao()

    suspend fun saveTable(instanceId: String?, cacheKey: String, table: MetadataTableDto) {
        val existing = loadTable(instanceId, cacheKey)
        val pendingLocalColumns = existing?.columns?.filter { it.id < 0 }.orEmpty()
        val merged = if (pendingLocalColumns.isEmpty()) {
            table
        } else {
            table.copy(columns = table.columns + pendingLocalColumns)
        }
        dao(instanceId).upsert(
            CachedMetadataTableEntity(
                cacheKey = cacheKey,
                tableId = merged.id,
                payloadJson = json.encodeToString(merged)
            )
        )
    }

    suspend fun replaceTable(instanceId: String?, cacheKey: String, table: MetadataTableDto) {
        dao(instanceId).upsert(
            CachedMetadataTableEntity(
                cacheKey = cacheKey,
                tableId = table.id,
                payloadJson = json.encodeToString(table)
            )
        )
    }

    suspend fun allTables(instanceId: String?): List<MetadataTableDto> =
        dao(instanceId).getAll().mapNotNull { runCatching { json.decodeFromString<MetadataTableDto>(it.payloadJson) }.getOrNull() }

    suspend fun loadTable(instanceId: String?, cacheKey: String): MetadataTableDto? {
        val entity = dao(instanceId).getByKey(cacheKey) ?: return null
        return runCatching { json.decodeFromString<MetadataTableDto>(entity.payloadJson) }.getOrNull()
    }

    suspend fun applyLocalColumnValueUpdate(instanceId: String?, cacheKey: String?, columnId: Long, value: String) {
        val tableDao = dao(instanceId)
        val targets = if (cacheKey != null) {
            listOfNotNull(tableDao.getByKey(cacheKey))
        } else {
            tableDao.getAll()
        }
        for (entity in targets) {
            val table = runCatching { json.decodeFromString<MetadataTableDto>(entity.payloadJson) }.getOrNull() ?: continue
            if (table.columns.none { it.id == columnId }) continue
            val updated = table.copy(
                columns = table.columns.map { col ->
                    if (col.id == columnId) col.copy(value = value) else col
                }
            )
            tableDao.upsert(entity.copy(payloadJson = json.encodeToString(updated)))
        }
    }

    suspend fun applyLocalAddColumn(
        instanceId: String?,
        cacheKey: String,
        tableId: Long,
        name: String,
        type: String,
        value: String?,
        ontologyType: String?
    ): MetadataColumnDto {
        val tableDao = dao(instanceId)
        val allTables = tableDao.getAll().mapNotNull {
            runCatching { json.decodeFromString<MetadataTableDto>(it.payloadJson) }.getOrNull()
        }
        val minId = allTables.flatMap { it.columns }.minOfOrNull { it.id } ?: 0L
        val tempId = minOf(minId, 0L) - 1L
        val existingTable = loadTable(instanceId, cacheKey) ?: MetadataTableDto(id = tableId, canEdit = true)
        val nextPosition = (existingTable.columns.maxOfOrNull { it.columnPosition } ?: -1) + 1
        val localColumn = MetadataColumnDto(
            id = tempId,
            name = name,
            displayName = name,
            type = type,
            columnPosition = nextPosition,
            value = value,
            ontologyType = ontologyType
        )
        val updated = existingTable.copy(columns = existingTable.columns + localColumn)
        tableDao.upsert(
            CachedMetadataTableEntity(
                cacheKey = cacheKey,
                tableId = updated.id,
                payloadJson = json.encodeToString(updated)
            )
        )
        return localColumn
    }

    suspend fun currentLocalColumnValue(instanceId: String?, cacheKey: String, localColumnId: Long): String? =
        loadTable(instanceId, cacheKey)?.columns?.firstOrNull { it.id == localColumnId }?.value

    suspend fun replaceLocalColumn(
        instanceId: String?,
        cacheKey: String,
        localColumnId: Long,
        serverColumn: MetadataColumnDto
    ) {
        val existing = loadTable(instanceId, cacheKey) ?: return
        val withoutTemp = existing.columns.filterNot { it.id == localColumnId || it.id == serverColumn.id }
        val updated = existing.copy(columns = withoutTemp + serverColumn)
        dao(instanceId).upsert(
            CachedMetadataTableEntity(
                cacheKey = cacheKey,
                tableId = updated.id,
                payloadJson = json.encodeToString(updated)
            )
        )
    }

    suspend fun appendServerColumn(instanceId: String?, cacheKey: String, serverColumn: MetadataColumnDto) {
        val existing = loadTable(instanceId, cacheKey) ?: return
        val updated = existing.copy(columns = existing.columns.filterNot { it.id == serverColumn.id } + serverColumn)
        dao(instanceId).upsert(
            CachedMetadataTableEntity(
                cacheKey = cacheKey,
                tableId = updated.id,
                payloadJson = json.encodeToString(updated)
            )
        )
    }

    companion object {
        const val SCOPE_TABLE = "table"
        const val SCOPE_INSTRUMENT = "instrument"
        const val SCOPE_STORED_REAGENT = "stored_reagent"
        const val SCOPE_SESSION_ANNOTATION = "session_annotation"

        fun tableKey(tableId: Long): String = "$SCOPE_TABLE:$tableId"
        fun instrumentKey(instrumentServerId: Long): String = "$SCOPE_INSTRUMENT:$instrumentServerId"
        fun storedReagentKey(storedReagentServerId: Long): String = "$SCOPE_STORED_REAGENT:$storedReagentServerId"
        fun sessionAnnotationKey(annotationClientId: String): String = "$SCOPE_SESSION_ANNOTATION:${annotationClientId.lowercase()}"
        fun sessionAnnotationClientId(cacheKey: String): String? =
            cacheKey.removePrefix("$SCOPE_SESSION_ANNOTATION:").takeIf { it != cacheKey && it.isNotEmpty() }
    }
}
