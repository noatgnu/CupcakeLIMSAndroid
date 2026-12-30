package info.proteo.cupcakelims

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.hilt.work.HiltWorkerFactory
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.bench.data.OnDeviceLanguageModel
import info.proteo.cupcakelims.bench.data.WakeWordDetector
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.OntologyPreferencesStore
import info.proteo.cupcakelims.data.backup.TutorialNotebook
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.protocol.data.ProtocolEntity
import info.proteo.cupcakelims.protocol.data.ProtocolSectionEntity
import info.proteo.cupcakelims.protocol.data.ProtocolStepEntity
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import info.proteo.cupcakelims.session.data.SessionEntity
import info.proteo.cupcakelims.session.ui.AudioRecorderDialog
import info.proteo.cupcakelims.transcription.data.Translator
import info.proteo.cupcakelims.wear.WatchSync
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import javax.inject.Inject

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class FossHiddenControlsTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val prepareStateRule = object : ExternalResource() {
        override fun before() {
            hiltRule.inject()
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            initializeTestWorkManager(context, workerFactory)
            runBlocking {
                if (knownInstanceStore.isTutorialActive()) {
                    instanceRepository.exitTutorial()
                }
                TutorialNotebook.clearProgress(context)
                ontologyPreferencesStore.markPreloadPromptAnswered()
                databaseProvider.deleteNotebookFiles(null)
                pendingStorage.removeContext(PendingAnnotationFileStorage.contextKey(null))
                instanceRepository.switchToStandalone()

                val db = databaseProvider.databaseFor(null)
                val now = System.currentTimeMillis()
                db.protocolDao().upsert(
                    ProtocolEntity(
                        clientId = PROTO_ID,
                        serverId = null,
                        protocolTitle = "FOSS Check Protocol",
                        protocolDescription = "Protocol for FOSS control visibility check",
                        isLocallyAuthored = true,
                        createdAt = now,
                        updatedAt = now
                    )
                )
                db.protocolSectionDao().upsert(
                    ProtocolSectionEntity(
                        clientId = SECTION_ID,
                        protocolClientId = PROTO_ID,
                        sectionDescription = "Prep",
                        order = 0
                    )
                )
                db.protocolStepDao().upsert(
                    ProtocolStepEntity(
                        clientId = STEP_ID,
                        sectionClientId = SECTION_ID,
                        stepDescription = "Mix sample gently",
                        order = 0,
                        stepDuration = 60
                    )
                )
                db.sessionDao().upsert(
                    SessionEntity(
                        clientId = SESSION_ID,
                        name = "FOSS Check Session",
                        enabled = true,
                        protocolClientIds = listOf(PROTO_ID),
                        createdAt = now
                    )
                )
            }
        }
    }

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var instanceRepository: InstanceRepository

    @Inject
    lateinit var knownInstanceStore: KnownInstanceStore

    @Inject
    lateinit var databaseProvider: CupcakeDatabaseProvider

    @Inject
    lateinit var pendingStorage: PendingAnnotationFileStorage

    @Inject
    lateinit var ontologyPreferencesStore: OntologyPreferencesStore

    @Inject
    lateinit var translator: Translator

    @Inject
    lateinit var watchSync: WatchSync

    @Inject
    lateinit var languageModel: OnDeviceLanguageModel

    @Inject
    lateinit var wakeWordDetector: WakeWordDetector

    @Test
    fun removedFeaturesHaveNoVisibleControlsAcrossSettingsLicensesSessionAndBench() {
        assertFalse(translator.isAvailable)
        assertFalse(watchSync.isAvailable)
        assertFalse(languageModel.isAvailable)
        assertFalse(wakeWordDetector.isAvailable)

        composeRule.onNodeWithTag("tab.more").await()
        runCatching { Espresso.closeSoftKeyboard() }
        composeRule.onNodeWithTag("tab.more").performClick()

        composeRule.onNodeWithText("Transcription").await().performScrollTo().performClick()
        composeRule.onNodeWithText("Bench Mode Narration").await().performScrollTo()
        composeRule.onNodeWithText("Enable Free-Form Multi-Entity Narration").await().performScrollTo()

        assertEquals(0, composeRule.onAllNodesWithText("Bench Mode Wake Word", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Offline Wake-Word Model", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("On-Device SLM Engine", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Download (~1.6 GB)", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Import Local MediaPipe Model", substring = true).fetchSemanticsNodes().size)

        composeRule.onNodeWithContentDescription("Back").performClick()

        composeRule.onNodeWithText("Help").await().performScrollTo().performClick()
        composeRule.onNodeWithTag("openSourceLicensesRow").await().performClick()
        composeRule.onNodeWithTag("openSourceLicenseList").await()

        composeRule.onNodeWithTag("openSourceLicenseSearchField").await().performTextInput("sherpa")
        runCatching { Espresso.closeSoftKeyboard() }
        composeRule.waitForIdle()
        assertEquals(
            0,
            composeRule.onAllNodesWithTag("openSourceLicenseRow_com.k2fsa.sherpa.onnx:sherpa-onnx").fetchSemanticsNodes().size
        )

        composeRule.onNodeWithTag("openSourceLicenseSearchField").performTextClearance()
        composeRule.onNodeWithTag("openSourceLicenseSearchField").performTextInput("onnxruntime")
        runCatching { Espresso.closeSoftKeyboard() }
        composeRule.waitForIdle()
        assertEquals(
            0,
            composeRule.onAllNodesWithTag("openSourceLicenseRow_com.microsoft.onnxruntime:onnxruntime").fetchSemanticsNodes().size
        )

        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithContentDescription("Back").performClick()

        composeRule.onNodeWithText("Sessions").await().performClick()
        composeRule.onNodeWithText("FOSS Check Session").await().performClick()

        composeRule.onNodeWithContentDescription("View options").await().performClick()
        composeRule.onNodeWithTag("hideScratchedToggle").await()
        assertEquals(0, composeRule.onAllNodesWithTag("pinSessionToWearToggle").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Pin to Wear OS watch", substring = true).fetchSemanticsNodes().size)
        Espresso.pressBack()
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Bench Mode").await().performClick()
        composeRule.onNodeWithContentDescription("Audio feedback").await().performClick()
        composeRule.onNodeWithText("Enable Free-Form Narration (Experimental)").await()
        assertEquals(0, composeRule.onAllNodesWithTag("benchMenuSyncWearButton").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Sync to Wear OS Watch", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Wake Word", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Free-Form SLM Narration", substring = true).fetchSemanticsNodes().size)
    }

    private fun SemanticsNodeInteraction.await(timeoutMillis: Long = 15_000): SemanticsNodeInteraction {
        composeRule.waitUntil(timeoutMillis) {
            runCatching { fetchSemanticsNode() }.isSuccess
        }
        return this
    }

    companion object {
        private const val PROTO_ID = "foss-test-protocol-1"
        private const val SECTION_ID = "foss-test-section-1"
        private const val STEP_ID = "foss-test-step-1"
        private const val SESSION_ID = "foss-test-session-1"
    }
}

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class FossTranslationHiddenTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    @Inject
    lateinit var translator: Translator

    @Test
    fun audioRecorderHidesTranslateSwitchWhenTranslatorUnavailable() {
        hiltRule.inject()
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.executeShellCommand("pm grant info.proteo.cupcakelims android.permission.RECORD_AUDIO")
        assertFalse(translator.isAvailable)

        composeRule.setContent {
            AudioRecorderDialog(
                onSave = { _, _, _ -> },
                onDismiss = {},
                spokenLanguageCode = "es-ES",
                transcribesOnDevice = true,
                translationAvailable = translator.isAvailable
            )
        }

        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithText("Record Audio").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(0, composeRule.onAllNodesWithTag("audio.translateToEnglish").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Also translate to English", substring = true).fetchSemanticsNodes().size)
    }
}
