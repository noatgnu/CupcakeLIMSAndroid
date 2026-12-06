package info.proteo.cupcakelims.protocolsio.data

import info.proteo.cupcakelims.protocol.data.ProtocolDto
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface ProtocolsIOApi {
    @GET("protocols-io/account/")
    suspend fun accountStatus(@Header("Authorization") authorization: String): ProtocolsIOAccountStatusDto

    @POST("protocols-io/account/")
    suspend fun connectAccount(
        @Header("Authorization") authorization: String,
        @Body body: ProtocolsIOConnectRequest
    ): ProtocolsIOAccountStatusDto

    @DELETE("protocols-io/account/disconnect/")
    suspend fun disconnectAccount(@Header("Authorization") authorization: String)

    @GET("protocols-io/browse/workspaces/")
    suspend fun workspaces(
        @Header("Authorization") authorization: String,
        @Query("page") page: Int
    ): ProtocolsIOPage<ProtocolsIOWorkspaceDto>

    @GET("protocols-io/browse/workspace_items/")
    suspend fun workspaceItems(
        @Header("Authorization") authorization: String,
        @Query("workspace") workspace: String,
        @Query("page") page: Int
    ): ProtocolsIOPage<ProtocolsIOBrowseItemDto>

    @GET("protocols-io/browse/folder_items/")
    suspend fun folderItems(
        @Header("Authorization") authorization: String,
        @Query("folder") folder: String,
        @Query("page") page: Int
    ): ProtocolsIOPage<ProtocolsIOBrowseItemDto>

    @GET("protocols-io/browse/search/")
    suspend fun search(
        @Header("Authorization") authorization: String,
        @Query("q") text: String,
        @Query("page") page: Int
    ): ProtocolsIOPage<ProtocolsIOBrowseItemDto>

    @POST("protocols-io/protocols/import_from_account/")
    suspend fun importFromAccount(
        @Header("Authorization") authorization: String,
        @Body body: ImportProtocolFromAccountRequest
    ): ProtocolDto

    @POST("protocols-io/protocols/{id}/export/")
    suspend fun exportProtocol(
        @Header("Authorization") authorization: String,
        @Path("id") protocolServerId: Long,
        @Body body: ProtocolsIOExportProtocolRequest
    ): ProtocolsIOExportQueuedResponse

    @GET("protocols-io/protocols/{id}/exports/")
    suspend fun exports(
        @Header("Authorization") authorization: String,
        @Path("id") protocolServerId: Long
    ): List<ProtocolsIOExportDto>

    @POST("protocols-io/sessions/{id}/export/")
    suspend fun exportSession(
        @Header("Authorization") authorization: String,
        @Path("id") sessionServerId: Long,
        @Body body: ProtocolsIOExportSessionRequest
    ): ProtocolsIOExportQueuedResponse

    @GET("protocols-io/sessions/{id}/status/")
    suspend fun sessionStatus(
        @Header("Authorization") authorization: String,
        @Path("id") sessionServerId: Long
    ): List<ProtocolsIOSessionExportStatusEntryDto>

    @GET("protocols-io/sessions/{id}/runs/")
    suspend fun sessionRuns(
        @Header("Authorization") authorization: String,
        @Path("id") sessionServerId: Long
    ): List<ProtocolsIORunDto>
}
