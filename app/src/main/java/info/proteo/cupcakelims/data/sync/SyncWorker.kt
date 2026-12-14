package info.proteo.cupcakelims.data.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.ActiveContext
import kotlinx.coroutines.flow.first

@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val instanceRepository: InstanceRepository,
    private val syncCoordinator: SyncCoordinator
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val pullAll = inputData.getBoolean(KEY_PULL_ALL, false)
        val active = instanceRepository.activeContext.first()
        if (active is ActiveContext.Restored || active is ActiveContext.Tutorial) return Result.success()
        val instanceId = (active as? ActiveContext.Instance)?.instance?.id
        return try {
            syncCoordinator.syncAll(instanceId, pullAll)
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val KEY_PULL_ALL = "pullAll"
    }
}
