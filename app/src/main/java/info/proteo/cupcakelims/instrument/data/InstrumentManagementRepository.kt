package info.proteo.cupcakelims.instrument.data

import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.AuthHeaders
import info.proteo.cupcakelims.core.network.safeApiCall
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody

data class AttachmentFile(val name: String, val mimeType: String?, val bytes: ByteArray) {
    val annotationType: String
        get() = when {
            mimeType?.startsWith("image/") == true -> "image"
            mimeType?.startsWith("video/") == true -> "video"
            mimeType?.startsWith("audio/") == true -> "audio"
            else -> "file"
        }
}

@Singleton
class InstrumentManagementRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore
) {
    private suspend fun <T> call(instanceId: String?, block: suspend (InstrumentManagementApi, String) -> T): Result<T> {
        val baseUrl = instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }
        val auth = secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))
        return safeApiCall { block(apiClientProvider.instrumentManagementApi(baseUrl), auth) }
    }

    suspend fun supportDetail(instanceId: String?, instrumentId: Long) =
        call(instanceId) { api, auth -> api.instrumentSupport(auth, instrumentId) }

    suspend fun saveSupportInformation(
        instanceId: String?,
        instrumentId: Long,
        draft: SupportInformationDraft,
        linkedIds: List<Long>
    ): Result<SupportInformationDto> = call(instanceId) { api, auth ->
        val existing = draft.id
        if (existing != null) {
            api.updateSupportInformation(auth, existing, draft.toBody())
        } else {
            val created = api.createSupportInformation(auth, draft.toBody())
            api.linkSupportInformation(auth, instrumentId, LinkSupportInformationRequest(linkedIds + created.id)).close()
            created
        }
    }

    suspend fun deleteSupportInformation(instanceId: String?, supportId: Long) =
        call(instanceId) { api, auth -> api.deleteSupportInformation(auth, supportId) }

    suspend fun addContact(
        instanceId: String?,
        support: SupportInformationDto,
        asVendor: Boolean,
        name: String,
        details: List<CreateContactDetailRequest>
    ): Result<SupportInformationDto> = call(instanceId) { api, auth ->
        val detailIds = details.map { api.createContactDetail(auth, it).id }
        val contact = api.createExternalContact(auth, CreateExternalContactRequest(name, detailIds))
        val vendorIds = support.vendorContacts.map { it.id }
        val manufacturerIds = support.manufacturerContacts.map { it.id }
        api.updateSupportContacts(
            auth,
            support.id,
            SupportContactsRequest(
                vendorContactsIds = if (asVendor) vendorIds + contact.id else vendorIds,
                manufacturerContactsIds = if (asVendor) manufacturerIds else manufacturerIds + contact.id
            )
        )
    }

    suspend fun removeContact(instanceId: String?, contactId: Long) =
        call(instanceId) { api, auth -> api.deleteExternalContact(auth, contactId) }

    suspend fun permissions(instanceId: String?, instrumentId: Long, userId: Long? = null) =
        call(instanceId) { api, auth -> api.instrumentPermissions(auth, instrumentId, userId, 200).results }

    suspend fun bookableInstrumentIds(instanceId: String?, userId: Long) =
        call(instanceId) { api, auth ->
            api.bookingPermissions(auth, userId, true, 1000).results
                .filter { it.user == userId && it.canBook }
                .map { it.instrument }
                .toSet()
        }

    suspend fun grantPermission(instanceId: String?, request: CreateInstrumentPermissionRequest) =
        call(instanceId) { api, auth -> api.createInstrumentPermission(auth, request) }

    suspend fun updatePermission(instanceId: String?, permissionId: Long, request: UpdateInstrumentPermissionRequest) =
        call(instanceId) { api, auth -> api.updateInstrumentPermission(auth, permissionId, request) }

    suspend fun revokePermission(instanceId: String?, permissionId: Long) =
        call(instanceId) { api, auth -> api.deleteInstrumentPermission(auth, permissionId) }

    suspend fun maintenanceAttachments(instanceId: String?, logId: Long) =
        call(instanceId) { api, auth -> api.maintenanceAttachments(auth, logId, 200).results }

    suspend fun addMaintenanceNote(instanceId: String?, logId: Long, text: String) =
        call(instanceId) { api, auth ->
            api.createMaintenanceNote(auth, CreateMaintenanceNoteRequest(logId, AttachmentNoteData(text, "text")))
        }

    suspend fun deleteMaintenanceAttachment(instanceId: String?, attachmentId: Long) =
        call(instanceId) { api, auth -> api.deleteMaintenanceAttachment(auth, attachmentId) }

    suspend fun uploadMaintenanceAttachment(instanceId: String?, logId: Long, file: AttachmentFile): Result<Unit> {
        val result = call(instanceId) { api, auth ->
            val text = "text/plain".toMediaTypeOrNull()
            val digest = MessageDigest.getInstance("SHA-256").digest(file.bytes).joinToString("") { "%02x".format(it) }
            val body = file.bytes.toRequestBody((file.mimeType ?: "application/octet-stream").toMediaTypeOrNull())
            api.uploadMaintenanceAttachment(
                auth,
                logId.toString().toRequestBody(text),
                file.annotationType.toRequestBody(text),
                "false".toRequestBody(text),
                digest.toRequestBody(text),
                file.name.toRequestBody(text),
                MultipartBody.Part.createFormData("file", file.name, body)
            )
        }
        return result.mapCatching { response ->
            if (response.maintenanceLogAnnotationId == null) {
                throw IOException(response.warning ?: response.error ?: "The file was uploaded but not attached")
            }
        }
    }

    suspend fun instrumentFolders(instanceId: String?, instrumentId: Long) =
        call(instanceId) { api, auth ->
            api.instrumentFolders(auth, instrumentId).sortedBy { folder ->
                INSTRUMENT_FOLDER_ORDER.indexOf(folder.folderName).takeIf { it >= 0 } ?: INSTRUMENT_FOLDER_ORDER.size
            }
        }

    suspend fun instrumentFiles(instanceId: String?, instrumentId: Long) =
        call(instanceId) { api, auth -> api.allInstrumentFiles(auth, instrumentId) }

    suspend fun deleteInstrumentFile(instanceId: String?, fileId: Long) =
        call(instanceId) { api, auth -> api.deleteInstrumentFile(auth, fileId) }

    suspend fun uploadInstrumentFile(
        instanceId: String?,
        instrumentId: Long,
        folderId: Long,
        description: String,
        file: AttachmentFile
    ): Result<Unit> {
        val result = call(instanceId) { api, auth ->
            val text = "text/plain".toMediaTypeOrNull()
            val digest = MessageDigest.getInstance("SHA-256").digest(file.bytes).joinToString("") { "%02x".format(it) }
            val body = file.bytes.toRequestBody((file.mimeType ?: "application/octet-stream").toMediaTypeOrNull())
            api.uploadInstrumentFile(
                auth,
                instrumentId.toString().toRequestBody(text),
                folderId.toString().toRequestBody(text),
                description.toRequestBody(text),
                file.annotationType.toRequestBody(text),
                "false".toRequestBody(text),
                digest.toRequestBody(text),
                file.name.toRequestBody(text),
                MultipartBody.Part.createFormData("file", file.name, body)
            )
        }
        return result.mapCatching { response ->
            if (response.instrumentAnnotationId == null) {
                throw IOException(response.warning ?: response.error ?: "The file was uploaded but not attached")
            }
        }
    }
}

val INSTRUMENT_FOLDER_ORDER = listOf("Manuals", "Certificates", "Maintenance")

internal suspend fun InstrumentManagementApi.allInstrumentFiles(auth: String, instrumentId: Long): List<InstrumentFileDto> {
    val files = mutableListOf<InstrumentFileDto>()
    var offset = 0
    while (true) {
        val page = instrumentFiles(auth, instrumentId, limit = 200, offset = offset)
        files += page.results.filter { it.instrument == instrumentId }
        offset += page.results.size
        if (page.next == null || page.results.isEmpty()) return files
    }
}
