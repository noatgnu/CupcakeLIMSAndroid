package info.proteo.cupcakelims.data.sync

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.KnownInstance
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SyncWorkerTest {

    private fun factoryFor(instanceRepository: InstanceRepository, syncCoordinator: SyncCoordinator) =
        object : WorkerFactory() {
            override fun createWorker(
                appContext: android.content.Context,
                workerClassName: String,
                workerParameters: WorkerParameters
            ): ListenableWorker? {
                if (workerClassName != SyncWorker::class.java.name) return null
                return SyncWorker(appContext, workerParameters, instanceRepository, syncCoordinator)
            }
        }

    private fun instanceRepositoryStub(): InstanceRepository = mockk {
        every { activeContext } returns flowOf(
            ActiveContext.Instance(KnownInstance(id = "test-instance", label = "Test", baseUrl = "http://example.invalid/"))
        )
    }

    @Test
    fun doWorkSucceedsWhenSyncCoordinatorSucceeds() = runTest {
        val syncCoordinator = mockk<SyncCoordinator> {
            coEvery { syncAll(any(), any()) } returns Unit
        }
        val worker = TestListenableWorkerBuilder<SyncWorker>(ApplicationProvider.getApplicationContext())
            .setWorkerFactory(factoryFor(instanceRepositoryStub(), syncCoordinator))
            .build()

        val result = worker.doWork()

        assertTrue(result is ListenableWorker.Result.Success)
    }

    @Test
    fun doWorkRetriesWhenSyncCoordinatorThrows() = runTest {
        val syncCoordinator = mockk<SyncCoordinator> {
            coEvery { syncAll(any(), any()) } throws java.io.IOException("network down")
        }
        val worker = TestListenableWorkerBuilder<SyncWorker>(ApplicationProvider.getApplicationContext())
            .setWorkerFactory(factoryFor(instanceRepositoryStub(), syncCoordinator))
            .build()

        val result = worker.doWork()

        assertTrue(result is ListenableWorker.Result.Retry)
    }

    @Test
    fun doWorkPassesThroughThePullAllFlagFromInputData() = runTest {
        val syncCoordinator = mockk<SyncCoordinator> {
            coEvery { syncAll(any(), true) } returns Unit
        }
        val worker = TestListenableWorkerBuilder<SyncWorker>(ApplicationProvider.getApplicationContext())
            .setWorkerFactory(factoryFor(instanceRepositoryStub(), syncCoordinator))
            .setInputData(androidx.work.workDataOf(SyncWorker.KEY_PULL_ALL to true))
            .build()

        val result = worker.doWork()

        assertTrue(result is ListenableWorker.Result.Success)
    }
}
