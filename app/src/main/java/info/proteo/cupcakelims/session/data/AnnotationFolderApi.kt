package info.proteo.cupcakelims.session.data

import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface AnnotationFolderApi {
    @GET("session-annotation-folders/")
    suspend fun listSessionAnnotationFolders(
        @Header("Authorization") authorization: String,
        @Query("session") sessionId: Long,
        @Query("folder") folderId: Long? = null
    ): PaginatedResponse<SessionAnnotationFolderDto>

    @DELETE("session-annotation-folders/{id}/")
    suspend fun detachSessionAnnotationFolder(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @POST("session-annotation-folders/")
    suspend fun attachSessionAnnotationFolder(
        @Header("Authorization") authorization: String,
        @Body body: AttachSessionAnnotationFolderRequest
    ): SessionAnnotationFolderDto

    @POST("annotation-folders/")
    suspend fun createFolder(
        @Header("Authorization") authorization: String,
        @Body body: CreateAnnotationFolderRequest
    ): AnnotationFolderDto

    @GET("annotation-folders/{id}/")
    suspend fun getFolder(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): AnnotationFolderDto

    @GET("annotation-folders/{id}/children/")
    suspend fun getFolderChildren(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): FolderChildrenResponse

    @PATCH("annotation-folders/{id}/")
    suspend fun renameFolder(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: RenameAnnotationFolderRequest
    ): AnnotationFolderDto

    @PATCH("annotation-folders/{id}/")
    suspend fun moveFolder(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: MoveAnnotationFolderRequest
    ): AnnotationFolderDto

    @DELETE("annotation-folders/{id}/")
    suspend fun deleteFolder(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @POST("annotations/")
    suspend fun createFolderAnnotation(
        @Header("Authorization") authorization: String,
        @Body body: CreateFolderAnnotationRequest
    ): FolderAnnotationDto
}
