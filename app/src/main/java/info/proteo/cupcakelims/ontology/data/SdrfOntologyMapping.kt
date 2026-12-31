package info.proteo.cupcakelims.ontology.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

data class OfflineOntologyQuery(val typeKey: String, val termType: String? = null)

object SdrfOntologyMapping {
    private const val VOCABULARY = "ms_unique_vocabularies"

    private val efoHints = listOf(
        "cell line" to "cell line",
        "developmental stage" to "developmental stage",
        "enrichment" to "enrichment process"
    )

    private val msHints = listOf(
        "instrument" to "instrument",
        "analyzer" to "mass analyzer type",
        "cleavage" to "cleavage agent",
        "dissociation" to "dissociation method",
        "reduction" to "reduction reagent",
        "alkylation" to "alkylation reagent"
    )

    fun queries(ontologyName: String, columnName: String): List<OfflineOntologyQuery> {
        val key = ontologyName.trim().lowercase()
        val column = columnName.lowercase()
        return when (key) {
            "ncbitaxon" -> listOf(OfflineOntologyQuery("species"), OfflineOntologyQuery("ncbi_taxonomy"))
            "cl" -> listOf(OfflineOntologyQuery("cell_ontology"))
            "mondo" -> listOf(OfflineOntologyQuery("human_disease"), OfflineOntologyQuery("mondo"))
            "psi-ms" -> listOf(OfflineOntologyQuery("psi_ms"))
            "pride" -> listOf(OfflineOntologyQuery(VOCABULARY, "sample attribute"))
            "clo" -> listOf(OfflineOntologyQuery(VOCABULARY, "cell line"))
            "hancestro" -> listOf(OfflineOntologyQuery(VOCABULARY, "ancestral category"))
            "pato" -> listOf(OfflineOntologyQuery(VOCABULARY, "sex"))
            "efo" -> listOf(OfflineOntologyQuery(VOCABULARY, hint(column, efoHints)))
            "ms" -> listOf(OfflineOntologyQuery(VOCABULARY, hint(column, msHints)))
            else -> if (key in OntologyRegistry.termTypeKeys) listOf(OfflineOntologyQuery(key)) else emptyList()
        }
    }

    fun termType(customFiltersJson: String?, typeKey: String): String? {
        val raw = customFiltersJson ?: return null
        return runCatching {
            (Json.parseToJsonElement(raw) as? JsonObject)
                ?.get(typeKey)
                ?.let { it as? JsonObject }
                ?.get("term_type")
                ?.let { it as? JsonPrimitive }
                ?.content
        }.getOrNull()
    }

    private fun hint(column: String, hints: List<Pair<String, String>>): String? =
        hints.firstOrNull { column.contains(it.first) }?.second
}
