package info.proteo.cupcakelims

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.hilt.work.HiltWorkerFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.data.backup.NotebookBackupPayload
import info.proteo.cupcakelims.data.backup.PortablePendingOperationV1
import info.proteo.cupcakelims.data.backup.RestoredNotebookMetadata
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import info.proteo.cupcakelims.session.data.SessionEntity
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class BackupManualStepsTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var knownInstanceStore: KnownInstanceStore

    @Inject
    lateinit var databaseProvider: CupcakeDatabaseProvider

    @Before
    fun setUp() {
        hiltRule.inject()
        initializeTestWorkManager(InstrumentationRegistry.getInstrumentation().targetContext, workerFactory)
    }

    @Test
    fun captureBackupManualSteps() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val restoredId = "22222222-2222-4222-8222-222222222222"
        val demoTimestamp = 1_797_168_000_000L

        runBlocking {
            knownInstanceStore.instances.first().forEach { knownInstanceStore.remove(it.id) }
            knownInstanceStore.restoredNotebooks.first().forEach { knownInstanceStore.removeRestored(it.id) }
            val knownInstance = KnownInstance(
                id = "11111111-1111-4111-8111-111111111111",
                label = "Lab Server",
                baseUrl = "https://lab.example.org/api/v1/",
                lastUsername = "researcher",
                lastSignedInAtEpochMillis = demoTimestamp
            )
            knownInstanceStore.addOrUpdate(knownInstance)

            val metadata = RestoredNotebookMetadata(
                id = restoredId,
                label = "Bench Run Backup",
                databaseFileName = "cupcake-restored-$restoredId.db",
                restoredAtEpochMillis = demoTimestamp,
                sourcePlatform = NotebookBackupPayload.Platform.Android,
                sourceAppVersion = "1.0.0",
                sourceSchemaVersion = "25",
                sourceBaseUrl = "https://lab.example.org/api/v1/",
                sourceUsername = "researcher",
                excludedAttachmentIds = listOf("55555555-5555-4555-8555-555555555551"),
                pausedPendingOperations = listOf(
                    PortablePendingOperationV1(
                        id = "33333333-3333-4333-8333-333333333331",
                        sourcePlatform = NotebookBackupPayload.Platform.Android,
                        operation = "createTextAnnotation",
                        targetKind = PortablePendingOperationV1.TargetKind.Local,
                        relatedId = "44444444-4444-4444-8444-444444444441",
                        payloadBase64 = null,
                        sourceState = PortablePendingOperationV1.SourceState.Pending,
                        dispatch = PortablePendingOperationV1.Dispatch.Paused,
                        retryCount = 0,
                        createdAtUnixMs = demoTimestamp,
                        sequence = "1"
                    ),
                    PortablePendingOperationV1(
                        id = "33333333-3333-4333-8333-333333333332",
                        sourcePlatform = NotebookBackupPayload.Platform.Apple,
                        operation = "createStepAnnotation",
                        targetKind = PortablePendingOperationV1.TargetKind.Local,
                        relatedId = "44444444-4444-4444-8444-444444444442",
                        payloadBase64 = null,
                        sourceState = PortablePendingOperationV1.SourceState.Pending,
                        dispatch = PortablePendingOperationV1.Dispatch.Paused,
                        retryCount = 0,
                        createdAtUnixMs = demoTimestamp + 1_000L,
                        sequence = "2"
                    )
                ),
                recordCounts = mapOf("sessions" to 1, "protocols" to 1, "annotations" to 2)
            )
            val summary = metadata.summary
            val restoredDb = databaseProvider.databaseFor(summary.storageKey)
            restoredDb.sessionDao().upsert(
                SessionEntity(
                    clientId = "66666666-6666-4666-8666-666666666661",
                    name = "Buffer Preparation Run 1",
                    enabled = true,
                    status = "active",
                    isLocallyAuthored = true,
                    createdAt = demoTimestamp
                )
            )
            val dbFile = context.getDatabasePath(summary.databaseFileName)
            metadata.save(dbFile)
            knownInstanceStore.addOrUpdateRestored(summary)
            knownInstanceStore.recordVerifiedBackup(
                PendingAnnotationFileStorage.contextKey(summary.storageKey),
                demoTimestamp
            )
            knownInstanceStore.setActiveRestored(restoredId)
        }

        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Bench Run Backup", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        if (composeRule.onAllNodesWithText("Restored Offline Notebooks").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithText("Bench Run Backup").performClick()
        }

        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Restored Offline:", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        Thread.sleep(600)
        composeRule.captureManualScreenshot(
            "steps-android",
            "backup-01-restored-banner",
            "A restored offline notebook opens isolated with a banner confirming nothing is sent to a server.",
            fullWindow = true
        )

        composeRule.onNodeWithText("More").performClick()
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithText("Backup & Restore").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Backup & Restore").performScrollTo().performClick()
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithText("Active Restored Offline Notebook").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        Thread.sleep(500)
        composeRule.captureManualScreenshot(
            "steps-android",
            "backup-02-settings",
            "More > Settings > Backup & Restore shows active restored metadata, excluded attachments, paused changes, export, and recovery controls.",
            fullWindow = true
        )

        composeRule.onNodeWithText("Reconnect & Reconcile with Server").performScrollTo().performClick()
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithText("Verified: matches source server and account.", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        Thread.sleep(500)
        composeRule.captureManualScreenshot(
            "steps-android",
            "backup-05-reconcile-sheet",
            "Reconnect & Reconcile verifies server identity and lets you review, select, or discard each paused operation.",
            fullWindow = true
        )
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()
        Thread.sleep(300)

        composeRule.onNodeWithText("Export Encrypted Backup").performScrollTo().performClick()
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithText("Create & Verify").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        Thread.sleep(500)
        composeRule.captureManualScreenshot(
            "steps-android",
            "backup-03-export-sheet",
            "Export Encrypted Backup asks for a passphrase and verifies decryption and SHA-256 hashes before saving off-device.",
            fullWindow = true
        )
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()
        Thread.sleep(300)

        composeRule.onNodeWithText("Restore from .cupcakebackup File").performScrollTo().performClick()
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithText("Restore Encrypted Backup").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        Thread.sleep(500)
        composeRule.captureManualScreenshot(
            "steps-android",
            "backup-04-restore-sheet",
            "Restore Encrypted Backup opens a .cupcakebackup file as a separate offline notebook without touching existing data.",
            fullWindow = true
        )
        composeRule.onNodeWithText("Cancel").performClick()

        val screenshotsDir = File(context.getExternalFilesDir(null), "manual_screenshots")
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.executeShellCommand("rm -rf /sdcard/manual_screenshots_backup")
        device.executeShellCommand("cp -r ${screenshotsDir.absolutePath} /sdcard/manual_screenshots_backup")
    }
}
