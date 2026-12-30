package info.proteo.cupcakelims

import android.util.Base64
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.printToLog
import androidx.compose.ui.test.swipeRight
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.hilt.work.HiltWorkerFactory
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.OntologyPreferencesStore
import info.proteo.cupcakelims.data.backup.TutorialNotebook
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.protocol.data.ProtocolEntity
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import info.proteo.cupcakelims.session.ui.AnnotationTestMediaHook
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import java.util.UUID
import javax.inject.Inject

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class TutorialFlowUITest {

    private data class NotebookCounts(
        val protocols: Int,
        val sessions: Int,
        val annotations: Int,
        val projects: Int,
        val jobs: Int,
        val storedReagents: Int
    )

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
                databaseProvider.deleteNotebookFiles(TutorialNotebook.STORAGE_KEY)
                pendingStorage.removeContext(TutorialNotebook.attachmentContextKey())
                databaseProvider.deleteNotebookFiles(null)
                pendingStorage.removeContext(PendingAnnotationFileStorage.contextKey(null))
                instanceRepository.switchToStandalone()
                val db = databaseProvider.databaseFor(null)
                val now = System.currentTimeMillis()
                db.protocolDao().upsert(
                    ProtocolEntity(
                        clientId = UUID.randomUUID().toString(),
                        serverId = null,
                        protocolTitle = USER_PROTOCOL_TITLE,
                        protocolDescription = "User local protocol",
                        isLocallyAuthored = true,
                        createdAt = now,
                        updatedAt = now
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

    @Before
    fun setUp() {
        AnnotationTestMediaHook.photoBytes = Base64.decode(SAMPLE_PHOTO_BASE64, Base64.DEFAULT)
    }

    @After
    fun tearDown() {
        AnnotationTestMediaHook.photoBytes = null
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        runBlocking {
            if (knownInstanceStore.isTutorialActive()) {
                instanceRepository.exitTutorial()
            }
            TutorialNotebook.clearProgress(context)
            databaseProvider.deleteNotebookFiles(TutorialNotebook.STORAGE_KEY)
            pendingStorage.removeContext(TutorialNotebook.attachmentContextKey())
        }
    }

    @Test
    fun runASessionTutorialEndToEnd() {
        val beforeCounts = captureStandaloneCounts()
        assertEquals(NotebookCounts(1, 0, 0, 0, 0, 0), beforeCounts)

        openTutorialsFromSettings()
        composeRule.captureManualScreenshot(
            lineup = "steps-tutorials",
            name = "tutorial-list",
            caption = "Tutorials are grouped by topic, with each one's status and estimated time."
        )
        composeRule.onNodeWithTag("tutorialStartButton_run-a-session").await().performClick()

        composeRule.onNodeWithTag("tutorialNotebookBanner").await().assertIsDisplayed()
        awaitStepTitle("Open the Rab10 protocol")

        composeRule.onNodeWithTag("protocolListItem_$RAB10_PROTOCOL_ID").await().performClick()

        awaitStepTitle("Start a new session")
        composeRule.captureManualScreenshot(
            lineup = "steps-tutorials",
            name = "tutorial-start-session",
            caption = "The callout guides you to start a session from the sample protocol."
        )
        composeRule.onNodeWithTag("protocol.startSession").await().performClick()
        composeRule.onNodeWithTag("protocol.startSession.confirm").await().performClick()

        awaitStepTitle("Add a text note")
        composeRule.onNodeWithTag("session.addTextNote").await().performClick()
        composeRule.onNodeWithText("Text note").await().performClick()
        composeRule.onNode(hasSetTextAction()).await().performTextInput("Overnight culture inoculated.")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithText("Save").await().performClick()

        awaitStepTitle("Attach a photo")
        composeRule.onNodeWithTag("session.addTextNote").await().performClick()
        composeRule.onNodeWithText("Photo").await().performClick()

        awaitStepTitle("Start the step timer")
        val timerTag = "session.stepTimer.$TIMED_STEP_ID"
        composeRule.onNode(hasText("Start Timer") and hasAnyAncestor(hasTestTag(timerTag)))
            .await()
            .performScrollTo()
            .performClick()

        awaitStepTitle("Pause the step timer")
        composeRule.onNode(hasText("Stop") and hasAnyAncestor(hasTestTag(timerTag)))
            .await()
            .performScrollTo()
            .performClick()

        awaitStepTitle("Inspect an in-progress session")
        navigateBackToMainTabs()
        clickTab("tab.sessions")
        composeRule.onNode(hasText(SEEDED_SESSION_NAME) and !hasTestTag("tutorialStepBody"))
            .await()
            .performClick()

        composeRule.onNodeWithTag("tutorialCompleteTitle").await().assertIsDisplayed()
        composeRule.onNodeWithTag("tutorialFinishBackToNotebookButton").await().performClick()

        assertReturnedToStandalone(beforeCounts)
        openTutorialsFromSettings()
        composeRule.onNodeWithTag("tutorialStatus_run-a-session").await().assertTextEquals("Completed")
    }

    @Test
    fun useAReagentTutorialEndToEnd() {
        val beforeCounts = captureStandaloneCounts()
        assertEquals(NotebookCounts(1, 0, 0, 0, 0, 0), beforeCounts)

        openTutorialsFromSettings()
        startTutorial("use-a-reagent")

        awaitStepTitle("Open storage")
        dismissKeyboardIfOpen()
        clickTab("tab.storage")

        awaitStepTitle("Open -20°C Freezer")
        composeRule.onNodeWithTag("storage.location.900000002").await().performClick()

        awaitStepTitle("Open Kanamycin Monosulphate")
        composeRule.onNodeWithTag("storage.reagent.$KANAMYCIN_REAGENT_ID").await().performClick()

        awaitStepTitle("Record a Reserve action")
        composeRule.onNodeWithTag("reagent.recordAction").await().performScrollTo().performClick()
        composeRule.onNode(hasText("Reserve") and hasClickAction()).await().performClick()
        composeRule.onNode(hasSetTextAction() and hasText("Quantity")).await().performTextInput("2")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithText("Save").await().performClick()

        awaitStepTitle("See where it is used in the protocol")
        navigateBackToMainTabs()
        clickTab("tab.protocols")
        composeRule.onNodeWithTag("protocolListItem_$RAB10_PROTOCOL_ID").await().performClick()
        composeRule.onNode(hasText("Overnight culture") and !hasTestTag("tutorialStepBody"))
            .await()
            .performClick()

        composeRule.onNodeWithTag("tutorialCompleteTitle").await().assertIsDisplayed()
        composeRule.onNodeWithTag("tutorialFinishBackToNotebookButton").await().performClick()

        assertReturnedToStandalone(beforeCounts)
        openTutorialsFromSettings()
        assertTutorialCompleted("use-a-reagent")
    }

    @Test
    fun projectAndJobTutorialEndToEnd() {
        val beforeCounts = captureStandaloneCounts()
        assertEquals(NotebookCounts(1, 0, 0, 0, 0, 0), beforeCounts)

        openTutorialsFromSettings()
        startTutorial("project-and-job")

        completeProjectAndJobSteps()

        composeRule.onNodeWithTag("tutorialCompleteTitle").await().assertIsDisplayed()
        composeRule.onNodeWithTag("tutorialFinishBackToNotebookButton").await().performClick()

        assertReturnedToStandalone(beforeCounts)
        openTutorialsFromSettings()
        assertTutorialCompleted("project-and-job")
    }

    @Test
    fun templateReagentsTutorialEndToEnd() {
        val beforeCounts = captureStandaloneCounts()
        assertEquals(NotebookCounts(1, 0, 0, 0, 0, 0), beforeCounts)

        openTutorialsFromSettings()
        startTutorial("template-reagents")

        awaitStepTitle("Open the Rab10 protocol")
        composeRule.onNodeWithTag("protocolListItem_$RAB10_PROTOCOL_ID").await().performClick()

        awaitStepTitle("Open the Phosphorylation section")
        composeRule.onNodeWithTag("protocol.section.$PHOSPHORYLATION_SECTION_ID").await().performClick()

        awaitStepTitle("Scale a reaction reagent")
        composeRule.captureManualScreenshot(
            lineup = "steps-tutorials",
            name = "tutorial-template-reagents",
            caption = "Dynamic reagent badges in Phosphorylation step 1 during the template reagents tutorial."
        )
        composeRule.onNodeWithTag("step.reagent.$HIS_MST3_STEP_REAGENT_ID")
            .await()
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("editReagentScaleFactorField").await().performTextClearance()
        composeRule.onNodeWithTag("editReagentScaleFactorField").performTextInput("2")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithTag("saveStepReagentButton").await().performClick()

        awaitStepTitle("Attach a reagent to Quality control")
        composeRule.onNode(hasText("×2 = 8 mg", substring = true)).await().assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Back").await().performClick()
        composeRule.onNodeWithTag("protocol.section.$QUALITY_CONTROL_SECTION_ID").await().performClick()
        composeRule.onNodeWithTag("step.actions.$QUALITY_CONTROL_STEP1_ID").await().performClick()
        composeRule.onNodeWithText("Attach reagent").await().performClick()
        composeRule.onNodeWithTag("reagentNameField").await().performTextInput("Instant Blue")
        composeRule.onNode(hasSetTextAction() and hasText("Unit")).await().performTextInput("mL")
        composeRule.onNode(hasSetTextAction() and hasText("Quantity")).await().performTextInput("20")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithTag("attachReagentButton").await().performClick()

        awaitStepTitle("Insert a dynamic reagent token")
        composeRule.onNodeWithTag("step.actions.$QUALITY_CONTROL_STEP1_ID").await().performClick()
        composeRule.onNodeWithText("Edit step").await().performClick()
        composeRule.onNodeWithTag("insertReagentTokenButton").await().performClick()
        composeRule.onNodeWithTag("reagentTokenOption_Quantity").await().performClick()
        dismissKeyboardIfOpen()
        composeRule.onNodeWithText("Save").await().performClick()

        awaitStepTitle("Dynamic badges across Cupcake")
        composeRule.onNodeWithTag("tutorialNextButton").await().performClick()

        composeRule.onNodeWithTag("tutorialCompleteTitle").await().assertIsDisplayed()
        composeRule.onNodeWithTag("tutorialFinishBackToNotebookButton").await().performClick()

        assertReturnedToStandalone(beforeCounts)
        openTutorialsFromSettings()
        assertTutorialCompleted("template-reagents")
    }

    @Test
    fun authorAProtocolTutorialEndToEnd() {
        val beforeCounts = captureStandaloneCounts()
        assertEquals(NotebookCounts(1, 0, 0, 0, 0, 0), beforeCounts)

        openTutorialsFromSettings()
        startTutorial("author-a-protocol")

        awaitStepTitle("Create a new protocol")
        composeRule.onNodeWithTag("newProtocolButton").await().performClick()
        composeRule.onNode(hasSetTextAction() and hasText("Title")).await().performTextInput("Buffer Preparation")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithText("Create").await().performClick()

        awaitStepTitle("Add a section")
        composeRule.onNode(hasText("Buffer Preparation") and !hasTestTag("tutorialStepBody")).await().performClick()
        composeRule.onNodeWithTag("protocol.addSection").await().performClick()
        composeRule.onNode(hasSetTextAction() and hasText("Description")).await().performTextInput("Prepare buffer")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithText("Add").await().performClick()

        awaitStepTitle("Add a timed step")
        composeRule.onNode(hasText("Prepare buffer") and !hasTestTag("tutorialStepBody")).await().performClick()
        composeRule.onNodeWithTag("section.addStep").await().performClick()
        composeRule.onNode(hasSetTextAction() and hasText("Description")).await().performTextInput("Dissolve Tris in water")
        composeRule.onNodeWithTag("stepDurationMinutes").await().performTextInput("15")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithText("Add").await().performClick()

        awaitStepTitle("Attach a reagent to the step")
        composeRule.onNodeWithContentDescription("Step actions").await().performClick()
        composeRule.onNodeWithText("Attach reagent").await().performClick()
        composeRule.onNodeWithTag("reagentNameField").await().performTextInput("Tris")
        composeRule.onNode(hasSetTextAction() and hasText("Unit")).await().performTextInput("g")
        composeRule.onNode(hasSetTextAction() and hasText("Quantity")).await().performTextInput("12")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithTag("attachReagentButton").await().performClick()

        composeRule.onNodeWithTag("tutorialCompleteTitle").await().assertIsDisplayed()
        composeRule.onNodeWithTag("tutorialFinishBackToNotebookButton").await().performClick()

        assertReturnedToStandalone(beforeCounts)
        openTutorialsFromSettings()
        assertTutorialCompleted("author-a-protocol")
    }

    @Test
    fun benchModeTutorialEndToEnd() {
        val beforeCounts = captureStandaloneCounts()
        assertEquals(NotebookCounts(1, 0, 0, 0, 0, 0), beforeCounts)

        openTutorialsFromSettings()
        startTutorial("bench-mode")

        awaitStepTitle("Open Rab10 Prep, Batch 12")
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithTag("tutorialStartButton_run-a-session").fetchSemanticsNodes().isEmpty()
        }
        composeRule.waitForIdle()
        clickTab("tab.sessions")
        composeRule.onNode(hasText(SEEDED_SESSION_NAME) and !hasTestTag("tutorialStepBody")).await().performClick()

        awaitStepTitle("Open Bench Mode")
        composeRule.onNodeWithTag("session.openBenchMode").await().performClick()

        awaitStepTitle("Log a note by command")
        composeRule.onNodeWithTag("benchCommandField").await().performTextInput("note Culture looks clear")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithText("Run").await().performClick()

        awaitStepTitle("Advance and start the timer")
        composeRule.onNodeWithTag("bench.nextStep").await().performClick()
        composeRule.onNodeWithText("Resume").await().performClick()

        awaitStepTitle("Sensors, OCR, and wearables")
        composeRule.onNodeWithTag("tutorialNextButton").await().performClick()

        composeRule.onNodeWithTag("tutorialCompleteTitle").await().assertIsDisplayed()
        composeRule.onNodeWithTag("tutorialFinishBackToNotebookButton").await().performClick()

        assertReturnedToStandalone(beforeCounts)
        openTutorialsFromSettings()
        assertTutorialCompleted("bench-mode")
    }

    @Test
    fun labAnnotationsTutorialEndToEnd() {
        val beforeCounts = captureStandaloneCounts()
        assertEquals(NotebookCounts(1, 0, 0, 0, 0, 0), beforeCounts)

        openTutorialsFromSettings()
        startTutorial("lab-annotations")

        awaitStepTitle("Open Rab10 Prep, Batch 12")
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithTag("tutorialStartButton_run-a-session").fetchSemanticsNodes().isEmpty()
        }
        composeRule.waitForIdle()
        clickTab("tab.sessions")
        composeRule.onNode(hasText(SEEDED_SESSION_NAME) and !hasTestTag("tutorialStepBody")).await().performClick()

        awaitStepTitle("Save a Calculator annotation")
        composeRule.onNodeWithTag("session.addTextNote").await().performClick()
        composeRule.onNodeWithText("Calculator").await().performClick()
        composeRule.onNodeWithText("3").await().performClick()
        composeRule.onNodeWithText("×").await().performClick()
        composeRule.onNodeWithText("2").await().performClick()
        composeRule.onNodeWithText("=").await().performClick()
        composeRule.onNodeWithText("Save").await().performClick()

        awaitStepTitle("Save a Molarity calculation")
        composeRule.onNodeWithTag("session.addTextNote").await().performScrollTo().performClick()
        composeRule.onNodeWithText("Molarity calculator").await().performClick()
        composeRule.onNode(hasSetTextAction() and hasText("Concentration")).await().performTextInput("50")
        composeRule.onNode(hasSetTextAction() and hasText("Volume")).await().performTextInput("100")
        composeRule.onNode(hasSetTextAction() and hasText("Molecular Weight (g/mol)")).await().performTextInput("121.14")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithText("Calculate").await().performScrollTo().performClick()
        composeRule.onNodeWithText("Save").await().performClick()

        awaitStepTitle("Scratch a note for the audit trail")
        composeRule.onNodeWithTag("annotationActions_$SEEDED_TEXT_ANNOTATION_ID")
            .await()
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithText("Scratch").await().performClick()

        awaitStepTitle("Complete experimental records")
        composeRule.onNodeWithTag("tutorialNextButton").await().performClick()

        composeRule.onNodeWithTag("tutorialCompleteTitle").await().assertIsDisplayed()
        composeRule.onNodeWithTag("tutorialFinishBackToNotebookButton").await().performClick()

        assertReturnedToStandalone(beforeCounts)
        openTutorialsFromSettings()
        assertTutorialCompleted("lab-annotations")
    }

    @Test
    fun scanAReagentTutorialEndToEnd() {
        val beforeCounts = captureStandaloneCounts()
        assertEquals(NotebookCounts(1, 0, 0, 0, 0, 0), beforeCounts)

        openTutorialsFromSettings()
        startTutorial("scan-a-reagent")

        awaitStepTitle("Open storage")
        clickTab("tab.storage")

        awaitStepTitle("Scan a labelled bottle")
        scanSimulatedLabel("CUP-KAN-0001")

        awaitStepTitle("Search by barcode")
        composeRule.onNodeWithTag("tutorialNextButton").await().performClick()

        awaitStepTitle("Link a new label")
        composeRule.onNodeWithContentDescription("Back").await().performClick()
        scanSimulatedLabel("CUP-NEW-0001")
        composeRule.onNodeWithText("Bind Existing").await().performClick()
        val bindSearch = hasSetTextAction() and hasText("Search stored reagents")
        composeRule.onNode(bindSearch).await().performTextInput("SOC")
        dismissKeyboardIfOpen()
        composeRule.onNode(hasText("SOC Medium") and hasClickAction()).await().performClick()

        awaitStepTitle("Scanning many bottles")
        composeRule.onNodeWithTag("tutorialNextButton").await().performClick()

        composeRule.onNodeWithTag("tutorialCompleteTitle").await().assertIsDisplayed()
        composeRule.onNodeWithTag("tutorialFinishBackToNotebookButton").await().performClick()

        assertReturnedToStandalone(beforeCounts)
        openTutorialsFromSettings()
        assertTutorialCompleted("scan-a-reagent")
    }

    @Test
    fun backUpYourNotebookTutorialEndToEnd() {
        val beforeCounts = captureStandaloneCounts()
        assertEquals(NotebookCounts(1, 0, 0, 0, 0, 0), beforeCounts)

        openTutorialsFromSettings()
        startTutorial("back-up-your-notebook")

        awaitStepTitle("Where backups live")
        clickTab("tab.more")
        composeRule.onNodeWithText("Backup & Restore").await().performScrollTo().performClick()

        awaitStepTitle("Export an encrypted backup")
        composeRule.onNodeWithTag("backup.export").await().performScrollTo().assertIsEnabled().performClick()
        composeRule.onNodeWithTag("exportPassphraseField").await().performTextInput("tutorial-pass")
        composeRule.onNodeWithTag("exportConfirmPassphraseField").await().performTextInput("tutorial-pass")
        dismissKeyboardIfOpen()
        composeRule.onNodeWithTag("beginExportBackupButton").await().performClick()
        composeRule.onNodeWithTag("exportBackupDoneButton").await()
        composeRule.onNodeWithText("encrypted with your passphrase and verified", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("exportBackupDoneButton").performClick()

        awaitStepTitle("Keep the passphrase safe")
        composeRule.onNodeWithTag("tutorialNextButton").await().performClick()

        awaitStepTitle("Restoring a backup")
        composeRule.onNodeWithContentDescription("Back").await().performClick()
        composeRule.onNodeWithTag("tutorialNextButton").await().performClick()

        composeRule.onNodeWithTag("tutorialCompleteTitle").await().assertIsDisplayed()
        composeRule.onNodeWithTag("tutorialFinishBackToNotebookButton").await().performClick()

        assertReturnedToStandalone(beforeCounts)
        openTutorialsFromSettings()
        assertTutorialCompleted("back-up-your-notebook")
    }

    private fun scanSimulatedLabel(barcode: String) {
        composeRule.onNodeWithTag("storage.scanBarcode").await().performClick()
        composeRule.onNodeWithText("Scan Single Barcode").await().performClick()
        composeRule.onNodeWithTag("tutorialSimulatedLabel_$barcode").await().performClick()
    }

    @Test
    fun manageInventoryTutorialEndToEnd() {
        val beforeCounts = captureStandaloneCounts()
        assertEquals(NotebookCounts(1, 0, 0, 0, 0, 0), beforeCounts)

        openTutorialsFromSettings()
        startTutorial("manage-inventory")

        awaitStepTitle("Open storage")
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithTag("tutorialStartButton_run-a-session").fetchSemanticsNodes().isEmpty()
        }
        composeRule.waitForIdle()
        clickTab("tab.storage")

        awaitStepTitle("Open Cold Room Shelf A")
        composeRule.onNodeWithTag("storage.location.900000001").await().performClick()

        awaitStepTitle("Add a new stored reagent")
        composeRule.onNodeWithTag("storage.addReagent").await().performClick()
        composeRule.onNode(hasSetTextAction() and hasText("Reagent Name")).await().performTextInput("Imidazole")
        composeRule.onNode(hasSetTextAction() and hasText("Quantity")).await().performTextInput("250")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithText("Add").await().performScrollTo().performClick()

        awaitStepTitle("Open LB Broth Medium")
        composeRule.onNodeWithTag("storage.reagent.$LB_BROTH_REAGENT_ID").await().performClick()

        awaitStepTitle("Record an Add restock action")
        composeRule.onNodeWithTag("reagent.recordAction").await().performScrollTo().performClick()
        composeRule.onNode(hasText("Add") and hasClickAction()).await().performClick()
        composeRule.onNode(hasSetTextAction() and hasText("Quantity")).await().performTextInput("100")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithText("Save").await().performClick()

        awaitStepTitle("Barcodes, QR labels, and alerts")
        composeRule.onNodeWithTag("tutorialNextButton").await().performClick()

        composeRule.onNodeWithTag("tutorialCompleteTitle").await().assertIsDisplayed()
        composeRule.onNodeWithTag("tutorialFinishBackToNotebookButton").await().performClick()

        assertReturnedToStandalone(beforeCounts)
        openTutorialsFromSettings()
        assertTutorialCompleted("manage-inventory")
    }

    @Test
    fun benchModeCommandsTutorialEndToEnd() {
        val beforeCounts = captureStandaloneCounts()
        assertEquals(NotebookCounts(1, 0, 0, 0, 0, 0), beforeCounts)

        openTutorialsFromSettings()
        startTutorial("bench-mode-commands")

        awaitStepTitle("Open Rab10 Prep, Batch 12")
        clickTab("tab.sessions")
        composeRule.onNode(hasText(SEEDED_SESSION_NAME) and !hasTestTag("tutorialStepBody") and !hasTestTag("tutorialStepTitle"))
            .await()
            .performClick()

        awaitStepTitle("Open Bench Mode")
        composeRule.onNodeWithTag("session.openBenchMode").await().performClick()

        awaitStepTitle("Log a measurement to Bench Values")
        runBenchCommandAndConfirm("set pH to 7.4")

        awaitStepTitle("Reserve reagent stock by command")
        runBenchCommandAndConfirm("reserve 10 mL LB Broth")

        awaitStepTitle("Log a protocol variation")
        runBenchCommandAndConfirm("variation Incubated at 30 C")

        awaitStepTitle("Undo, wake word, and narration")
        composeRule.onNodeWithTag("tutorialNextButton").await().performClick()

        composeRule.onNodeWithTag("tutorialCompleteTitle").await().assertIsDisplayed()
        composeRule.onNodeWithTag("tutorialFinishBackToNotebookButton").await().performClick()

        assertReturnedToStandalone(beforeCounts)
        openTutorialsFromSettings()
        assertTutorialCompleted("bench-mode-commands")
    }

    @Test
    fun findYourWayAroundTutorialEndToEnd() {
        val beforeCounts = captureStandaloneCounts()
        assertEquals(NotebookCounts(1, 0, 0, 0, 0, 0), beforeCounts)

        openTutorialsFromSettings()
        startTutorial("find-your-way-around")

        awaitStepTitle("Welcome to the practice notebook")
        composeRule.onNodeWithTag("tutorialNextButton").await().performClick()

        awaitStepTitle("Open Sessions")
        dismissKeyboardIfOpen()
        clickTab("tab.sessions")

        awaitStepTitle("Open storage")
        clickTab("tab.storage")

        awaitStepTitle("Open Jobs")
        clickTab("tab.jobs")

        awaitStepTitle("Back to Protocols")
        clickTab("tab.protocols")

        awaitStepTitle("Settings and Help")
        composeRule.onNodeWithTag("tutorialNextButton").await().performClick()

        composeRule.onNodeWithTag("tutorialCompleteTitle").await().assertIsDisplayed()
        composeRule.onNodeWithTag("tutorialFinishBackToNotebookButton").await().performClick()

        assertReturnedToStandalone(beforeCounts)
        openTutorialsFromSettings()
        assertTutorialCompleted("find-your-way-around")
    }

    @Test
    fun openSourceLicensesListedInHelp() {
        composeRule.onNodeWithTag("tab.more").await()
        Espresso.closeSoftKeyboard()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tab.more").performClick()
        composeRule.onNodeWithText("Help").await().performScrollTo().performClick()
        composeRule.onNodeWithTag("openSourceLicensesRow").await().performClick()
        composeRule.onNodeWithTag("openSourceLicenseList").await()
        composeRule.captureManualScreenshot(
            lineup = "steps-help",
            name = "open-source-licenses",
            caption = "Open Source Licenses lists every library Cupcake is built with and its license."
        )

        if (BuildConfig.FLAVOR == "play") {
            composeRule.onNodeWithTag("openSourceLicenseSearchField").await().performTextInput("sherpa")
            dismissKeyboardIfOpen()
            composeRule.onNodeWithTag("openSourceLicenseRow_com.k2fsa.sherpa.onnx:sherpa-onnx").await().performClick()
            composeRule.onNodeWithTag("openSourceLicenseDetail").await()
            composeRule.onNode(hasText("Apache License 2.0")).await().assertIsDisplayed()
            composeRule.onNode(hasText("TERMS AND CONDITIONS", substring = true)).await()
            composeRule.captureManualScreenshot(
                lineup = "steps-help",
                name = "open-source-license-detail",
                caption = "Each library shows its version, authors, and the full license text."
            )
        }
    }

    @Test
    fun editAProtocolTutorialEndToEnd() {
        val beforeCounts = captureStandaloneCounts()
        assertEquals(NotebookCounts(1, 0, 0, 0, 0, 0), beforeCounts)

        openTutorialsFromSettings()
        startTutorial("edit-a-protocol")

        awaitStepTitle("Open the Rab10 protocol")
        composeRule.onNodeWithTag("protocolListItem_$RAB10_PROTOCOL_ID").await().performClick()

        awaitStepTitle("Rename a section")
        val sectionRow = hasTestTag("protocol.section.$SIZE_EXCLUSION_SECTION_ID")
        composeRule.onNode(hasScrollAction() and hasAnyDescendant(sectionRow)).await().performScrollToNode(sectionRow)
        composeRule.onNode(hasContentDescription("Section actions") and hasAnyAncestor(sectionRow)).await().performClick()
        composeRule.onNodeWithText("Edit section").await().performClick()
        val sectionField = hasSetTextAction() and hasText("Description")
        composeRule.onNode(sectionField).await().performTextClearance()
        composeRule.onNode(sectionField).performTextInput("Monomer isolation")
        dismissKeyboardIfOpen()
        composeRule.onNodeWithText("Save").await().performClick()

        awaitStepTitle("Open Monomer isolation")
        composeRule.onNodeWithTag("protocol.section.$SIZE_EXCLUSION_SECTION_ID").await().performClick()

        awaitStepTitle("Time the column run")
        composeRule.onNodeWithTag("step.actions.$SIZE_EXCLUSION_STEP_2_ID").await().performScrollTo().performClick()
        composeRule.onNodeWithText("Edit step").await().performClick()
        listOf("stepDurationDays", "stepDurationHours", "stepDurationMinutes", "stepDurationSeconds").forEach { tag ->
            composeRule.onNodeWithTag(tag).await().performTextClearance()
        }
        composeRule.onNodeWithTag("stepDurationMinutes").performTextInput("90")
        dismissKeyboardIfOpen()
        composeRule.onNodeWithText("Save").await().performClick()

        awaitStepTitle("How edits are saved")
        composeRule.onNodeWithTag("tutorialNextButton").await().performClick()

        composeRule.onNodeWithTag("tutorialCompleteTitle").await().assertIsDisplayed()
        composeRule.onNodeWithTag("tutorialFinishBackToNotebookButton").await().performClick()

        assertReturnedToStandalone(beforeCounts)
        openTutorialsFromSettings()
        assertTutorialCompleted("edit-a-protocol")
    }

    @Test
    fun describeJobSamplesTutorialEndToEnd() {
        val beforeCounts = captureStandaloneCounts()
        assertEquals(NotebookCounts(1, 0, 0, 0, 0, 0), beforeCounts)

        openTutorialsFromSettings()
        startTutorial("describe-job-samples")

        awaitStepTitle("Open Jobs")
        dismissKeyboardIfOpen()
        clickTab("tab.jobs")

        awaitStepTitle("Open QC Metadata Review")
        composeRule.onNodeWithTag("job.row.$SEEDED_JOB_ID").await().performClick()

        awaitStepTitle("Fill in the organism")
        val openEditorButton = hasTestTag("openMetadataEditorButton")
        composeRule.onNode(hasScrollAction() and hasAnyDescendant(openEditorButton)).await().performScrollToNode(openEditorButton)
        composeRule.onNode(openEditorButton).await().performClick()
        val organismRow = hasTestTag("metadataTableListRow_$ORGANISM_COLUMN")
        composeRule.onNode(hasScrollAction() and hasAnyDescendant(organismRow)).await().performScrollToNode(organismRow)
        composeRule.onNode(organismRow).await().performClick()
        composeRule.onNode(hasSetTextAction() and hasText("Value")).await().performTextInput("Homo sapiens")
        dismissKeyboardIfOpen()
        composeRule.onNodeWithText("Save").await().performClick()

        awaitStepTitle("Favourites and SDRF export")
        composeRule.onNodeWithTag("tutorialNextButton").await().performClick()

        composeRule.onNodeWithTag("tutorialCompleteTitle").await().assertIsDisplayed()
        composeRule.onNodeWithTag("tutorialFinishBackToNotebookButton").await().performClick()

        assertReturnedToStandalone(beforeCounts)
        openTutorialsFromSettings()
        assertTutorialCompleted("describe-job-samples")
    }

    @Test
    fun exploreInstrumentsTutorialEndToEnd() {
        val beforeCounts = captureStandaloneCounts()
        assertEquals(NotebookCounts(1, 0, 0, 0, 0, 0), beforeCounts)

        openTutorialsFromSettings()
        startTutorial("explore-instruments")

        awaitStepTitle("Open Instruments")
        clickTab("tab.more")
        composeRule.onNodeWithTag("more.instruments").await().performScrollTo().performClick()

        awaitStepTitle("Inspect Probe Sonicator (Cell Disruptor)")
        composeRule.onNodeWithTag("instrument.row.900000101").await().performClick()

        awaitStepTitle("Inspect Beckman Avanti Centrifuge")
        composeRule.onNodeWithContentDescription("Back").await().performClick()
        composeRule.onNodeWithTag("instrument.row.900000102").await().performClick()

        awaitStepTitle("Bookings, maintenance, and labels")
        composeRule.onNodeWithTag("tutorialNextButton").await().performClick()

        composeRule.onNodeWithTag("tutorialCompleteTitle").await().assertIsDisplayed()
        composeRule.onNodeWithTag("tutorialFinishBackToNotebookButton").await().performClick()

        assertReturnedToStandalone(beforeCounts)
        openTutorialsFromSettings()
        assertTutorialCompleted("explore-instruments")
    }

    @Test
    fun richMediaNotesTutorialEndToEnd() {
        val beforeCounts = captureStandaloneCounts()
        assertEquals(NotebookCounts(1, 0, 0, 0, 0, 0), beforeCounts)

        openTutorialsFromSettings()
        startTutorial("rich-media-notes")

        awaitStepTitle("Open Rab10 Prep, Batch 12")
        clickTab("tab.sessions")
        composeRule.onNode(hasText(SEEDED_SESSION_NAME) and !hasTestTag("tutorialStepBody") and !hasTestTag("tutorialStepTitle"))
            .await()
            .performClick()

        awaitStepTitle("Review the photo and audio transcript")
        composeRule.onNodeWithTag("tutorialNextButton").await().performClick()

        awaitStepTitle("Draw and save a Sketch")
        composeRule.onNodeWithTag("session.addTextNote").await().performClick()
        composeRule.onNodeWithText("Sketch").await().performClick()
        composeRule.onNodeWithTag("sketchCanvas").await().performTouchInput { swipeRight() }
        composeRule.onNodeWithText("Save").await().performClick()

        awaitStepTitle("Log an observation on step 2")
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("addAnnotation_$TIMED_STEP_ID"))
        composeRule.onNodeWithTag("addAnnotation_$TIMED_STEP_ID").await().performClick()
        composeRule.onNodeWithText("Text note").await().performClick()
        composeRule.onNode(hasSetTextAction()).await().performTextInput("Shaker speed verified at 200 rpm")
        dismissKeyboardIfOpen()
        composeRule.onNodeWithText("Save").await().performClick()

        awaitStepTitle("Audio, video, and offline transcription")
        composeRule.onNodeWithTag("tutorialNextButton").await().performClick()

        composeRule.onNodeWithTag("tutorialCompleteTitle").await().assertIsDisplayed()
        composeRule.onNodeWithTag("tutorialFinishBackToNotebookButton").await().performClick()

        assertReturnedToStandalone(beforeCounts)
        openTutorialsFromSettings()
        assertTutorialCompleted("rich-media-notes")
    }

    @Test
    fun activeTimersTutorialEndToEnd() {
        val beforeCounts = captureStandaloneCounts()
        assertEquals(NotebookCounts(1, 0, 0, 0, 0, 0), beforeCounts)

        openTutorialsFromSettings()
        startTutorial("active-timers")

        awaitStepTitle("Open Rab10 Prep, Batch 12")
        clickTab("tab.sessions")
        composeRule.onNode(hasText(SEEDED_SESSION_NAME) and !hasTestTag("tutorialStepBody") and !hasTestTag("tutorialStepTitle"))
            .await()
            .performClick()

        awaitStepTitle("Resume the paused incubation timer")
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("session.stepTimer.$TIMED_STEP_ID"))
        composeRule.onNode(
            hasText("Resume") and hasAnyAncestor(hasTestTag("session.stepTimer.$TIMED_STEP_ID"))
        ).await().performClick()

        awaitStepTitle("Start a second timer concurrently")
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("session.stepTimer.$PHOSPHORYLATION_STEP1_ID"))
        composeRule.onNode(
            hasText("Start Timer") and hasAnyAncestor(hasTestTag("session.stepTimer.$PHOSPHORYLATION_STEP1_ID"))
        ).await().performClick()

        awaitStepTitle("Reset the Overnight culture timer")
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("session.stepTimer.$TIMED_STEP_ID"))
        composeRule.onNode(
            hasText("Reset") and hasAnyAncestor(hasTestTag("session.stepTimer.$TIMED_STEP_ID"))
        ).await().performClick()
        composeRule.onNode(
            hasTestTag("confirmResetTimerButton") and hasAnyAncestor(hasTestTag("session.stepTimer.$TIMED_STEP_ID"))
        ).await()
        composeRule.onNode(hasScrollAction()).performTouchInput { swipeUp(startY = centerY, endY = top) }
        composeRule.onNode(
            hasTestTag("confirmResetTimerButton") and hasAnyAncestor(hasTestTag("session.stepTimer.$TIMED_STEP_ID"))
        ).await().performClick()

        awaitStepTitle("Alerts and live timer sync")
        composeRule.onNodeWithTag("tutorialNextButton").await().performClick()

        composeRule.onNodeWithTag("tutorialCompleteTitle").await().assertIsDisplayed()
        composeRule.onNodeWithTag("tutorialFinishBackToNotebookButton").await().performClick()

        assertReturnedToStandalone(beforeCounts)
        openTutorialsFromSettings()
        assertTutorialCompleted("active-timers")
    }

    private fun runBenchCommandAndConfirm(command: String) {
        composeRule.onNodeWithTag("benchCommandField").await().performTextInput(command)
        dismissKeyboardIfOpen()
        composeRule.onNodeWithText("Run").await().performClick()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("benchConfirmButton"))
        composeRule.onNodeWithTag("benchConfirmButton").await().performClick()
    }

    @Test
    fun tutorialListSearchesAndFiltersByStatus() {
        openTutorialsFromSettings()
        composeRule.onNodeWithText("SESSIONS").await()

        composeRule.onNodeWithTag("tutorialSearchField").await().performTextInput("molarity")
        composeRule.onNodeWithTag("tutorialRow_lab-annotations").await()
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithTag("tutorialRow_run-a-session").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithText("PROTOCOLS").assertDoesNotExist()
        dismissKeyboardIfOpen()
        composeRule.captureManualScreenshot(
            lineup = "steps-tutorials",
            name = "tutorial-search",
            caption = "Search tutorials narrows the list to matching tutorials."
        )

        composeRule.onNodeWithTag("tutorialStatusFilter_Completed").await().performClick()
        composeRule.onNodeWithTag("tutorialNoMatches").await()
        composeRule.onNodeWithTag("tutorialStatusFilter_NotStarted").await().performClick()
        composeRule.onNodeWithTag("tutorialRow_lab-annotations").await()

        composeRule.onNodeWithContentDescription("Clear search").await().performClick()
        composeRule.onNodeWithTag("tutorialStatusFilter_all").await().performClick()
        composeRule.onNodeWithTag("tutorialStartButton_run-a-session").await()
    }

    @Test
    fun keepExploringKeepsTutorialBannerVisible() {
        val beforeCounts = captureStandaloneCounts()
        assertEquals(NotebookCounts(1, 0, 0, 0, 0, 0), beforeCounts)

        openTutorialsFromSettings()
        startTutorial("project-and-job")

        completeProjectAndJobSteps()

        composeRule.onNodeWithTag("tutorialCompleteTitle").await().assertIsDisplayed()
        composeRule.onNodeWithTag("tutorialFinishKeepExploringButton").await().performClick()

        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithTag("tutorialCompleteTitle").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag("tutorialNotebookBanner").assertIsDisplayed()

        composeRule.onNodeWithTag("tutorialBannerExitButton").await().performClick()
        composeRule.onNodeWithTag("confirmExitTutorialButton").await().performClick()

        assertReturnedToStandalone(beforeCounts)
    }

    private fun completeProjectAndJobSteps() {
        awaitStepTitle("Open Projects")
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithTag("tutorialStartButton_project-and-job").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag("tab.more").await()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tab.more").performClick()
        composeRule.onNodeWithTag("more.projects").await().performScrollTo().performClick()

        awaitStepTitle("Open Rab10 Structural Studies")
        composeRule.onNodeWithTag("project.row.$SEEDED_PROJECT_ID").await().performClick()

        awaitStepTitle("Open Jobs")
        navigateBackToMainTabs()
        clickTab("tab.jobs")

        awaitStepTitle("Create a draft instrument job")
        composeRule.onNodeWithTag("jobs.newJob").await().performClick()
        composeRule.onNode(hasSetTextAction() and hasText("Job Name")).await().performTextInput("Rab10 MS Run")
        Espresso.closeSoftKeyboard()
        composeRule.onNode(hasText("Project: None")).await().performClick()
        composeRule.onNode(hasText(SEEDED_PROJECT_NAME) and !hasTestTag("tutorialStepBody"))
            .await()
            .performClick()
        composeRule.onNodeWithText("Confirm").await().performClick()
        composeRule.onNodeWithText("Create").await().performClick()

        awaitStepTitle("Next steps with a server")
        composeRule.onNodeWithTag("tutorialNextButton").await().performClick()
    }

    private fun startTutorial(id: String) {
        composeRule.onNode(hasScrollAction()).await().performScrollToNode(hasTestTag("tutorialStartButton_$id"))
        composeRule.onNodeWithTag("tutorialStartButton_$id").await().performClick()
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithTag("tutorialStartButton_run-a-session").fetchSemanticsNodes().isEmpty()
        }
        composeRule.waitForIdle()
    }

    private fun clickTab(tag: String) {
        composeRule.onNodeWithTag(tag).await()
        runCatching { Espresso.closeSoftKeyboard() }
        composeRule.waitUntil(5_000) {
            val insets = ViewCompat.getRootWindowInsets(composeRule.activity.window.decorView)
            insets?.isVisible(WindowInsetsCompat.Type.ime()) != true
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(tag).performClick()
    }

    private fun dismissKeyboardIfOpen() {
        runCatching { Espresso.closeSoftKeyboard() }
        composeRule.waitForIdle()
    }

    private fun assertTutorialCompleted(id: String) {
        composeRule.onNode(hasScrollAction()).await().performScrollToNode(hasTestTag("tutorialStatus_$id"))
        composeRule.onNodeWithTag("tutorialStatus_$id").await().assertTextEquals("Completed")
    }

    private fun openTutorialsFromSettings() {
        composeRule.onNodeWithTag("tab.more").await()
        Espresso.closeSoftKeyboard()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tab.more").performClick()
        composeRule.onNodeWithText("Help").await().performScrollTo().performClick()
        composeRule.onNodeWithTag("settingsTutorialButton").await().performClick()
        composeRule.onNodeWithTag("tutorialStartButton_run-a-session").await()
    }

    private fun navigateBackToMainTabs() {
        repeat(4) {
            if (composeRule.onAllNodesWithTag("tab.protocols").fetchSemanticsNodes().isNotEmpty()) {
                return
            }
            composeRule.onNodeWithContentDescription("Back").await().performClick()
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("tab.protocols").await()
    }

    private fun assertReturnedToStandalone(beforeCounts: NotebookCounts) {
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithTag("tutorialNotebookBanner").fetchSemanticsNodes().isEmpty()
        }
        clickTab("tab.protocols")
        composeRule.onNodeWithText(USER_PROTOCOL_TITLE).await().assertIsDisplayed()
        assertEquals(
            0,
            composeRule.onAllNodesWithText(RAB10_PROTOCOL_TITLE).fetchSemanticsNodes().size
        )

        val activeContext = runBlocking { instanceRepository.activeContext.first() }
        assertEquals(ActiveContext.Standalone, activeContext)
        assertEquals(beforeCounts, captureStandaloneCounts())
    }

    private fun captureStandaloneCounts(): NotebookCounts = runBlocking {
        val db = databaseProvider.databaseFor(null)
        NotebookCounts(
            protocols = db.protocolDao().allWithSectionsAndSteps().size,
            sessions = db.sessionDao().all().size,
            annotations = db.stepAnnotationDao().all().size,
            projects = db.projectDao().all().size,
            jobs = db.jobDao().all().size,
            storedReagents = db.storedReagentDao().getAll().size
        )
    }

    private fun awaitStepTitle(expected: String) {
        runCatching {
            composeRule.waitUntil(15_000) {
                composeRule.onAllNodesWithTag("tutorialStepTitle").fetchSemanticsNodes().any { node ->
                    val texts = node.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Text) { emptyList() }
                    texts.any { it.text == expected }
                }
            }
        }.onFailure {
            logAllRoots()
        }.getOrThrow()
    }

    private fun SemanticsNodeInteraction.await(): SemanticsNodeInteraction {
        runCatching {
            composeRule.waitUntil(15_000) { runCatching { fetchSemanticsNode() }.isSuccess }
        }.onFailure {
            logAllRoots()
        }.getOrThrow()
        return this
    }

    private fun logAllRoots() {
        val roots = composeRule.onAllNodes(isRoot())
        val count = runCatching { roots.fetchSemanticsNodes().size }.getOrDefault(0)
        for (index in 0 until count) {
            roots[index].printToLog("TutorialFlowUITest")
        }
    }

    companion object {
        private const val SAMPLE_PHOTO_BASE64 =
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=="
        private const val USER_PROTOCOL_TITLE = "User Bench Protocol"
        private const val RAB10_PROTOCOL_ID = "11111111-0000-4000-8000-000000000001"
        private const val RAB10_PROTOCOL_TITLE = "Expression and purification of Rab10 (1-181)"
        private const val TIMED_STEP_ID = "11111111-0002-4000-8000-000000010002"
        private const val SEEDED_SESSION_NAME = "Rab10 Prep, Batch 12"
        private const val KANAMYCIN_REAGENT_ID = "22222222-0001-4000-8000-000000000002"
        private const val LB_BROTH_REAGENT_ID = "22222222-0001-4000-8000-000000000001"
        private const val SEEDED_TEXT_ANNOTATION_ID = "33333333-0001-4000-8000-000000000001"
        private const val SEEDED_PROJECT_ID = "44444444-0000-4000-8000-000000000001"
        private const val SEEDED_JOB_ID = "55555555-0000-4000-8000-000000000001"
        private const val SIZE_EXCLUSION_SECTION_ID = "11111111-0001-4000-8000-000000000007"
        private const val SIZE_EXCLUSION_STEP_2_ID = "11111111-0002-4000-8000-000000070002"
        private const val ORGANISM_COLUMN = "characteristics[organism]"
        private const val SEEDED_PROJECT_NAME = "Rab10 Structural Studies"
        private const val PHOSPHORYLATION_SECTION_ID = "11111111-0001-4000-8000-000000000002"
        private const val PHOSPHORYLATION_STEP1_ID = "11111111-0002-4000-8000-000000020001"
        private const val QUALITY_CONTROL_SECTION_ID = "11111111-0001-4000-8000-000000000004"
        private const val QUALITY_CONTROL_STEP1_ID = "11111111-0002-4000-8000-000000040001"
        private const val HIS_MST3_STEP_REAGENT_ID = "22222222-0002-4000-8000-000000000005"
    }
}
