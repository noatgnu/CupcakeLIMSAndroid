package info.proteo.cupcakelims.instrument.data

import info.proteo.cupcakelims.metadata.data.AddMetadataColumnRequest
import info.proteo.cupcakelims.metadata.data.AddMetadataColumnResponse
import info.proteo.cupcakelims.metadata.data.MetadataTableDto
import info.proteo.cupcakelims.metadata.data.UpdateMetadataValueRequest
import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Url

interface InstrumentApi {
    @GET("instruments/")
    suspend fun listInstruments(
        @Header("Authorization") authorization: String
    ): PaginatedResponse<InstrumentDto>

    @GET
    suspend fun listInstrumentsPage(
        @Url absoluteUrl: String,
        @Header("Authorization") authorization: String
    ): PaginatedResponse<InstrumentDto>

    @GET("instruments/{id}/")
    suspend fun getInstrument(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): InstrumentDto

    @POST("instruments/")
    suspend fun createInstrument(
        @Header("Authorization") authorization: String,
        @Body body: CreateInstrumentRequest
    ): InstrumentDto

    @PATCH("instruments/{id}/")
    suspend fun updateInstrument(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: CreateInstrumentRequest
    ): InstrumentDto

    @GET("instrument-usage/")
    suspend fun listBookings(
        @Header("Authorization") authorization: String,
        @Query("instrument") instrumentId: Long
    ): PaginatedResponse<BookingDto>

    @GET("instrument-usage/{id}/")
    suspend fun getBooking(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): BookingDto

    @POST("instrument-usage/")
    suspend fun createBooking(
        @Header("Authorization") authorization: String,
        @Body body: CreateBookingRequest
    ): BookingDto

    @GET("maintenance-logs/")
    suspend fun listMaintenanceLogs(
        @Header("Authorization") authorization: String,
        @Query("instrument") instrumentId: Long
    ): PaginatedResponse<MaintenanceLogDto>

    @POST("maintenance-logs/")
    suspend fun createMaintenanceLog(
        @Header("Authorization") authorization: String,
        @Body body: CreateMaintenanceLogRequest
    ): MaintenanceLogDto

    @PATCH("maintenance-logs/{id}/")
    suspend fun updateMaintenanceLogStatus(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UpdateMaintenanceLogStatusRequest
    ): MaintenanceLogDto

    @GET("instruments/{id}/metadata/")
    suspend fun getInstrumentMetadata(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): MetadataTableDto

    @POST("instruments/{id}/add_metadata_column/")
    suspend fun addInstrumentMetadataColumn(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: AddMetadataColumnRequest
    ): AddMetadataColumnResponse

    @DELETE("instruments/{id}/remove_metadata_column/{columnId}/")
    suspend fun removeInstrumentMetadataColumn(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Path("columnId") columnId: Long
    )

    @PATCH("instruments/{id}/update_metadata_value/")
    suspend fun updateInstrumentMetadataValue(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UpdateMetadataValueRequest
    )
}
