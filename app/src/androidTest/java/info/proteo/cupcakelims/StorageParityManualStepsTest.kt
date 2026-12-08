package info.proteo.cupcakelims

import android.graphics.Bitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class StorageParityManualStepsTest {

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
    fun captureStorageParityManualSteps() {
        signIn()
        ensureLabGroupsSynced()

        composeRule.onNodeWithText("Storage").assertExistsWithWait()
        composeRule.onNodeWithText("Storage").performClick()

        composeRule.onNodeWithTag("storageSearchField").assertExistsWithWait()
        composeRule.onNodeWithTag("storageSearchField").performTextInput("Lab A Freezer")
        composeRule.waitForIdle()
        val labAFreezerRow = composeRule.onNode(hasText("Lab A Freezer", substring = true) and !hasSetTextAction())
        labAFreezerRow.assertExistsWithWait()
        labAFreezerRow.performClick()

        composeRule.onNodeWithContentDescription("Manage access").assertExistsWithWait()

        composeRule.onNodeWithContentDescription("Scan barcode").performClick()
        composeRule.onNodeWithText("Scan Single Barcode").assertExistsWithWait()
        composeRule.onNodeWithText("Scan Single Barcode").performClick()
        composeRule.onNodeWithText("Scan Barcode or QR Label").assertExistsWithWait()
        Thread.sleep(800)
        composeRule.waitForIdle()
        captureWindowScreenshotWithPopups(
            "steps-android",
            "storage-10-scan-barcode",
            "Scan Barcode reads 1D barcodes, QR codes, and DataMatrix labels to open a matching reagent or storage location, or filter by a barcode with no match."
        )
        composeRule.onNodeWithContentDescription("Close").performClick()

        composeRule.onNodeWithContentDescription("Manage access").performClick()
        composeRule.onNodeWithText("Storage Access: Lab A Freezer").assertExistsWithWait()
        val freezerAccessGroup = composeRule.onNode(hasText("Debug Seed Lab Group"))
        freezerAccessGroup.assertExistsWithWait()
        freezerAccessGroup.performClick()
        composeRule.waitForIdle()
        captureWindowScreenshotWithPopups(
            "steps-android",
            "storage-11-location-access",
            "Manage Access on a storage location chooses the lab groups whose members can use it and everything inside it."
        )
        composeRule.onNodeWithText("Cancel").performClick()

        composeRule.onNodeWithTag("storageSearchField").performTextClearance()
        composeRule.waitForIdle()
        val shelf2Row = composeRule.onNode(hasText("Shelf 2", substring = true) and !hasSetTextAction())
        shelf2Row.assertExistsWithWait()
        shelf2Row.performClick()
        composeRule.onNodeWithTag("storageSearchField").assertExistsWithWait()
        composeRule.onNodeWithTag("storageSearchField").performTextClearance()
        composeRule.waitForIdle()
        val box7Row = composeRule.onNode(hasText("Box 7", substring = true) and !hasSetTextAction())
        box7Row.assertExistsWithWait()
        box7Row.performClick()
        composeRule.onNodeWithTag("storageSearchField").assertExistsWithWait()
        composeRule.onNodeWithTag("storageSearchField").performTextClearance()
        composeRule.waitForIdle()
        val trisBaseRow = composeRule.onNode(hasText("Tris base", substring = true) and !hasSetTextAction())
        trisBaseRow.assertExistsWithWait()
        trisBaseRow.performClick()

        composeRule.onNodeWithContentDescription("Manage access").assertExistsWithWait()
        composeRule.onNodeWithContentDescription("Manage access").performClick()
        composeRule.onNodeWithText("Manage Access").assertExistsWithWait()
        val reagentAccessGroup = composeRule.onNode(hasText("Debug Seed Lab Group"))
        reagentAccessGroup.assertExistsWithWait()
        reagentAccessGroup.performClick()
        composeRule.waitForIdle()
        captureWindowScreenshotWithPopups(
            "steps-android",
            "storage-12-reagent-access",
            "Manage Access on a stored reagent shares it with chosen lab groups, specific users, or everyone, beyond its owner."
        )
        composeRule.onNodeWithText("Cancel").performClick()

        composeRule.onNodeWithContentDescription("Edit reagent").performClick()
        composeRule.onNodeWithText("Edit Tris base").assertExistsWithWait()
        composeRule.onNodeWithText("Barcode").performClick()
        composeRule.onNodeWithText("Barcode").performTextInput("7901234567890")
        runCatching { Espresso.closeSoftKeyboard() }
        composeRule.waitForIdle()
        captureWindowScreenshotWithPopups(
            "steps-android",
            "storage-13-reagent-edit",
            "Editing a stored reagent updates its storage location, molecular weight, barcode, expiration, low stock threshold, notes, and sharing, or deletes it."
        )
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Edit Tris base").fetchSemanticsNodes().isEmpty()
        }
        Thread.sleep(500)
        composeRule.waitForIdle()

        if (composeRule.onAllNodesWithText("comment[reduction reagent]", substring = true).fetchSemanticsNodes().isEmpty()) {
            composeRule.onNodeWithText("Add Metadata Field").assertExistsWithWait()
            composeRule.onNodeWithText("Add Metadata Field").performScrollTo()
            composeRule.onNodeWithText("Add Metadata Field").performClick()
            composeRule.onNodeWithText("From Template").assertExistsWithWait()
            composeRule.onNodeWithText("From Template").performClick()
            composeRule.onNodeWithText("Search column templates").assertExistsWithWait()
            composeRule.onNodeWithText("Search column templates").performTextInput("reduction reagent")
            val reductionGroupRow = composeRule.onNodeWithContentDescription("columnTemplateGroup_comment[reduction reagent]")
            reductionGroupRow.assertExistsWithWait(15_000)
            runCatching { Espresso.closeSoftKeyboard() }
            composeRule.waitForIdle()
            captureWindowScreenshotWithPopups(
                "steps-android",
                "storage-14-reagent-metadata-search",
                "Searching SDRF column templates for comment[reduction reagent], the same way as on instruments."
            )

            reductionGroupRow.performClick()
            composeRule.onNodeWithText("ms-proteomics").assertExistsWithWait(10_000)
            composeRule.onNodeWithText("ms-proteomics").performClick()
            composeRule.onNode(hasText("comment[reduction reagent]", substring = true) and hasSetTextAction()).assertExistsWithWait(10_000)
            composeRule.onNodeWithText("Add").performClick()
            composeRule.waitUntil(15_000) {
                composeRule.onAllNodesWithText("Value (optional)").fetchSemanticsNodes().isEmpty()
            }
            composeRule.onNode(hasText("comment[reduction reagent]", substring = true)).performScrollTo()
            composeRule.onNode(hasText("comment[reduction reagent]", substring = true)).performClick()
            composeRule.onNodeWithText("Value").assertExistsWithWait()
            composeRule.onNodeWithText("Value").performTextInput("DTT")
            val dttSuggestion = composeRule.onNodeWithContentDescription("ontologySuggestionRow_Dithiothreitol (DTT)")
            dttSuggestion.assertExistsWithWait(15_000)
            runCatching { Espresso.closeSoftKeyboard() }
            composeRule.waitForIdle()
            captureWindowScreenshotWithPopups(
                "steps-android",
                "storage-15-reagent-metadata-autocomplete",
                "Typing DTT shows live MS ontology suggestions for reduction reagents."
            )

            dttSuggestion.performClick()
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithText("NT=Dithiothreitol (DTT)", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            captureWindowScreenshotWithPopups(
                "steps-android",
                "storage-16-reagent-metadata-filled",
                "Selecting Dithiothreitol (DTT) fills in the formatted SDRF value NT=Dithiothreitol (DTT);AC=PRIDE:0000608."
            )
            composeRule.onNodeWithText("Save").performClick()
            composeRule.waitForIdle()
        } else {
            composeRule.onNode(hasText("comment[reduction reagent]", substring = true)).performScrollTo()
            composeRule.waitForIdle()
            captureWindowScreenshotWithPopups(
                "steps-android",
                "storage-16-reagent-metadata-filled",
                "Selecting Dithiothreitol (DTT) fills in the formatted SDRF value NT=Dithiothreitol (DTT);AC=PRIDE:0000608."
            )
        }

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val screenshotsDir = File(context.getExternalFilesDir(null), "manual_screenshots")
        device.executeShellCommand("rm -rf /sdcard/manual_screenshots_storage_parity")
        device.executeShellCommand("cp -r ${screenshotsDir.absolutePath} /sdcard/manual_screenshots_storage_parity")
    }

    private fun ensureLabGroupsSynced() {
        composeRule.onNodeWithText("More").assertExistsWithWait()
        composeRule.onNodeWithText("More").performClick()
        composeRule.onNodeWithText("Lab Groups").assertExistsWithWait()
        composeRule.onNodeWithText("Lab Groups").performClick()
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Debug Seed Lab Group", substring = true).fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithText("Sync Now").fetchSemanticsNodes().isNotEmpty()
        }
        if (composeRule.onAllNodesWithText("Debug Seed Lab Group", substring = true).fetchSemanticsNodes().isEmpty() &&
            composeRule.onAllNodesWithText("Sync Now").fetchSemanticsNodes().isNotEmpty()
        ) {
            composeRule.onNodeWithText("Sync Now").performClick()
        }
        composeRule.onNode(hasText("Debug Seed Lab Group", substring = true)).assertExistsWithWait(30_000)
        composeRule.onNodeWithContentDescription("Back").performClick()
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

        val manifestFile = File(root, "manifest.json")
        val manifest = if (manifestFile.isFile) {
            org.json.JSONObject(manifestFile.readText())
        } else {
            org.json.JSONObject().put("screenshots", org.json.JSONArray())
        }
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
            screenshots.put(
                org.json.JSONObject().put("name", name).put("lineup", lineup).put("file", file).put("caption", caption)
            )
        }
        manifestFile.writeText(manifest.toString(2))
    }

    private fun SemanticsNodeInteraction.assertExistsWithWait(timeoutMillis: Long = 15_000) {
        runCatching {
            composeRule.waitUntil(timeoutMillis) {
                runCatching { fetchSemanticsNode() }.isSuccess
            }
        }.onFailure { original ->
            runCatching {
                device.executeShellCommand("uiautomator dump /sdcard/storage_parity_test_diag.xml")
            }
            runCatching {
                device.executeShellCommand("screencap -p /sdcard/storage_parity_test_diag.png")
            }
            throw original
        }
    }

    private fun signIn(
        baseUrl: String = "http://10.0.2.2:8002/api/v1/",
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
