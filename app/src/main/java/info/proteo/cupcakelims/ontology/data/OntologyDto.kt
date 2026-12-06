package info.proteo.cupcakelims.ontology.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class OntologySuggestionsResponse(
    val ontologyType: String? = null,
    val suggestions: List<OntologySuggestionDto> = emptyList(),
    val searchTerm: String? = null,
    val searchType: String? = null,
    val count: Int = 0,
    val hasMore: Boolean = false
)

@Serializable
data class OntologySuggestionDto(
    val id: String,
    val value: String? = null,
    val displayName: String? = null,
    val description: String? = null,
    val ontologyType: String? = null,
    val fullData: JsonObject? = null
)
