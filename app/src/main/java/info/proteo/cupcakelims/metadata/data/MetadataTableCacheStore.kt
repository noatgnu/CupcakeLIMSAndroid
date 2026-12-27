package info.proteo.cupcakelims.metadata.data

import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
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

    suspend fun saveTable(
        instanceId: String?,
        cacheKey: String,
        table: MetadataTableDto,
        preserveLocalColumnIds: Set<Long> = emptySet()
    ) {
        val existing = loadTable(instanceId, cacheKey)
        val existingById = existing?.columns?.associateBy { it.id }.orEmpty()
        val pendingLocalColumns = existing?.columns?.filter { it.id < 0 }.orEmpty()
        val serverColumns = if (preserveLocalColumnIds.isEmpty()) {
            table.columns
        } else {
            table.columns.map { serverCol ->
                val local = existingById[serverCol.id]
                if (local != null && serverCol.id in preserveLocalColumnIds) {
                    serverCol.copy(
                        value = local.value,
                        notApplicable = local.notApplicable,
                        notAvailable = local.notAvailable,
                        modifiers = local.modifiers,
                        updatedAt = local.updatedAt
                    )
                } else {
                    serverCol
                }
            }
        }
        val merged = if (pendingLocalColumns.isEmpty()) {
            table.copy(columns = serverColumns)
        } else {
            table.copy(columns = serverColumns + pendingLocalColumns)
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

    fun observeTable(instanceId: String?, cacheKey: String): Flow<MetadataTableDto?> =
        dao(instanceId).observeByKey(cacheKey).map { entity ->
            entity?.let { runCatching { json.decodeFromString<MetadataTableDto>(it.payloadJson) }.getOrNull() }
        }

    suspend fun findColumnMetadata(instanceId: String?, columnId: Long): Pair<Long, MetadataColumnDto>? {
        val entities = dao(instanceId).getAll()
        for (entity in entities) {
            val table = runCatching { json.decodeFromString<MetadataTableDto>(entity.payloadJson) }.getOrNull() ?: continue
            val col = table.columns.firstOrNull { it.id == columnId } ?: continue
            return table.id to col
        }
        return null
    }

    suspend fun updateSingleColumn(instanceId: String?, column: MetadataColumnDto) {
        val tableDao = dao(instanceId)
        for (entity in tableDao.getAll()) {
            val table = runCatching { json.decodeFromString<MetadataTableDto>(entity.payloadJson) }.getOrNull() ?: continue
            if (table.columns.none { it.id == column.id }) continue
            val updated = table.copy(
                columns = table.columns.map { existing ->
                    if (existing.id == column.id) {
                        existing.copy(
                            value = column.value,
                            notApplicable = column.notApplicable,
                            notAvailable = column.notAvailable,
                            modifiers = column.modifiers,
                            updatedAt = column.updatedAt
                        )
                    } else {
                        existing
                    }
                }
            )
            tableDao.upsert(entity.copy(payloadJson = json.encodeToString(updated)))
        }
    }

    suspend fun applyLocalColumnValueUpdate(
        instanceId: String?,
        cacheKey: String?,
        columnId: Long,
        value: String,
        sampleIndices: List<Int>? = null,
        valueType: String = "default"
    ) {
        if (valueType == "sample_specific" && !sampleIndices.isNullOrEmpty()) {
            val updates = sampleIndices.map { BulkSampleValueEntry(sampleIndex = it, value = value) }
            applyLocalBulkSampleValueUpdates(instanceId, cacheKey, columnId, updates)
            return
        }
        val tableDao = dao(instanceId)
        val targets = if (cacheKey != null) {
            listOfNotNull(tableDao.getByKey(cacheKey))
        } else {
            tableDao.getAll()
        }
        val lower = value.lowercase()
        for (entity in targets) {
            val table = runCatching { json.decodeFromString<MetadataTableDto>(entity.payloadJson) }.getOrNull() ?: continue
            if (table.columns.none { it.id == columnId }) continue
            val updated = table.copy(
                columns = table.columns.map { col ->
                    if (col.id == columnId) {
                        col.copy(
                            value = value,
                            modifiers = if (valueType == "replace_all") emptyList() else col.modifiers,
                            notApplicable = lower == "not applicable",
                            notAvailable = lower == "not available"
                        )
                    } else {
                        col
                    }
                }
            )
            tableDao.upsert(entity.copy(payloadJson = json.encodeToString(updated)))
        }
    }

    suspend fun applyLocalBulkSampleValueUpdates(
        instanceId: String?,
        cacheKey: String?,
        columnId: Long,
        updates: List<BulkSampleValueEntry>
    ) {
        if (updates.isEmpty()) return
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
                    if (col.id == columnId) {
                        col.copy(modifiers = applySampleUpdatesToModifiers(col.modifiers, updates))
                    } else {
                        col
                    }
                }
            )
            tableDao.upsert(entity.copy(payloadJson = json.encodeToString(updated)))
        }
    }

    internal fun applySampleUpdatesToModifiers(
        existingModifiers: List<MetadataColumnModifierDto>,
        updates: List<BulkSampleValueEntry>
    ): List<MetadataColumnModifierDto> {
        val latestBySample = linkedMapOf<Int, String>()
        val orderedValues = mutableListOf<String>()
        for (modifier in existingModifiers) {
            val parsed = parseSampleIndices(modifier.samples).orEmpty()
            for (sample in parsed) {
                latestBySample[sample] = modifier.value
            }
            if (modifier.value !in orderedValues) {
                orderedValues.add(modifier.value)
            }
        }
        for (update in updates) {
            latestBySample[update.sampleIndex] = update.value
            if (update.value !in orderedValues) {
                orderedValues.add(update.value)
            }
        }
        val grouped = linkedMapOf<String, MutableList<Int>>()
        for ((sample, value) in latestBySample) {
            grouped.getOrPut(value) { mutableListOf() }.add(sample)
        }
        return orderedValues.mapNotNull { value ->
            val samples = grouped[value]?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            MetadataColumnModifierDto(
                samples = formatCompactSampleIndices(samples),
                value = value
            )
        }
    }

    private fun formatCompactSampleIndices(indices: List<Int>): String {
        val sorted = indices.distinct().sorted()
        if (sorted.isEmpty()) return ""
        val segments = mutableListOf<String>()
        var rangeStart = sorted[0]
        var rangeEnd = sorted[0]
        for (i in 1 until sorted.size) {
            val current = sorted[i]
            if (current == rangeEnd + 1) {
                rangeEnd = current
            } else {
                segments += if (rangeStart == rangeEnd) "$rangeStart" else "$rangeStart-$rangeEnd"
                rangeStart = current
                rangeEnd = current
            }
        }
        segments += if (rangeStart == rangeEnd) "$rangeStart" else "$rangeStart-$rangeEnd"
        return segments.joinToString(",")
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
