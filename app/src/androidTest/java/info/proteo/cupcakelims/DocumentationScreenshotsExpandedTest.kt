package info.proteo.cupcakelims

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.hilt.work.HiltWorkerFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import javax.inject.Inject

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class DocumentationScreenshotsExpandedTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    private val device: UiDevice by lazy {
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    }

    @Before
    fun setUp() {
        hiltRule.inject()
        initializeTestWorkManager(InstrumentationRegistry.getInstrumentation().targetContext, workerFactory)
    }

    @Test
    fun expandedCoverageDocumentationScreenshots() {
        signIn()
        bottomTab("Protocols").assertExistsWithWait()
        bottomTab("Storage").assertExistsWithWait()

        documentProtocols()
        documentSessions()
        documentJobs()
        documentStorage()
        documentInstruments()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val screenshotsDir = File(context.getExternalFilesDir(null), "manual_screenshots")
        device.executeShellCommand("rm -rf /sdcard/manual_screenshots_expanded")
        device.executeShellCommand("cp -r ${screenshotsDir.absolutePath} /sdcard/manual_screenshots_expanded")
    }

    private fun documentProtocols() {
        tapBottomTab("Protocols")
        composeRule.onNodeWithTag("protocolList").assertExistsWithWait()
        composeRule.captureManualScreenshot("gui-android", "protocols-list", "Protocols: your lab's reusable, versioned procedures.")
    }

    private fun documentSessions() {
        tapBottomTab("Sessions")
        composeRule.onNodeWithTag("sessionSearchField").assertExistsWithWait()
        composeRule.captureManualScreenshot("gui-android", "sessions-list", "Sessions: your lab notebook for running a protocol step by step.")
    }

    private fun documentJobs() {
        tapBottomTab("Jobs")
        composeRule.onNodeWithTag("jobSearchField").assertExistsWithWait()
        composeRule.captureManualScreenshot("gui-android", "jobs-list", "Jobs: submitting samples for instrument analysis and tracking metadata.")

        composeRule.onNodeWithTag("jobSearchField").performTextInput("TemplateReuseTest")
        composeRule.waitForIdle()
        val templateReuseTestRow = composeRule.onNode(hasText("TemplateReuseTest", substring = true) and !hasSetTextAction())
        templateReuseTestRow.assertExistsWithWait()
        templateReuseTestRow.performScrollTo().performClick()
        composeRule.onNodeWithTag("openMetadataEditorButton").assertExistsWithWait()
        composeRule.captureManualScreenshot("gui-android", "jobs-detail", "A job's funding, lab group, staff assignment, and metadata summary.")

        composeRule.onNodeWithTag("openMetadataEditorButton").performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("Export").assertExistsWithWait()
        composeRule.onNodeWithContentDescription("Export").performClick()
        composeRule.onNodeWithText("Export as Excel").assertExistsWithWait()
        captureManualScreenshotViaDevice("gui-android", "jobs-export-menu", "Exporting a metadata table as Excel or SDRF.")
        device.pressBack()
        composeRule.waitForIdle()
        device.pressBack()
        composeRule.waitForIdle()
        device.pressBack()
        composeRule.waitForIdle()
    }

    private fun documentStorage() {
        tapBottomTab("Storage")
        composeRule.onNodeWithTag("storageSearchField").assertExistsWithWait()
        composeRule.captureManualScreenshot("gui-android", "storage-list", "Storage: a hierarchy of locations and the reagents stored in them.")

        composeRule.onNodeWithTag("storageSearchField").performTextInput("Lab A Freezer")
        composeRule.waitForIdle()
        val labAFreezerRow = composeRule.onNode(hasText("Lab A Freezer", substring = true) and !hasSetTextAction())
        labAFreezerRow.assertExistsWithWait()
        labAFreezerRow.performClick()
        composeRule.onNodeWithContentDescription("Add reagent").assertExistsWithWait()
        composeRule.onNodeWithTag("storageSearchField").performTextClearance()
        composeRule.waitForIdle()
        composeRule.captureManualScreenshot("gui-android", "storage-location", "Browsing a storage location's contents.")
    }

    private fun documentInstruments() {
        tapBottomTab("More")
        composeRule.onNodeWithText("Instruments").assertExistsWithWait()
        composeRule.onNodeWithText("Instruments").performClick()
        composeRule.onNodeWithTag("instrumentSearchField").assertExistsWithWait()
        composeRule.captureManualScreenshot("gui-android", "instruments-list", "Instruments available for booking in the lab.")
    }

    private fun tapBottomTab(label: String) {
        bottomTab(label).assertExistsWithWait()
        bottomTab(label).performClick()
    }

    private fun captureManualScreenshotViaDevice(lineup: String, name: String, caption: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val lineupDir = File(File(context.getExternalFilesDir(null), "manual_screenshots"), lineup)
        lineupDir.mkdirs()
        device.takeScreenshot(File(lineupDir, "$name.png"))

        val root = File(context.getExternalFilesDir(null), "manual_screenshots")
        val manifestFile = File(root, "manifest.json")
        val manifest = if (manifestFile.isFile) JSONObject(manifestFile.readText()) else JSONObject().put("screenshots", JSONArray())
        val screenshots = manifest.getJSONArray("screenshots")
        val file = "$lineup/$name.png"
        var replaced = false
        for (i in 0 until screenshots.length()) {
            val entry = screenshots.getJSONObject(i)
            if (entry.getString("file") == file) {
                entry.put("caption", caption)
                replaced = true
                break
            }
        }
        if (!replaced) {
            screenshots.put(JSONObject().put("name", name).put("lineup", lineup).put("file", file).put("caption", caption))
        }
        manifestFile.writeText(manifest.toString(2))
    }

    private fun bottomTab(label: String): SemanticsNodeInteraction {
        return composeRule.onNode(hasText(label) and hasTabRole())
    }

    private fun hasTabRole(): SemanticsMatcher = SemanticsMatcher("Role = Tab") { node ->
        node.config.getOrNull(SemanticsProperties.Role) == Role.Tab
    }

    private fun SemanticsNodeInteraction.assertExistsWithWait(timeoutMillis: Long = 15_000) {
        runCatching {
            composeRule.waitUntil(timeoutMillis) {
                runCatching { fetchSemanticsNode() }.isSuccess
            }
        }.onFailure { original ->
            runCatching {
                device.executeShellCommand("uiautomator dump /sdcard/expanded_test_diag.xml")
            }
            runCatching {
                device.executeShellCommand("screencap -p /sdcard/expanded_test_diag.png")
            }
            throw original
        }
    }

    private fun signIn(
        baseUrl: String = "http://10.0.2.2:8002/api/v1/",
        username: String = "testuser",
        password: String = "testuser123"
    ) {
        composeRule.onNodeWithText("Add Instance").assertExistsWithWait()
        composeRule.onNodeWithText("Add Instance").performClick()

        composeRule.onNodeWithTag("addInstanceBaseUrlField").assertExistsWithWait()
        composeRule.onNodeWithTag("addInstanceBaseUrlField").performTextInput(baseUrl)
        composeRule.onNodeWithTag("addInstanceContinueButton").performClick()

        composeRule.onNodeWithTag("loginUsernameField").assertExistsWithWait()
        composeRule.onNodeWithTag("loginUsernameField").performTextInput(username)
        composeRule.onNodeWithTag("loginPasswordField").performTextInput(password)
        composeRule.onNodeWithTag("loginSignInButton").performClick()
    }
}
