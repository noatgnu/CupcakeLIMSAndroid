package info.proteo.cupcakelims.transcription.data

import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import kotlinx.serialization.Serializable
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Url

@Serializable
data class TranscriptionTermDto(
    val id: Long,
    val text: String,
    val spokenForm: String? = null,
    val scope: String,
    val project: Long? = null,
    val protocol: Long? = null,
    val canEdit: Boolean? = null
)

@Serializable
data class CreateTranscriptionTermRequest(
    val text: String,
    val spokenForm: String,
    val scope: String,
    val project: Long? = null,
    val protocol: Long? = null
)

@Serializable
data class UpdateTranscriptionTermRequest(
    val text: String,
    val spokenForm: String
)

interface TranscriptionTermApi {
    @GET("transcription-terms/")
    suspend fun list(
        @Header("Authorization") authorization: String,
        @Query("limit") limit: Int = 200
    ): PaginatedResponse<TranscriptionTermDto>

    @GET
    suspend fun listPage(
        @Url absoluteUrl: String,
        @Header("Authorization") authorization: String
    ): PaginatedResponse<TranscriptionTermDto>

    @POST("transcription-terms/")
    suspend fun create(
        @Header("Authorization") authorization: String,
        @Body body: CreateTranscriptionTermRequest
    ): TranscriptionTermDto

    @PATCH("transcription-terms/{id}/")
    suspend fun update(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UpdateTranscriptionTermRequest
    ): TranscriptionTermDto

    @DELETE("transcription-terms/{id}/")
    suspend fun delete(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )
}
