package info.proteo.cupcakelims.data.backup

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.AuthHeaders
import info.proteo.cupcakelims.core.network.safeApiCall
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.KnownInstance
import java.time.Instant
import java.time.OffsetDateTime
import javax.inject.Inject
import javax.inject.Singleton

class BackupReplayException(message: String) : Exception(message)

@Singleton
class BackupReplayRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val apiClientProvider: ApiClientProvider,
    private val instanceRepository: InstanceRepository
) {
    private val prefs by lazy { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }

    private fun api(instance: KnownInstance) = apiClientProvider.backupReplayApi(instance.baseUrl)

    private fun authorization(instance: KnownInstance): String =
        instanceRepository.deviceTokenFor(instance.id)?.let(AuthHeaders::deviceToken)
            ?: throw BackupReplayException("Sign in to ${instance.label} first, then check again.")

    suspend fun allowsApproval(instance: KnownInstance): Result<Boolean> =
        safeApiCall { api(instance).publicSiteConfig().allowsApproval }

    fun storedRequestId(restoredKey: String, instance: KnownInstance): Long? =
        prefs.getLong(key(restoredKey, instance), -1L).takeIf { it > 0 }

    fun clearStoredRequest(restoredKey: String, instance: KnownInstance) {
        prefs.edit().remove(key(restoredKey, instance)).apply()
    }

    suspend fun request(instance: KnownInstance, id: Long): Result<BackupReplayRequestDto> =
        runCatchingReplay { safeApiCall { api(instance).getRequest(authorization(instance), id) } }

    suspend fun createRequest(
        restoredKey: String,
        instance: KnownInstance,
        sourceUsername: String,
        operations: List<ReconciliationCandidateRow>,
        reason: String
    ): Result<BackupReplayRequestDto> = runCatchingReplay {
        safeApiCall {
            api(instance).createRequest(
                authorization(instance),
                CreateBackupReplayRequest(
                    sourceUsername = sourceUsername,
                    operationIds = operations.map { it.id },
                    operationSummary = operations.groupingBy { it.operation }.eachCount(),
                    reason = reason
                )
            )
        }.onSuccess { prefs.edit().putLong(key(restoredKey, instance), it.id).apply() }
    }

    suspend fun markUsed(instance: KnownInstance, id: Long): Result<BackupReplayRequestDto> = runCatchingReplay {
        safeApiCall { api(instance).markUsed(authorization(instance), id) }.recoverCatching { error ->
            if (error is ApiError.Http && (error.status == 409 || error.status == 404)) {
                throw BackupReplayException("The approval is no longer valid. It may have expired or been used already.")
            }
            throw error
        }
    }

    suspend fun lookupDeletedResources(items: List<DeletedResourceQuery>): List<DeletedResourceDto> {
        if (items.isEmpty()) return emptyList()
        val instance = (instanceRepository.currentContext() as? ActiveContext.Instance)?.instance ?: return emptyList()
        return runCatchingReplay {
            safeApiCall {
                api(instance).lookupDeletedResources(authorization(instance), DeletedResourceLookupRequest(items.take(200))).results
            }
        }.getOrDefault(emptyList())
    }

    suspend fun checkAvailability(instance: KnownInstance, items: List<DeletedResourceQuery>): Result<List<ResourceAvailabilityDto>> =
        runCatchingReplay {
            safeApiCall {
                val authorization = authorization(instance)
                items.distinct().chunked(200).flatMap { chunk ->
                    api(instance).checkAvailability(authorization, DeletedResourceLookupRequest(chunk)).results
                }
            }
        }

    private inline fun <T> runCatchingReplay(block: () -> Result<T>): Result<T> = try {
        block()
    } catch (e: BackupReplayException) {
        Result.failure(e)
    }

    private fun key(restoredKey: String, instance: KnownInstance) = "request.$restoredKey.${instance.id}"

    companion object {
        private const val PREFS = "backup_replay_requests"

        fun deletedAtMillis(deletion: DeletedResourceDto): Long? = parseMillis(deletion.deletedAt)

        fun parseMillis(value: String?): Long? {
            if (value == null) return null
            return runCatching { OffsetDateTime.parse(value).toInstant().toEpochMilli() }
                .recoverCatching { Instant.parse(value).toEpochMilli() }
                .getOrNull()
        }
    }
}
