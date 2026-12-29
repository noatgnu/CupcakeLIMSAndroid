package info.proteo.cupcakelims.asynctask.data

import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.AuthHeaders
import info.proteo.cupcakelims.core.network.safeApiCall
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

data class AsyncTaskPage(val count: Int, val tasks: List<AsyncTaskDto>)

@Singleton
class AsyncTaskRepository @Inject constructor(
    private val apiClientProvider: ApiClientProvider,
    private val okHttpClient: OkHttpClient,
    private val secureTokenStore: SecureTokenStore,
    private val knownInstanceStore: KnownInstanceStore
) {
    private suspend fun resolveBaseUrl(instanceId: String?): String? =
        instanceId?.let { id -> knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl }

    private fun authHeader(instanceId: String?): String? =
        secureTokenStore.deviceToken(instanceId)?.let { AuthHeaders.deviceToken(it) }

    private suspend fun <T> withApi(
        instanceId: String?,
        block: suspend (AsyncTaskApi, String) -> T
    ): Result<T> {
        val baseUrl = resolveBaseUrl(instanceId)
        val auth = authHeader(instanceId)
        if (baseUrl == null || auth == null) return Result.failure(ApiError.Transport(IOException("Not signed in")))
        val api = apiClientProvider.asyncTaskApi(baseUrl)
        return safeApiCall { block(api, auth) }
    }

    suspend fun listTasks(instanceId: String?, status: String? = null, limit: Int = 100): Result<AsyncTaskPage> =
        withApi(instanceId) { api, auth ->
            val page = api.listTasks(auth, status, limit, 0)
            AsyncTaskPage(page.count, page.results)
        }

    suspend fun cancelOrDelete(instanceId: String?, taskId: String): Result<Unit> =
        withApi(instanceId) { api, auth -> api.cancelTask(auth, taskId) }

    suspend fun cleanupCompleted(instanceId: String?): Result<Unit> =
        withApi(instanceId) { api, auth -> api.cleanupCompleted(auth) }

    suspend fun downloadUrl(instanceId: String?, taskId: String): Result<AsyncTaskDownloadUrlDto> =
        withApi(instanceId) { api, auth -> api.downloadUrl(auth, taskId) }

    suspend fun queueExcelExport(
        instanceId: String?,
        metadataTableId: Long,
        metadataColumnIds: List<Long>,
        sampleNumber: Int,
        includePools: Boolean
    ): Result<TaskCreateResponseDto> = withApi(instanceId) { api, auth ->
        api.queueExcelExport(auth, MetadataExportRequestDto(metadataTableId, metadataColumnIds, sampleNumber, includePools))
    }

    suspend fun queueSdrfExport(
        instanceId: String?,
        metadataTableId: Long,
        metadataColumnIds: List<Long>,
        sampleNumber: Int,
        includePools: Boolean,
        annotationTool: String? = null
    ): Result<TaskCreateResponseDto> = withApi(instanceId) { api, auth ->
        api.queueSdrfExport(
            auth,
            MetadataExportRequestDto(
                metadataTableId, metadataColumnIds, sampleNumber, includePools,
                includeAnnotationTool = annotationTool != null, annotationTool = annotationTool
            )
        )
    }

    suspend fun queueSdrfImport(
        instanceId: String?,
        metadataTableId: Long,
        fileName: String,
        fileBytes: ByteArray,
        replaceExisting: Boolean,
        importType: String
    ): Result<TaskCreateResponseDto> = withApi(instanceId) { api, auth ->
        val textPlain = "text/plain".toMediaType()
        api.queueSdrfImport(
            auth,
            MultipartBody.Part.createFormData(
                "file", fileName, fileBytes.toRequestBody("text/tab-separated-values".toMediaType())
            ),
            metadataTableId.toString().toRequestBody(textPlain),
            replaceExisting.toString().toRequestBody(textPlain),
            importType.toRequestBody(textPlain),
            "true".toRequestBody(textPlain),
            "false".toRequestBody(textPlain)
        )
    }

    suspend fun task(instanceId: String?, taskId: String): Result<AsyncTaskDetailDto> =
        withApi(instanceId) { api, auth -> api.getTask(auth, taskId) }

    suspend fun availableValidationSchemas(instanceId: String?): Result<List<ValidationSchemaDto>> =
        withApi(instanceId) { api, auth -> api.availableValidationSchemas(auth) }

    suspend fun queueTableValidation(
        instanceId: String?,
        request: TableValidationRequestDto
    ): Result<TaskCreateResponseDto> = withApi(instanceId) { api, auth -> api.queueTableValidation(auth, request) }

    suspend fun downloadResult(instanceId: String?, taskId: String, targetDir: File): Result<File> {
        val info = downloadUrl(instanceId, taskId).getOrElse { return Result.failure(it) }
        val fileName = sanitizeFileName(info.filename, taskId)
        return withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder().url(info.downloadUrl).build()
                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("Download failed with HTTP ${response.code}")
                    }
                    val body = response.body ?: throw IOException("Download returned no content.")
                    if (!targetDir.exists()) targetDir.mkdirs()
                    val target = File(targetDir, fileName)
                    body.byteStream().use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                    if (target.length() == 0L) {
                        target.delete()
                        throw IOException("The server returned an empty file.")
                    }
                    target
                }
            }
        }
    }

    private fun sanitizeFileName(raw: String?, taskId: String): String {
        val trimmed = raw?.substringAfterLast('/')?.substringAfterLast('\\')?.trim()
        if (trimmed.isNullOrEmpty()) return "$taskId.dat"
        return trimmed.replace(Regex("[^A-Za-z0-9._-]"), "_")
    }
}
