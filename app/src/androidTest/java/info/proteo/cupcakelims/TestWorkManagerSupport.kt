package info.proteo.cupcakelims

import android.content.Context
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper

internal fun initializeTestWorkManager(context: Context, workerFactory: HiltWorkerFactory) {
    try {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setWorkerFactory(workerFactory).build()
        )
    } catch (e: IllegalStateException) {
        // Already initialized by an earlier test sharing this process.
    }
}
