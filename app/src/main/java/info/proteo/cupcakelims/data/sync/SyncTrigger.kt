package info.proteo.cupcakelims.data.sync

import android.content.Context
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Enqueues one-shot sync work — the only way sync ever runs (doc 03 §1: no
 * periodic/background sync, purely event-driven on these specific triggers).
 */
@Singleton
class SyncTrigger @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun enqueue(pullAll: Boolean) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setInputData(workDataOf(SyncWorker.KEY_PULL_ALL to pullAll))
            .build()
        WorkManager.getInstance(context).enqueue(request)
    }
}
