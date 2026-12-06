package info.proteo.cupcakelims.vocabulary.data

import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query

interface VocabularyApi {
    @GET("vocabularies/")
    suspend fun listVocabularies(
        @Header("Authorization") authorization: String,
        @Query("provider") provider: String?,
        @Query("kind") kind: String?,
        @Query("status") status: String?,
        @Query("search") search: String?,
        @Query("limit") limit: Int,
        @Query("offset") offset: Int
    ): PaginatedResponse<VocabularyDto>

    @GET("vocabulary-terms/")
    suspend fun listVocabularyTerms(
        @Header("Authorization") authorization: String,
        @Query("vocabulary") vocabulary: String,
        @Query("search") search: String?,
        @Query("include_obsolete") includeObsolete: Boolean?,
        @Query("limit") limit: Int,
        @Query("offset") offset: Int
    ): PaginatedResponse<VocabularyTermDto>
}
