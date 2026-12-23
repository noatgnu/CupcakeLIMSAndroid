package info.proteo.cupcakelims.downloads

import android.accessibilityservice.AccessibilityService
import androidx.hilt.work.HiltWorkerFactory
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import info.proteo.cupcakelims.MainActivity
import info.proteo.cupcakelims.initializeTestWorkManager
import info.proteo.cupcakelims.transcription.data.WhisperModelStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class DeviceDownloadQueueTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var queue: DownloadQueue

    @Inject
    lateinit var modelStore: WhisperModelStore

    private val variant by lazy { modelStore.variants.first { it.id == "tiny" } }
    private val request by lazy { modelStore.downloadRequest(variant) }

    @Before
    fun setUp() {
        hiltRule.inject()
        initializeTestWorkManager(InstrumentationRegistry.getInstrumentation().targetContext, workerFactory)
        queue.cancel(request.key)
        modelStore.delete(variant)
    }

    @After
    fun tearDown() {
        queue.cancel(request.key)
        modelStore.delete(variant)
    }

    private fun releaseConstraints() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val driver = WorkManagerTestInitHelper.getTestDriver(context) ?: return
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(DownloadQueue.workName(request.key)).get()
            .filter { !it.state.isFinished }
            .forEach { driver.setAllConstraintsMet(it.id) }
    }

    private suspend fun awaitDownload(timeoutMs: Long, condition: (DeviceDownload?) -> Boolean): DeviceDownload? =
        withTimeout(timeoutMs) {
            while (true) {
                val current = queue.observe().first().firstOrNull { it.key == request.key }
                if (condition(current)) return@withTimeout current
                delay(100)
            }
            @Suppress("UNREACHABLE_CODE")
            null
        }

    @Test
    fun aModelDownloadKeepsGoingInTheBackgroundAndResumesAfterAPause() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use {
            assertFalse(request.wifiOnly)
            queue.enqueue(request)
            releaseConstraints()
            awaitDownload(120_000) { it?.state == DeviceDownloadState.RUNNING && (it.fraction ?: 0f) >= 0.2f }

            InstrumentationRegistry.getInstrumentation().uiAutomation
                .performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)

            queue.pause(request.key)
            awaitDownload(30_000) { it?.state == DeviceDownloadState.PAUSED }
            val pausedBytes = queue.partialFile(request.key).length()
            assertTrue("partial file kept after pause", pausedBytes > 1_000_000)

            queue.resume(request.key)
            releaseConstraints()
            val resumed = awaitDownload(60_000) { it?.state == DeviceDownloadState.RUNNING && it.receivedBytes > 0 }
            assertTrue(
                "resumed at ${resumed?.receivedBytes} after pausing at $pausedBytes",
                (resumed?.receivedBytes ?: 0) >= pausedBytes
            )

            awaitDownload(300_000) { it == null && modelStore.isDownloaded(variant) }
            assertTrue(modelStore.isDownloaded(variant))
            assertFalse(queue.partialFile(request.key).exists())
            assertTrue(queue.request(request.key) == null)
        }
    }
}
