package info.proteo.cupcakelims

import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.hilt.work.HiltWorkerFactory
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class ScanStandAndQRManualStepsTest {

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
        device.executeShellCommand("pm grant info.proteo.cupcakelims android.permission.CAMERA")
    }

    @Test
    fun captureScanStandAndQRManualSteps() {
        signIn()

        composeRule.onNodeWithText("Storage").assertExistsWithWait()
        composeRule.onNodeWithText("Storage").performClick()

        composeRule.onNodeWithTag("storageSearchField").assertExistsWithWait()
        composeRule.onNodeWithTag("storageSearchField").performTextInput("Proteomics Freezer")
        runCatching { Espresso.closeSoftKeyboard() }
        composeRule.waitForIdle()
        composeRule.onNode(hasText("Proteomics Freezer", substring = true) and !hasSetTextAction()).assertExistsWithWait(20_000)
        composeRule.onNode(hasText("Proteomics Freezer", substring = true) and !hasSetTextAction()).performClick()

        composeRule.onNodeWithTag("storageSearchField").assertExistsWithWait()
        composeRule.onNodeWithTag("storageSearchField").performTextClearance()
        runCatching { Espresso.closeSoftKeyboard() }
        composeRule.waitForIdle()
        composeRule.onNode(hasText("Trypsin Gold", substring = true) and !hasSetTextAction()).assertExistsWithWait(20_000)
        composeRule.onNode(hasText("Trypsin Gold", substring = true) and !hasSetTextAction()).performClick()

        composeRule.onNodeWithContentDescription("More options").assertExistsWithWait()
        composeRule.onNodeWithContentDescription("More options").performClick()
        composeRule.onNodeWithText("Print / Export QR Label").assertExistsWithWait()
        composeRule.onNodeWithText("Print / Export QR Label").performClick()
        composeRule.onNodeWithText("Share PDF").assertExistsWithWait()
        Thread.sleep(600)
        composeRule.waitForIdle()

        var reagentPayload = "cupcake://action/next-step"
        val payloadNodes = composeRule.onAllNodesWithText("reagentId=", substring = true).fetchSemanticsNodes()
        if (payloadNodes.isNotEmpty()) {
            val textList = payloadNodes.first().config.getOrNull(SemanticsProperties.Text)
            val firstText = textList?.firstOrNull()?.text
            if (!firstText.isNullOrBlank()) {
                reagentPayload = firstText
            }
        }

        captureWindowScreenshotWithPopups(
            "steps-android",
            "storage-17-qr-label",
            "Print or share QR labels for a stored reagent in Web Share URL or compact offline cupcake:// URI format, with selectable copies per US Letter sheet."
        )
        composeRule.onNodeWithContentDescription("Close").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Sessions").assertExistsWithWait()
        composeRule.onNodeWithText("Sessions").performClick()

        if (composeRule.onAllNodesWithText("HEp-3 Dormancy Run 1", substring = true).fetchSemanticsNodes().isEmpty()) {
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithText("HEp-3 Dormancy Run 1", substring = true).fetchSemanticsNodes().isNotEmpty() ||
                    composeRule.onAllNodesWithText("Sync Now").fetchSemanticsNodes().isNotEmpty()
            }
            if (composeRule.onAllNodesWithText("HEp-3 Dormancy Run 1", substring = true).fetchSemanticsNodes().isEmpty() &&
                composeRule.onAllNodesWithText("Sync Now").fetchSemanticsNodes().isNotEmpty()
            ) {
                composeRule.onAllNodesWithText("Sync Now").onFirst().performClick()
            }
        }

        composeRule.onNode(hasText("HEp-3 Dormancy Run 1", substring = true)).assertExistsWithWait(25_000)
        composeRule.onNode(hasText("HEp-3 Dormancy Run 1", substring = true)).performClick()

        composeRule.onNodeWithContentDescription("Bench Mode").assertExistsWithWait()
        composeRule.onNodeWithContentDescription("Bench Mode").performClick()

        composeRule.onNodeWithTag("bench_scan_stand_button").assertExistsWithWait()
        composeRule.onNodeWithTag("bench_scan_stand_button").performClick()

        composeRule.onNodeWithTag("scanStandManualField").assertExistsWithWait()
        composeRule.onNodeWithTag("scanStandManualField").performTextInput("cupcake://action/next-step")
        runCatching { Espresso.closeSoftKeyboard() }
        composeRule.onNodeWithText("Scan").performClick()
        Thread.sleep(500)

        composeRule.onNodeWithTag("scanStandManualField").performTextInput(reagentPayload)
        runCatching { Espresso.closeSoftKeyboard() }
        composeRule.onNodeWithText("Scan").performClick()
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithText("Confirm").fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(600)
        composeRule.waitForIdle()

        captureWindowScreenshotWithPopups(
            "steps-android",
            "bench-08-scan-stand",
            "Bench Scan Stand continuously reads reagent labels and Bench Action QR cards with a 2.5-second cooldown, surfacing step-linked deduction confirmations inline."
        )

        composeRule.onNodeWithContentDescription("Close").performClick()
        composeRule.waitForIdle()
        if (composeRule.onAllNodesWithText("Cancel").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onAllNodesWithText("Cancel").onFirst().performClick()
            composeRule.waitForIdle()
        }

        composeRule.onNodeWithContentDescription("Audio feedback").assertExistsWithWait()
        composeRule.onNodeWithContentDescription("Audio feedback").performClick()
        composeRule.onNodeWithText("Print / Export Bench QR Deck (PDF)").assertExistsWithWait()
        composeRule.onNodeWithText("Print / Export Bench QR Deck (PDF)").performClick()
        composeRule.onNodeWithText("Share PDF").assertExistsWithWait()
        Thread.sleep(600)
        composeRule.waitForIdle()

        captureWindowScreenshotWithPopups(
            "steps-android",
            "bench-09-qr-deck",
            "Print or share the 8-card Bench Action QR Deck PDF for zero-battery, noise-immune control in Bench Scan Stand."
        )
        composeRule.onNodeWithContentDescription("Close").performClick()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val screenshotsDir = File(context.getExternalFilesDir(null), "manual_screenshots")
        device.executeShellCommand("rm -rf /sdcard/manual_screenshots_qr_32b")
        device.executeShellCommand("cp -r ${screenshotsDir.absolutePath} /sdcard/manual_screenshots_qr_32b")
    }

    private fun captureWindowScreenshotWithPopups(lineup: String, name: String, caption: String) {
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            ?: error("Could not capture full-window screenshot for $name")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.getExternalFilesDir(null), "manual_screenshots")
        val lineupDir = File(root, lineup)
        lineupDir.mkdirs()
        FileOutputStream(File(lineupDir, "$name.png")).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
    }

    private fun SemanticsNodeInteraction.assertExistsWithWait(timeoutMillis: Long = 15_000) {
        runCatching {
            composeRule.waitUntil(timeoutMillis) {
                runCatching { fetchSemanticsNode() }.isSuccess
            }
        }.onFailure { original ->
            runCatching {
                device.executeShellCommand("screencap -p /sdcard/qr_32b_test_diag.png")
            }
            throw original
        }
    }

    private fun signIn(
        baseUrl: String = "http://10.0.2.2:8003/api/v1/",
        username: String = "testuser",
        password: String = "testuser123"
    ) {
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Protocols").fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithText("Add Instance").fetchSemanticsNodes().isNotEmpty()
        }
        if (composeRule.onAllNodesWithText("Protocols").fetchSemanticsNodes().isNotEmpty()) {
            return
        }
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
