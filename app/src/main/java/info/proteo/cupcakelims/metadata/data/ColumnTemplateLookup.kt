package info.proteo.cupcakelims.metadata.data

import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import kotlinx.coroutines.CancellationException

class ColumnTemplateLookup(
    private val getTemplate: suspend (Long) -> MetadataColumnTemplateDto,
    private val listInSchema: suspend (schemaId: Long, limit: Int, offset: Int) -> PaginatedResponse<MetadataColumnTemplateDto>,
    private val search: suspend (query: String, limit: Int, offset: Int) -> PaginatedResponse<MetadataColumnTemplateDto>
) {
    suspend fun tableSchemas(columns: List<MetadataColumnDto>): Set<String> {
        val unresolved = columns.mapNotNull { it.template }.toMutableSet()
        val schemas = mutableSetOf<String>()
        while (unresolved.isNotEmpty()) {
            val templateId = unresolved.first()
            unresolved.remove(templateId)
            val template = getTemplate(templateId)
            template.sourceSchema?.takeIf { it.isNotEmpty() }?.let(schemas::add)
            val schemaId = template.schema ?: continue
            if (unresolved.isEmpty()) continue
            allPages { limit, offset -> listInSchema(schemaId, limit, offset) }
                .filter { it.id in unresolved }
                .forEach { sibling ->
                    unresolved.remove(sibling.id)
                    sibling.sourceSchema?.takeIf { it.isNotEmpty() }?.let(schemas::add)
                }
        }
        return schemas
    }

    suspend fun templateInSchema(columnName: String, columnType: String, schema: String): MetadataColumnTemplateDto? =
        versions(columnName, columnType).firstOrNull { it.sourceSchema == schema }

    suspend fun queuedTemplateId(columnName: String, columnType: String, columns: List<MetadataColumnDto>): Long? {
        val found = versions(columnName, columnType)
        found.singleOrNull()?.let { return it.id }
        val schemas = tableSchemas(columns)
        return found.filter { it.sourceSchema in schemas }.singleOrNull()?.id
    }

    private suspend fun versions(columnName: String, columnType: String): List<MetadataColumnTemplateDto> =
        allPages { limit, offset -> search(columnName, limit, offset) }
            .filter { it.columnName == columnName && it.columnType == columnType }

    private suspend fun allPages(
        page: suspend (limit: Int, offset: Int) -> PaginatedResponse<MetadataColumnTemplateDto>
    ): List<MetadataColumnTemplateDto> {
        val results = mutableListOf<MetadataColumnTemplateDto>()
        while (true) {
            val next = page(PAGE_SIZE, results.size)
            results += next.results
            if (next.next == null || next.results.isEmpty() || results.size >= next.count) return results
        }
    }

    companion object {
        const val PAGE_SIZE = 200

        fun from(api: MetadataApi, auth: String) = ColumnTemplateLookup(
            getTemplate = { id -> api.getColumnTemplate(auth, id) },
            listInSchema = { schemaId, limit, offset -> api.listColumnTemplatesInSchema(auth, schemaId, limit, offset) },
            search = { query, limit, offset -> api.searchColumnTemplatesPaged(auth, query, limit, offset) }
        )
    }
}

suspend fun QueuedAddMetadataColumnPayload.templateIdToSend(
    lookup: ColumnTemplateLookup,
    columns: List<MetadataColumnDto>
): Long? {
    templateId?.let { return it }
    if (!linkTemplate) return null
    return try {
        lookup.queuedTemplateId(name, type, columns)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        null
    }
}
