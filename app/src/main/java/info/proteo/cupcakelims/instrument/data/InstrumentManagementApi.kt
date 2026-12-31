package info.proteo.cupcakelims.instrument.data

import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import info.proteo.cupcakelims.session.data.AnnotationFolderDto
import kotlinx.serialization.json.JsonObject
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

interface InstrumentManagementApi {
    @GET("instruments/{id}/")
    suspend fun instrumentSupport(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): InstrumentSupportDetailDto

    @PATCH("instruments/{id}/")
    suspend fun linkSupportInformation(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: LinkSupportInformationRequest
    ): ResponseBody

    @POST("support-information/")
    suspend fun createSupportInformation(
        @Header("Authorization") authorization: String,
        @Body body: JsonObject
    ): SupportInformationDto

    @PATCH("support-information/{id}/")
    suspend fun updateSupportInformation(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: JsonObject
    ): SupportInformationDto

    @PATCH("support-information/{id}/")
    suspend fun updateSupportContacts(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: SupportContactsRequest
    ): SupportInformationDto

    @DELETE("support-information/{id}/")
    suspend fun deleteSupportInformation(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @POST("external-contact-details/")
    suspend fun createContactDetail(
        @Header("Authorization") authorization: String,
        @Body body: CreateContactDetailRequest
    ): ExternalContactDetailDto

    @POST("external-contacts/")
    suspend fun createExternalContact(
        @Header("Authorization") authorization: String,
        @Body body: CreateExternalContactRequest
    ): ExternalContactDto

    @DELETE("external-contacts/{id}/")
    suspend fun deleteExternalContact(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @GET("instrument-permissions/")
    suspend fun instrumentPermissions(
        @Header("Authorization") authorization: String,
        @Query("instrument") instrumentId: Long,
        @Query("user") userId: Long?,
        @Query("limit") limit: Int
    ): PaginatedResponse<InstrumentPermissionDto>

    @GET("instrument-permissions/")
    suspend fun bookingPermissions(
        @Header("Authorization") authorization: String,
        @Query("user") userId: Long,
        @Query("can_book") canBook: Boolean,
        @Query("limit") limit: Int
    ): PaginatedResponse<InstrumentPermissionDto>

    @POST("instrument-permissions/")
    suspend fun createInstrumentPermission(
        @Header("Authorization") authorization: String,
        @Body body: CreateInstrumentPermissionRequest
    ): InstrumentPermissionDto

    @PATCH("instrument-permissions/{id}/")
    suspend fun updateInstrumentPermission(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UpdateInstrumentPermissionRequest
    ): InstrumentPermissionDto

    @DELETE("instrument-permissions/{id}/")
    suspend fun deleteInstrumentPermission(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @GET("maintenance-log-annotations/")
    suspend fun maintenanceAttachments(
        @Header("Authorization") authorization: String,
        @Query("maintenance_log") maintenanceLogId: Long,
        @Query("limit") limit: Int
    ): PaginatedResponse<MaintenanceLogAnnotationDto>

    @POST("maintenance-log-annotations/")
    suspend fun createMaintenanceNote(
        @Header("Authorization") authorization: String,
        @Body body: CreateMaintenanceNoteRequest
    ): MaintenanceLogAnnotationDto

    @DELETE("maintenance-log-annotations/{id}/")
    suspend fun deleteMaintenanceAttachment(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @Multipart
    @POST("upload/maintenance-log-annotation-chunks/")
    suspend fun uploadMaintenanceAttachment(
        @Header("Authorization") authorization: String,
        @Part("maintenance_log_id") maintenanceLogId: RequestBody,
        @Part("annotation_type") annotationType: RequestBody,
        @Part("auto_transcribe") autoTranscribe: RequestBody,
        @Part("sha256") sha256: RequestBody,
        @Part("filename") filename: RequestBody,
        @Part file: MultipartBody.Part
    ): AttachmentUploadResponse

    @GET("instruments/{id}/folders/")
    suspend fun instrumentFolders(
        @Header("Authorization") authorization: String,
        @Path("id") instrumentId: Long
    ): List<AnnotationFolderDto>

    @GET("instrument-annotations/")
    suspend fun instrumentFiles(
        @Header("Authorization") authorization: String,
        @Query("instrument") instrumentId: Long,
        @Query("limit") limit: Int,
        @Query("offset") offset: Int
    ): PaginatedResponse<InstrumentFileDto>

    @DELETE("instrument-annotations/{id}/")
    suspend fun deleteInstrumentFile(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )

    @Multipart
    @POST("upload/instrument-annotation-chunks/")
    suspend fun uploadInstrumentFile(
        @Header("Authorization") authorization: String,
        @Part("instrument_id") instrumentId: RequestBody,
        @Part("folder_id") folderId: RequestBody,
        @Part("annotation") annotation: RequestBody,
        @Part("annotation_type") annotationType: RequestBody,
        @Part("auto_transcribe") autoTranscribe: RequestBody,
        @Part("sha256") sha256: RequestBody,
        @Part("filename") filename: RequestBody,
        @Part file: MultipartBody.Part
    ): InstrumentFileUploadResponse
}
