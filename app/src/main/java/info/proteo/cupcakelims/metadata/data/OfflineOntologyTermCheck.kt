package info.proteo.cupcakelims.metadata.data

import info.proteo.cupcakelims.ontology.data.OfflineOntologyQuery
import info.proteo.cupcakelims.ontology.data.OfflineOntologySearch
import info.proteo.cupcakelims.ontology.data.OntologyMatchType
import info.proteo.cupcakelims.ontology.data.OntologyTerm
import info.proteo.cupcakelims.ontology.data.SdrfOntologyMapping

data class OntologyCandidate(val value: String, val keys: List<String>, val columnName: String)

class OfflineOntologyTermCheck(
    private val isImported: (String) -> Boolean,
    private val search: suspend (String, List<OfflineOntologyQuery>, Int) -> Map<OfflineOntologyQuery, List<OntologyTerm>>
) {
    constructor(offlineSearch: OfflineOntologySearch) : this(
        isImported = offlineSearch::isImported,
        search = { text, queries, limit -> offlineSearch.search(text, queries, OntologyMatchType.STARTS_WITH, limitPerQuery = limit) }
    )

    suspend fun lookup(candidates: List<OntologyCandidate>): Map<String, Boolean> {
        val resolved = linkedMapOf<String, Boolean>()
        for (candidate in candidates) {
            val perName = candidate.keys.map { name ->
                SdrfOntologyMapping.queries(name, candidate.columnName).filter { isImported(it.typeKey) }
            }
            val active = perName.flatten()
            if (active.isEmpty()) continue
            val everyNameSearchable = perName.all { it.isNotEmpty() }
            val buckets = search(candidate.value, active, SEARCH_LIMIT)
            val searchedAll = everyNameSearchable && active.all { (buckets[it]?.size ?: 0) < SEARCH_LIMIT }
            val matched = buckets.values.flatten().any { term ->
                term.title.equals(candidate.value, ignoreCase = true) || term.accession.equals(candidate.value, ignoreCase = true)
            }
            val key = cacheKey(candidate.value, candidate.keys)
            if (matched) {
                resolved[key] = true
            } else if (searchedAll && key !in resolved) {
                resolved[key] = false
            }
        }
        return resolved
    }

    companion object {
        const val SEARCH_LIMIT = 50

        fun cacheKey(value: String, keys: List<String>): String =
            "${keys.joinToString("|")}::${value.trim().lowercase()}"
    }
}
