package info.proteo.cupcakelims

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intended
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.OntologyPreferencesStore
import info.proteo.cupcakelims.metadata.data.LocalSdrfAttachCoordinator
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class MetadataEditorManualStepsTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val prepareStateRule = object : ExternalResource() {
        override fun before() {
            hiltRule.inject()
            initializeTestWorkManager(InstrumentationRegistry.getInstrumentation().targetContext, workerFactory)
            runBlocking {
                instanceRepository.leaveActiveContext()
                ontologyPreferencesStore.markPreloadPromptAnswered()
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
    lateinit var ontologyPreferencesStore: OntologyPreferencesStore

    private val arguments = InstrumentationRegistry.getArguments()
    private val baseUrl = arguments.getString("baseUrl") ?: "http://10.0.2.2:8003/api/v1/"
    private val jobName = "HEp-3 dormancy (PXD036453)"

    @Test
    fun captureMetadataEditorPhoneManualSteps() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(context.resources.configuration.smallestScreenWidthDp < 600)

        signIn()
        composeRule.onNodeWithText("Jobs").await().performClick()
        composeRule.onNodeWithTag("jobSearchField").await()
        waitForText(jobName)
        composeRule.onAllNodes(hasText(jobName) and !hasSetTextAction())[0].performClick()

        composeRule.onNodeWithTag("openMetadataEditorButton").await().performScrollTo()
        settle()
        composeRule.captureManualScreenshot(
            "steps-android",
            "metadata-editor-01-summary",
            "The job screen shows a metadata summary card with table name, sample count, column count, required empty cells, staff-only columns, and Open Editor.",
            fullWindow = true
        )

        composeRule.onNodeWithTag("openMetadataEditorButton").performClick()
        composeRule.onNodeWithTag("metadataPhoneViewModePicker").await()
        composeRule.waitUntil(25_000) {
            composeRule.onAllNodesWithTag("metadataColumnCollapsedRow_source name").fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithTag("metadataTableListRow_characteristics[organism]").fetchSemanticsNodes().isNotEmpty()
        }
        settle()
        composeRule.captureManualScreenshot(
            "steps-android",
            "metadata-editor-02-groups",
            "On Android phones, Groups lists each column by its shared values and collapses unique-per-sample columns into a single expandable row.",
            fullWindow = true
        )

        composeRule.onNodeWithText("Sample").await().performClick()
        composeRule.onNodeWithTag("sampleCardRow_source name_1").await()
        settle()
        composeRule.captureManualScreenshot(
            "steps-android",
            "metadata-editor-03-sample-card",
            "Sample view shows every column for one sample at a time, with previous and next controls for checking samples at the instrument.",
            fullWindow = true
        )

        composeRule.onNodeWithText("Map").await().performClick()
        composeRule.onNodeWithTag("overviewMapColumn_source name").await()
        settle()
        composeRule.captureManualScreenshot(
            "steps-android",
            "metadata-editor-04-overview-map",
            "Map view shows one square per cell coloured and marked by state, with zoom steps and tap-to-jump into any column.",
            fullWindow = true
        )

        composeRule.onNodeWithText("Groups").await().performClick()
        settle()
        composeRule.onNodeWithTag("metadataTableColumnFilterField").await().performTextInput("replicate")
        Espresso.closeSoftKeyboard()
        settle()

        composeRule.onNodeWithTag("phoneSpreadsheetToolsMenuButton").await().performClick()
        composeRule.onNodeWithText("Paste TSV").await().performClick()
        composeRule.onNodeWithTag("tsvPasteInputField").await().performTextClearance()
        composeRule.onNodeWithTag("tsvPasteInputField").performTextInput("1\n2\nthree")
        Espresso.closeSoftKeyboard()
        settle()
        composeRule.captureManualScreenshot(
            "steps-android",
            "metadata-editor-05-paste-preview",
            "Paste TSV previews every parsed cell change and flags invalid or locked cells before applying.",
            fullWindow = true
        )
        composeRule.onNodeWithText("Cancel").await().performClick()
        settle()
        composeRule.onNodeWithTag("metadataTableColumnFilterField").await().performTextClearance()
        Espresso.closeSoftKeyboard()
        settle()

        composeRule.onNodeWithTag("phoneSpreadsheetToolsMenuButton").await().performClick()
        composeRule.onNodeWithText("Find & Replace").await().performClick()
        composeRule.onNodeWithTag("tableFindTextField").await().performTextInput("homo sapiens")
        composeRule.onNodeWithTag("tableReplaceTextField").await().performTextInput("Homo sapiens")
        Espresso.closeSoftKeyboard()
        settle()
        composeRule.captureManualScreenshot(
            "steps-android",
            "metadata-editor-06-find-replace",
            "Find & Replace previews every matching cell across the current column or whole table before replacing.",
            fullWindow = true
        )
        composeRule.onNodeWithText("Cancel").await().performClick()
        copyScreenshotsOut("manual_screenshots_metadata_editor_phone")
    }

    @Test
    fun captureMetadataEditorTabletManualSteps() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(context.resources.configuration.smallestScreenWidthDp >= 600)

        signIn()
        railItem("Jobs").await().performClick()
        composeRule.onNodeWithTag("jobSearchField").await()
        waitForText(jobName)
        composeRule.onAllNodes(hasText(jobName) and !hasSetTextAction())[0].performClick()

        composeRule.onNodeWithTag("openMetadataEditorButton").await().performScrollTo().performClick()
        composeRule.onNodeWithTag("metadataEditorLayoutPicker").await()
        if (composeRule.onAllNodesWithTag("metadataEditorGridView").fetchSemanticsNodes().isEmpty()) {
            composeRule.onNodeWithText("Grid").await().performClick()
        }
        composeRule.onNodeWithTag("metadataGridSampleHeader_1").await()
        composeRule.onNodeWithTag("importSdrfButton").assertIsDisplayed()
        settle()
        composeRule.captureManualScreenshot(
            "gui-android-tablet",
            "metadata-editor-grid",
            "On an Android tablet, the full-screen metadata editor opens in Grid layout with a frozen sample column, pinned column headers, and spreadsheet tools.",
            fullWindow = true
        )

        composeRule.onNodeWithText("Grouped").await().performClick()
        composeRule.onNodeWithTag("metadataEditorGroupedView").await()
        settle()
        composeRule.captureManualScreenshot(
            "gui-android-tablet",
            "metadata-editor-grouped",
            "Switch the toolbar toggle to Grouped to review and edit shared values per column.",
            fullWindow = true
        )

        composeRule.onNodeWithContentDescription("Export").await().performClick()
        val annotationTool = composeRule.onNodeWithTag("includeAnnotationToolToggle").await()
        if (composeRule.onAllNodes(hasTestTag("includeAnnotationToolToggle") and isOn()).fetchSemanticsNodes().isEmpty()) {
            annotationTool.performClick()
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(hasTestTag("includeAnnotationToolToggle") and isOn()).fetchSemanticsNodes().isNotEmpty()
        }
        settle()
        composeRule.captureManualScreenshot(
            "gui-android-tablet",
            "metadata-editor-export",
            "The Export button exports the table as Excel or SDRF; with Name Cupcake in the SDRF ticked, the SDRF file records the app and its version.",
            fullWindow = true
        )
        InstrumentationRegistry.getInstrumentation().uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        composeRule.waitForIdle()
        copyScreenshotsOut("manual_screenshots_metadata_editor_tablet")
    }

    private fun copyScreenshotsOut(destName: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val screenshotsDir = File(context.getExternalFilesDir(null), "manual_screenshots")
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.executeShellCommand("rm -rf /sdcard/$destName")
        device.executeShellCommand("cp -r ${screenshotsDir.absolutePath} /sdcard/$destName")
    }

    @Test
    fun captureStandaloneSdrfManualSteps() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(context.resources.configuration.smallestScreenWidthDp < 600)

        composeRule.onNodeWithTag("openLocalSdrfEditorButton").await().performClick()
        composeRule.onNodeWithTag("newLocalSdrfFromTemplateButton").await()
        settle()
        composeRule.captureManualScreenshot(
            "steps-android",
            "local-sdrf-01-browser",
            "The standalone SDRF Metadata Editor opens directly from the start screen without signing in, letting you start from a bundled template or open an SDRF file from storage.",
            fullWindow = true
        )

        composeRule.onNodeWithTag("newLocalSdrfFromTemplateButton").performClick()
        composeRule.onNodeWithTag("confirmCreateTemplateSdrfButton").await()
        settle()
        composeRule.captureManualScreenshot(
            "steps-android",
            "local-sdrf-02-template",
            "Bundled sdrf-pipelines templates let you start a new validated SDRF table completely offline.",
            fullWindow = true
        )

        composeRule.onNodeWithTag("confirmCreateTemplateSdrfButton").performClick()
        composeRule.onNodeWithTag("metadataTableColumnFilterField").await()
        settle()
        composeRule.captureManualScreenshot(
            "steps-android",
            "local-sdrf-03-editor",
            "The standalone SDRF editor validates required cells offline and includes Export TSV and Attach to Job actions in the top bar.",
            fullWindow = true
        )
        copyScreenshotsOut("manual_screenshots_local_sdrf_phone")
    }

    @Test
    fun captureLocalSdrfAttachManualSteps() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(context.resources.configuration.smallestScreenWidthDp < 600)
        LocalSdrfAttachCoordinator.holdQueuedAttachForUiTesting = true
        try {
            signIn()
            composeRule.onNodeWithText("Jobs").await().performClick()
            composeRule.onNodeWithTag("localSdrfFilesButton").await().performClick()
            composeRule.onNodeWithTag("newLocalSdrfFromTemplateButton").await().performClick()
            composeRule.onNodeWithTag("confirmCreateTemplateSdrfButton").await().performClick()
            composeRule.onNodeWithTag("attachSdrfToJobButton").await().performClick()

            val jobRowTag = "attachTargetJobRow_$jobName"
            composeRule.onNodeWithTag(jobRowTag).await().performScrollTo()
            settle()
            composeRule.captureManualScreenshot(
                "steps-android",
                "local-sdrf-04-attach-sheet",
                "Attach to Job lists your cached jobs and can create a new one. A warning icon marks jobs that already have a metadata table.",
                fullWindow = true
            )

            composeRule.onNodeWithTag(jobRowTag).performClick()
            composeRule.onNodeWithTag("confirmReplaceJobMetadataButton").await()
            settle()
            composeRule.captureManualScreenshot(
                "steps-android",
                "local-sdrf-05-replace-prompt",
                "Cupcake always asks before replacing a job's existing metadata table.",
                fullWindow = true
            )

            composeRule.onNodeWithTag("confirmReplaceJobMetadataButton").performClick()
            composeRule.onNodeWithTag("localSdrfAttachmentStatusBanner").await()
            settle()
            composeRule.captureManualScreenshot(
                "steps-android",
                "local-sdrf-06-waiting",
                "Until the upload runs, the file shows Waiting to attach and keeps working as a normal editable copy.",
                fullWindow = true
            )

            Espresso.pressBack()
            composeRule.onNodeWithTag("newLocalSdrfFromTemplateButton").await()
            Espresso.pressBack()
            composeRule.onNodeWithTag("jobSearchField").await()
            waitForText(jobName)
            composeRule.onAllNodes(hasText(jobName) and !hasSetTextAction())[0].performClick()
            composeRule.onNodeWithTag("pendingLocalSdrfSummaryCard").await().performScrollTo()
            settle()
            composeRule.captureManualScreenshot(
                "steps-android",
                "local-sdrf-07-pending-job",
                "While the upload is queued, the job shows the local file as its pending table and opens it in the editor.",
                fullWindow = true
            )
            copyScreenshotsOut("manual_screenshots_local_sdrf_phone")
        } finally {
            LocalSdrfAttachCoordinator.holdQueuedAttachForUiTesting = false
        }
    }

    @Test
    fun captureStaffColumnsSubmitterManualSteps() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(context.resources.configuration.smallestScreenWidthDp < 600)
        captureStaffColumnsJob(asStaff = false)
        copyScreenshotsOut("manual_screenshots_staff_columns_submitter")
    }

    @Test
    fun captureStaffColumnsStaffManualSteps() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(context.resources.configuration.smallestScreenWidthDp < 600)
        captureStaffColumnsJob(asStaff = true)
        copyScreenshotsOut("manual_screenshots_staff_columns_staff")
    }

    private fun captureStaffColumnsJob(asStaff: Boolean) {
        val followUpJob = "HEp-3 follow-up"
        if (asStaff) signIn() else signIn("submitter", "submitter123")
        composeRule.onNodeWithText("Jobs").await().performClick()
        composeRule.onNodeWithTag("jobSearchField").await()
        waitForText(followUpJob)
        composeRule.onAllNodes(hasText(followUpJob) and !hasSetTextAction())[0].performClick()

        composeRule.onNodeWithTag("openMetadataEditorButton").await().performScrollTo()
        settle()
        if (!asStaff) {
            composeRule.captureManualScreenshot(
                "steps-android",
                "staff-columns-03-summary",
                "The submitter's job summary counts the staff-only columns that came from the template.",
                fullWindow = true
            )
        }

        composeRule.onNodeWithTag("openMetadataEditorButton").performClick()
        composeRule.onNodeWithTag("staffOnlyFilterPicker").await()
        composeRule.onNode(hasText("Staff") and hasAnyAncestor(hasTestTag("staffOnlyFilterPicker"))).performClick()
        composeRule.waitUntil(25_000) {
            composeRule.onAllNodes(hasText("comment[instrument]", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        settle()
        composeRule.captureManualScreenshot(
            "steps-android",
            if (asStaff) "staff-columns-05-staff-view" else "staff-columns-04-submitter-view",
            if (asStaff) {
                "Assigned core staff can fill in the staff-only columns. The Show buttons switch between all, user, and staff columns."
            } else {
                "The submitter sees the staff-only columns but cannot edit them. Every other column stays editable."
            },
            fullWindow = true
        )
        if (!asStaff) {
            composeRule.onNodeWithTag("phoneSpreadsheetToolsMenuButton").await().performClick()
            composeRule.onNodeWithTag("importSdrfMenuItem").await().performScrollTo().performClick()
            composeRule.onNodeWithTag("importReplaceExistingToggle").await()
            assertTrue(
                "A submitter must not choose which columns an import changes",
                composeRule.onAllNodesWithTag("importScopePicker").fetchSemanticsNodes().isEmpty()
            )
            composeRule.onNodeWithText("Cancel").performClick()
            composeRule.waitForIdle()
        }
        if (asStaff) {
            composeRule.onNodeWithTag("phoneSpreadsheetToolsMenuButton").await().performClick()
            val annotationTool = composeRule.onNodeWithTag("includeAnnotationToolToggle").await()
            annotationTool.performScrollTo()
            if (composeRule.onAllNodes(hasTestTag("includeAnnotationToolToggle") and isOn()).fetchSemanticsNodes().isEmpty()) {
                annotationTool.performClick()
            }
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodes(hasTestTag("includeAnnotationToolToggle") and isOn()).fetchSemanticsNodes().isNotEmpty()
            }
            settle()
            composeRule.captureManualScreenshot(
                "steps-android",
                "sdrf-export-annotation-tool",
                "With Name Cupcake in the SDRF ticked, the exported SDRF file records Cupcake and its version in comment[sdrf annotation tool].",
                fullWindow = true
            )
            InstrumentationRegistry.getInstrumentation().uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            composeRule.waitForIdle()
            importUnchangedSourceNames(followUpJob)
        }
    }

    private fun importUnchangedSourceNames(sourceName: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "follow-up-source-names.sdrf.tsv")
        file.writeText("source name\n" + List(4) { sourceName }.joinToString("\n") + "\n")
        Intents.init()
        try {
            intending(hasAction(Intent.ACTION_OPEN_DOCUMENT)).respondWith(
                Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(file)))
            )
            composeRule.onNodeWithTag("phoneSpreadsheetToolsMenuButton").await().performClick()
            composeRule.onNodeWithTag("importSdrfMenuItem").await().performScrollTo().performClick()
            composeRule.onNodeWithTag("importScopePicker").await()
            composeRule.onNodeWithTag("importScope_user_metadata").assertIsSelected()
            settle()
            composeRule.captureManualScreenshot(
                "steps-android",
                "staff-columns-06-import-scope",
                "Staff choose which columns an import may change under Columns to Import: User Columns Only, Staff Columns Only, or All Columns.",
                fullWindow = true
            )
            composeRule.onNodeWithTag("importChooseFileButton").performClick()
            composeRule.waitUntil(25_000) {
                composeRule.onAllNodesWithText("Import queued", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("OK").performClick()
            composeRule.waitUntil(120_000) {
                composeRule.onAllNodesWithText("Import failed", substring = true).fetchSemanticsNodes().isNotEmpty() ||
                    runCatching {
                        composeRule.onNodeWithTag("phoneSpreadsheetToolsMenuButton").performClick()
                        val ready = composeRule.onAllNodes(hasTestTag("importSdrfMenuItem") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
                        InstrumentationRegistry.getInstrumentation().uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                        composeRule.waitForIdle()
                        if (!ready) Thread.sleep(1_500)
                        ready
                    }.getOrDefault(false)
            }
            assertTrue(
                "The import task failed",
                composeRule.onAllNodesWithText("Import failed", substring = true).fetchSemanticsNodes().isEmpty()
            )
            intended(hasAction(Intent.ACTION_OPEN_DOCUMENT))
        } finally {
            Intents.release()
            file.delete()
        }
    }

    private fun railItem(label: String): SemanticsNodeInteraction {
        return composeRule.onNode(hasText(label) and SemanticsMatcher("Role = Tab") { node ->
            node.config.getOrNull(SemanticsProperties.Role) == Role.Tab
        })
    }

    private fun signIn(username: String = "testuser", password: String = "testuser123") {
        composeRule.waitUntil(25_000) {
            composeRule.onAllNodesWithText("Jobs").fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithText("Add Instance").fetchSemanticsNodes().isNotEmpty()
        }
        if (composeRule.onAllNodesWithText("Jobs").fetchSemanticsNodes().isNotEmpty()) return
        composeRule.onNodeWithText("Add Instance").performClick()
        composeRule.onNodeWithTag("addInstanceBaseUrlField").await().performTextInput(baseUrl)
        composeRule.onNodeWithTag("addInstanceContinueButton").performClick()
        composeRule.onNodeWithTag("loginUsernameField").await().performTextInput(username)
        composeRule.onNodeWithTag("loginPasswordField").performTextInput(password)
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithTag("loginSignInButton").performClick()
        composeRule.waitUntil(30_000) {
            composeRule.onAllNodesWithText("Jobs").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForText(text: String) {
        composeRule.waitUntil(25_000) {
            composeRule.onAllNodes(hasText(text) and !hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun settle() {
        composeRule.waitForIdle()
        Thread.sleep(700)
        composeRule.waitForIdle()
    }

    private fun SemanticsNodeInteraction.await(): SemanticsNodeInteraction {
        composeRule.waitUntil(25_000) { runCatching { fetchSemanticsNode() }.isSuccess }
        return this
    }
}
