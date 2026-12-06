package info.proteo.cupcakelims.ontology.data

import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query

interface OntologyApi {
    @GET("ontology/search/suggest/")
    suspend fun suggest(
        @Header("Authorization") authorization: String,
        @Query("q") query: String,
        @Query("type") ontologyType: String,
        @Query("limit") limit: Int,
        @Query("match") match: String,
        @Query("custom_filters") customFilters: String? = null
    ): OntologySuggestionsResponse
}
