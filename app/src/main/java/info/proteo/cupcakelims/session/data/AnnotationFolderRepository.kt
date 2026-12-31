package info.proteo.cupcakelims.session.data

import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.AuthHeaders
import info.proteo.cupcakelims.core.network.safeApiCall
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import kotlinx.coroutines.flow.first
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AnnotationFolderRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore
) {
    private suspend fun resolveBaseUrl(instanceId: String?): String? =
        instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }

    private fun authHeader(instanceId: String?): String? =
        secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }

    suspend fun listRootFolders(instanceId: String?, sessionServerId: Long): Result<List<AnnotationFolderDto>> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))
        val api = apiClientProvider.annotationFolderApi(baseUrl)

        return safeApiCall {
            val links = api.listSessionAnnotationFolders(auth, sessionServerId).results
            links.map { api.getFolder(auth, it.folder) }.filter { it.parentFolder == null }
        }
    }

    suspend fun createRootFolder(instanceId: String?, sessionServerId: Long, folderName: String): Result<AnnotationFolderDto> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))
        val api = apiClientProvider.annotationFolderApi(baseUrl)

        return safeApiCall {
            val folder = api.createFolder(auth, CreateAnnotationFolderRequest(folderName = folderName, parentFolder = null))
            api.attachSessionAnnotationFolder(auth, AttachSessionAnnotationFolderRequest(session = sessionServerId, folder = folder.id))
            folder
        }
    }

    suspend fun createSubfolder(instanceId: String?, parentFolderId: Long, folderName: String): Result<AnnotationFolderDto> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall {
            apiClientProvider.annotationFolderApi(baseUrl).createFolder(
                auth, CreateAnnotationFolderRequest(folderName = folderName, parentFolder = parentFolderId)
            )
        }
    }

    suspend fun getFolder(instanceId: String?, folderId: Long): Result<AnnotationFolderDto> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall { apiClientProvider.annotationFolderApi(baseUrl).getFolder(auth, folderId) }
    }

    suspend fun getFolderChildren(instanceId: String?, folderId: Long): Result<FolderChildrenResponse> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall { apiClientProvider.annotationFolderApi(baseUrl).getFolderChildren(auth, folderId) }
    }

    suspend fun renameFolder(instanceId: String?, folderId: Long, newName: String): Result<AnnotationFolderDto> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall {
            apiClientProvider.annotationFolderApi(baseUrl).renameFolder(auth, folderId, RenameAnnotationFolderRequest(newName))
        }
    }

    suspend fun moveFolder(
        instanceId: String?,
        sessionServerId: Long,
        folderId: Long,
        newParentFolderId: Long?
    ): Result<AnnotationFolderDto> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall {
            val api = apiClientProvider.annotationFolderApi(baseUrl)
            val links = api.listSessionAnnotationFolders(auth, sessionServerId, folderId).results
                .filter { it.session == sessionServerId && it.folder == folderId }
            if (newParentFolderId == null && links.isEmpty()) {
                api.attachSessionAnnotationFolder(auth, AttachSessionAnnotationFolderRequest(sessionServerId, folderId))
            }
            val moved = api.moveFolder(auth, folderId, MoveAnnotationFolderRequest(newParentFolderId))
            if (newParentFolderId != null) {
                links.forEach { api.detachSessionAnnotationFolder(auth, it.id) }
            }
            moved
        }
    }

    suspend fun deleteFolder(instanceId: String?, folderId: Long): Result<Unit> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall { apiClientProvider.annotationFolderApi(baseUrl).deleteFolder(auth, folderId) }
    }

    suspend fun createNote(instanceId: String?, folderId: Long, text: String): Result<FolderAnnotationDto> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))

        return safeApiCall {
            apiClientProvider.annotationFolderApi(baseUrl).createFolderAnnotation(
                auth, CreateFolderAnnotationRequest(annotation = text, annotationType = "text", folder = folderId)
            )
        }
    }
}
