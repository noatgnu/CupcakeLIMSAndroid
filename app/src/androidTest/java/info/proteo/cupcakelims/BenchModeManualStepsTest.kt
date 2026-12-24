package info.proteo.cupcakelims

import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.hilt.work.HiltWorkerFactory
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import info.proteo.cupcakelims.bench.data.BenchBLEController
import info.proteo.cupcakelims.bench.data.BenchBLEGATTUUIDs
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class BenchModeManualStepsTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var bleController: BenchBLEController

    @Before
    fun setUp() {
        hiltRule.inject()
        initializeTestWorkManager(InstrumentationRegistry.getInstrumentation().targetContext, workerFactory)
    }

    @Test
    fun captureBenchModeManualSteps() {
        signInIfNeeded()

        composeRule.onNodeWithText("Sessions").assertExistsWithWait()
        composeRule.onNodeWithText("Sessions").performClick()

        if (composeRule.onAllNodesWithText("Rab10 Prep, Batch 12", substring = true).fetchSemanticsNodes().isEmpty()) {
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithText("Rab10 Prep, Batch 12", substring = true).fetchSemanticsNodes().isNotEmpty() ||
                    composeRule.onAllNodesWithText("Sync Now").fetchSemanticsNodes().isNotEmpty()
            }
            if (composeRule.onAllNodesWithText("Rab10 Prep, Batch 12", substring = true).fetchSemanticsNodes().isEmpty() &&
                composeRule.onAllNodesWithText("Sync Now").fetchSemanticsNodes().isNotEmpty()
            ) {
                composeRule.onAllNodesWithText("Sync Now").onFirst().performClick()
            }
        }

        composeRule.onNode(hasText("Rab10 Prep, Batch 12", substring = true)).assertExistsWithWait(25_000)
        composeRule.onNode(hasText("Rab10 Prep, Batch 12", substring = true)).performClick()

        composeRule.onNodeWithContentDescription("Bench Mode").assertExistsWithWait()
        composeRule.onNodeWithContentDescription("Bench Mode").performClick()

        composeRule.onNodeWithTag("benchCommandField").assertExistsWithWait()
        moveBenchToTimedStep()
        composeRule.waitForIdle()
        Thread.sleep(600)
        val isTablet = InstrumentationRegistry.getInstrumentation().targetContext.resources.configuration.smallestScreenWidthDp >= 600
        if (isTablet) {
            composeRule.captureManualScreenshot(
                "gui-android-tablet",
                "bench-mode-tablet",
                "On Android tablets, Bench Mode uses a two-pane layout with rich step instructions and timers on the left and live status, hotkeys, notes, and command history on the right."
            )
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val screenshotsDir = File(context.getExternalFilesDir(null), "manual_screenshots")
            val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            device.executeShellCommand("rm -rf /sdcard/manual_screenshots_bench_tablet")
            device.executeShellCommand("cp -r ${screenshotsDir.absolutePath} /sdcard/manual_screenshots_bench_tablet")
            return
        }
        composeRule.captureManualScreenshot(
            "steps-android",
            "bench-01-open",
            "Bench Mode displays the active protocol step, its reagents, an embedded timer, status bar, and push-to-talk controls."
        )

        val commandField = composeRule.onNodeWithTag("benchCommandField")
        commandField.performTextInput("Note: culture fully opaque in the morning")
        composeRule.onNodeWithText("Run").performClick()
        runCatching { Espresso.closeSoftKeyboard() }
        waitForAnyText("Added note to step")

        commandField.performTextInput("Start timer")
        composeRule.onNodeWithText("Run").performClick()
        runCatching { Espresso.closeSoftKeyboard() }
        waitForAnyText("Timer started")
        Thread.sleep(1000)
        composeRule.waitForIdle()
        composeRule.captureManualScreenshot(
            "steps-android",
            "bench-02-command-timer",
            "Voice or typed commands update timers and append timestamped step notes offline, logged in the command audit trail."
        )

        commandField.performTextInput("Reset timer")
        composeRule.onNodeWithText("Run").performClick()
        runCatching { Espresso.closeSoftKeyboard() }
        composeRule.onNodeWithText("Confirm").assertExistsWithWait()
        composeRule.onNodeWithText("Confirm").performScrollTo()
        composeRule.onNodeWithText("Confirm").performClick()
        waitForAnyText("Timer reset")
        Thread.sleep(400)

        commandField.performTextInput("Variation: shaken at 200 rpm instead of 180")
        composeRule.onNodeWithText("Run").performClick()
        runCatching { Espresso.closeSoftKeyboard() }
        composeRule.onNodeWithText("Confirm").assertExistsWithWait()
        composeRule.onNodeWithText("Confirm").performScrollTo()
        Thread.sleep(500)
        composeRule.waitForIdle()
        composeRule.captureManualScreenshot(
            "steps-android",
            "bench-03-confirmation",
            "State-changing commands such as variations, reagent deductions, and metadata edits require explicit Confirm or Cancel approval."
        )

        composeRule.onNodeWithText("Confirm").performClick()
        Thread.sleep(800)
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Audio feedback").performClick()
        composeRule.onNode(hasText("Full Readback", substring = true)).assertExistsWithWait()
        Thread.sleep(400)
        composeRule.waitForIdle()
        captureWindowScreenshotWithPopups(
            "steps-android",
            "bench-04-controls-menu"
        )

        composeRule.onNode(hasText("Full Readback", substring = true)).performClick()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithContentDescription("Back").assertExistsWithWait()
        composeRule.onNodeWithContentDescription("Back").performClick()

        composeRule.onNodeWithText("More").assertExistsWithWait()
        composeRule.onNodeWithText("More").performClick()
        composeRule.onNode(hasText("Transcription")).performScrollTo().performClick()
        composeRule.onNodeWithText("Bench Mode Wake Word").performScrollTo()
        composeRule.onNodeWithText("Noisy Fume Hood").performScrollTo()
        Thread.sleep(500)
        composeRule.waitForIdle()
        composeRule.captureManualScreenshot(
            "steps-android",
            "bench-05-settings",
            "Settings > Transcription lets you download the offline sherpa-onnx wake-word model, customize the wake phrase, choose lab noise sensitivity, and add domain vocabulary."
        )

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val screenshotsDir = File(context.getExternalFilesDir(null), "manual_screenshots")
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.executeShellCommand("rm -rf /sdcard/manual_screenshots_bench")
        device.executeShellCommand("cp -r ${screenshotsDir.absolutePath} /sdcard/manual_screenshots_bench")
    }

    @Test
    fun captureBenchSLMManualSteps() {
        signInIfNeeded()

        composeRule.onNodeWithText("Storage").assertExistsWithWait()
        composeRule.onNodeWithText("Storage").performClick()
        Thread.sleep(1500)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Sessions").assertExistsWithWait()
        composeRule.onNodeWithText("Sessions").performClick()

        if (composeRule.onAllNodesWithText("Rab10 Prep, Batch 12", substring = true).fetchSemanticsNodes().isEmpty()) {
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithText("Rab10 Prep, Batch 12", substring = true).fetchSemanticsNodes().isNotEmpty() ||
                    composeRule.onAllNodesWithText("Sync Now").fetchSemanticsNodes().isNotEmpty()
            }
            if (composeRule.onAllNodesWithText("Rab10 Prep, Batch 12", substring = true).fetchSemanticsNodes().isEmpty() &&
                composeRule.onAllNodesWithText("Sync Now").fetchSemanticsNodes().isNotEmpty()
            ) {
                composeRule.onAllNodesWithText("Sync Now").onFirst().performClick()
            }
        }

        composeRule.onNode(hasText("Rab10 Prep, Batch 12", substring = true)).assertExistsWithWait(25_000)
        composeRule.onNode(hasText("Rab10 Prep, Batch 12", substring = true)).performClick()

        composeRule.onNodeWithContentDescription("Bench Mode").assertExistsWithWait()
        composeRule.onNodeWithContentDescription("Bench Mode").performClick()

        composeRule.onNodeWithTag("benchCommandField").assertExistsWithWait()
        moveBenchToTimedStep()
        composeRule.waitForIdle()
        Thread.sleep(500)

        composeRule.onNodeWithContentDescription("Audio feedback").performClick()
        composeRule.onNode(hasText("Free-Form SLM Narration", substring = true)).assertExistsWithWait()
        Thread.sleep(400)
        composeRule.waitForIdle()
        captureWindowScreenshotWithPopups("steps-android", "bench-04-controls-menu")

        val slmNode = composeRule.onNode(hasText("Free-Form SLM Narration", substring = true))
        val slmText = runCatching {
            slmNode.fetchSemanticsNode().config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString("")
        }.getOrNull().orEmpty()
        if (!slmText.contains("✓")) {
            slmNode.performClick()
        } else {
            composeRule.onNode(hasText("Full Readback", substring = true)).performClick()
        }
        Thread.sleep(400)
        composeRule.waitForIdle()

        val commandField = composeRule.onNodeWithTag("benchCommandField")
        commandField.performTextInput(
            "Used 60 mg/L of Kanamycin Monosulphate instead of 50, OD was 0.8, starting incubation at 37 degrees."
        )
        composeRule.onNodeWithText("Run").performClick()
        runCatching { Espresso.closeSoftKeyboard() }

        composeRule.onNodeWithText("Confirm").assertExistsWithWait(15_000)
        composeRule.onNodeWithText("Confirm").performScrollTo()
        Thread.sleep(500)
        composeRule.waitForIdle()
        composeRule.captureManualScreenshot(
            "steps-android",
            "bench-10-slm-proposal",
            "Experimental on-device SLM breaks free-form multi-clause narration into a reviewable checklist of reagent deductions, variations, notes, and timers with the verbatim transcript preserved."
        )

        composeRule.onNodeWithText("Cancel").performClick()
        Thread.sleep(400)
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithContentDescription("Back").assertExistsWithWait()
        composeRule.onNodeWithContentDescription("Back").performClick()

        composeRule.onNodeWithText("More").assertExistsWithWait()
        composeRule.onNodeWithText("More").performClick()
        composeRule.onNode(hasText("Transcription")).performScrollTo().performClick()
        composeRule.onNodeWithText("Bench Mode On-Device SLM").performScrollTo()
        composeRule.onNodeWithText("Enable Free-Form Multi-Entity Narration").performScrollTo()
        Thread.sleep(500)
        composeRule.waitForIdle()
        composeRule.captureManualScreenshot(
            "steps-android",
            "bench-05-settings",
            "More > Transcription configures the offline sherpa-onnx wake-word model, experimental on-device MediaPipe SLM download or local import, Bench Action QR Deck export, and custom vocabulary."
        )

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val screenshotsDir = File(context.getExternalFilesDir(null), "manual_screenshots")
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.executeShellCommand("rm -rf /sdcard/manual_screenshots_slm")
        device.executeShellCommand("cp -r ${screenshotsDir.absolutePath} /sdcard/manual_screenshots_slm")
    }

    @Test
    fun captureBenchBLEManualSteps() {
        try {
            signInIfNeeded()

            composeRule.onNodeWithText("Sessions").assertExistsWithWait()
            composeRule.onNodeWithText("Sessions").performClick()

            if (composeRule.onAllNodesWithText("Rab10 Prep, Batch 12", substring = true).fetchSemanticsNodes().isEmpty()) {
                composeRule.waitUntil(10_000) {
                    composeRule.onAllNodesWithText("Rab10 Prep, Batch 12", substring = true).fetchSemanticsNodes().isNotEmpty() ||
                        composeRule.onAllNodesWithText("Sync Now").fetchSemanticsNodes().isNotEmpty()
                }
                if (composeRule.onAllNodesWithText("Rab10 Prep, Batch 12", substring = true).fetchSemanticsNodes().isEmpty() &&
                    composeRule.onAllNodesWithText("Sync Now").fetchSemanticsNodes().isNotEmpty()
                ) {
                    composeRule.onAllNodesWithText("Sync Now").onFirst().performClick()
                }
            }

            composeRule.onNode(hasText("Rab10 Prep, Batch 12", substring = true)).assertExistsWithWait(25_000)
            composeRule.onNode(hasText("Rab10 Prep, Batch 12", substring = true)).performClick()

            composeRule.onNodeWithContentDescription("Bench Mode").assertExistsWithWait()
            composeRule.onNodeWithContentDescription("Bench Mode").performClick()

            composeRule.onNodeWithTag("benchCommandField").assertExistsWithWait()
        moveBenchToTimedStep()
            composeRule.waitForIdle()
            Thread.sleep(400)

            bleController.injectSimulatedPacket(
                characteristicUuid = BenchBLEGATTUUIDs.NORDIC_UART_TX_CHAR,
                data = "pH 7.42, 23.4 C\r\n".toByteArray(),
                deviceName = "BLE pH/Temp Sensor"
            )
            composeRule.waitForIdle()
            Thread.sleep(400)

            composeRule.onNodeWithContentDescription("Audio feedback").performClick()
            composeRule.onNode(hasText("BLE Lab Sensors", substring = true)).assertExistsWithWait()
            Thread.sleep(400)
            composeRule.waitForIdle()
            captureWindowScreenshotWithPopups("steps-android", "bench-04-controls-menu")

            composeRule.onNode(hasText("BLE Lab Sensors", substring = true)).performClick()
            composeRule.onNodeWithTag("bleLogSnapshotButton").assertExistsWithWait()
            Thread.sleep(500)
            composeRule.waitForIdle()
            captureWindowScreenshotWithPopups("steps-android", "bench-11-ble-sensors")

            composeRule.onNodeWithTag("bleLogSnapshotButton").performClick()
            Thread.sleep(600)
            composeRule.onNodeWithText("Done").performClick()
            composeRule.onNodeWithTag("benchQuickLogBLEButton").assertExistsWithWait()
            waitForAnyText("Logged BLE reading")
            composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("[BLE · BLE pH/Temp Sensor]", substring = true))
            Thread.sleep(500)
            composeRule.waitForIdle()
            composeRule.captureManualScreenshot(
                "steps-android",
                "bench-12-ble-live-logged",
                "Connected BLE instruments appear in Bench Mode's live status card with a one-tap Log button, writing timestamped readings offline to the active step's notes and command audit trail."
            )

            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val screenshotsDir = File(context.getExternalFilesDir(null), "manual_screenshots")
            val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            device.executeShellCommand("rm -rf /sdcard/manual_screenshots_ble")
            device.executeShellCommand("cp -r ${screenshotsDir.absolutePath} /sdcard/manual_screenshots_ble")
        } finally {
            bleController.disconnect()
        }
    }

    @Test
    fun captureBenchWearManualSteps() {
        signInIfNeeded()

        composeRule.onNodeWithText("Sessions").assertExistsWithWait()
        composeRule.onNodeWithText("Sessions").performClick()

        if (composeRule.onAllNodesWithText("Rab10 Prep, Batch 12", substring = true).fetchSemanticsNodes().isEmpty()) {
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithText("Rab10 Prep, Batch 12", substring = true).fetchSemanticsNodes().isNotEmpty() ||
                    composeRule.onAllNodesWithText("Sync Now").fetchSemanticsNodes().isNotEmpty()
            }
            if (composeRule.onAllNodesWithText("Rab10 Prep, Batch 12", substring = true).fetchSemanticsNodes().isEmpty() &&
                composeRule.onAllNodesWithText("Sync Now").fetchSemanticsNodes().isNotEmpty()
            ) {
                composeRule.onAllNodesWithText("Sync Now").onFirst().performClick()
            }
        }

        composeRule.waitUntil(25_000) {
            composeRule.onAllNodesWithText("Rab10 Prep, Batch 12", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        val sessionCount = composeRule.onAllNodesWithText("Rab10 Prep, Batch 12", substring = true).fetchSemanticsNodes().size
        var openedSessionWithSteps = false
        for (index in 0 until sessionCount) {
            composeRule.onAllNodesWithText("Rab10 Prep, Batch 12", substring = true)[index].performClick()
            openedSessionWithSteps = runCatching {
                composeRule.waitUntil(5_000) {
                    composeRule.onAllNodesWithText("Using a 200", substring = true).fetchSemanticsNodes().isNotEmpty()
                }
            }.isSuccess
            if (openedSessionWithSteps) break
            composeRule.onNodeWithContentDescription("Back").performClick()
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText("Rab10 Prep, Batch 12", substring = true).fetchSemanticsNodes().size == sessionCount
            }
        }
        assert(openedSessionWithSteps) { "One Rab10 Prep, Batch 12 session should have the protocol attached" }

        runCatching {
            composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText("Not Now").fetchSemanticsNodes().isNotEmpty() }
        }
        if (composeRule.onAllNodesWithText("Not Now").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithText("Not Now").performClick()
            composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText("Not Now").fetchSemanticsNodes().isEmpty() }
        }
        composeRule.onNodeWithContentDescription("More options").assertExistsWithWait()
        composeRule.onNodeWithContentDescription("More options").performClick()
        composeRule.onNodeWithTag("openSessionFoldersButton").assertExistsWithWait()
        composeRule.waitForIdle()
        Thread.sleep(400)
        captureWindowScreenshotWithPopups("steps-android", "session-08-overflow")
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).pressBack()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("openSessionFoldersButton").fetchSemanticsNodes().isEmpty()
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sessionViewOptionsButton").assertExistsWithWait()
        composeRule.onNodeWithTag("sessionViewOptionsButton").performClick()
        composeRule.onNodeWithTag("pinSessionToWearToggle").assertExistsWithWait()
        composeRule.onNodeWithTag("pinSessionToWearToggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pinSessionToWearToggle").assertIsOn()
        Thread.sleep(400)
        composeRule.waitForIdle()
        captureWindowScreenshotWithPopups("steps-android", "bench-13-wear-pin-android")

        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.pressBack()
        composeRule.waitForIdle()
        Thread.sleep(300)

        composeRule.onNodeWithContentDescription("Bench Mode").assertExistsWithWait()
        composeRule.onNodeWithContentDescription("Bench Mode").performClick()
        composeRule.onNodeWithTag("benchCommandField").assertExistsWithWait()
        moveBenchToTimedStep()
        composeRule.waitForIdle()
        Thread.sleep(400)

        composeRule.onNodeWithContentDescription("Audio feedback").performClick()
        composeRule.onNodeWithTag("benchMenuSyncWearButton").assertExistsWithWait()
        composeRule.onNodeWithTag("benchMenuSyncWearButton").performClick()
        composeRule.waitForIdle()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val screenshotsDir = File(context.getExternalFilesDir(null), "manual_screenshots")
        device.executeShellCommand("rm -rf /sdcard/manual_screenshots_wear")
        device.executeShellCommand("cp -r ${screenshotsDir.absolutePath} /sdcard/manual_screenshots_wear")
    }

    @Test
    fun captureBenchOCRManualSteps() {
        val testContext = InstrumentationRegistry.getInstrumentation().context
        val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        val staticFile = File(targetContext.cacheDir, "manual_ocr_ph_temp_static.png")
        val streamFile = File(targetContext.cacheDir, "manual_ocr_titration_ph_20s.mp4")
        testContext.assets.open("ocr_fixtures/ph_temp_static.png").use { input ->
            staticFile.outputStream().use { output -> input.copyTo(output) }
        }
        testContext.assets.open("ocr_fixtures/titration_ph_20s.mp4").use { input ->
            streamFile.outputStream().use { output -> input.copyTo(output) }
        }
        info.proteo.cupcakelims.bench.ui.BenchOCRTestHooks.staticFixtureFile = staticFile
        info.proteo.cupcakelims.bench.ui.BenchOCRTestHooks.streamFixtureFile = streamFile

        try {
            signInIfNeeded()

            composeRule.onNodeWithText("Sessions").assertExistsWithWait()
            composeRule.onNodeWithText("Sessions").performClick()

            if (composeRule.onAllNodesWithText("Rab10 Prep, Batch 12", substring = true).fetchSemanticsNodes().isEmpty()) {
                composeRule.waitUntil(10_000) {
                    composeRule.onAllNodesWithText("Rab10 Prep, Batch 12", substring = true).fetchSemanticsNodes().isNotEmpty() ||
                        composeRule.onAllNodesWithText("Sync Now").fetchSemanticsNodes().isNotEmpty()
                }
                if (composeRule.onAllNodesWithText("Rab10 Prep, Batch 12", substring = true).fetchSemanticsNodes().isEmpty() &&
                    composeRule.onAllNodesWithText("Sync Now").fetchSemanticsNodes().isNotEmpty()
                ) {
                    composeRule.onAllNodesWithText("Sync Now").onFirst().performClick()
                }
            }

            composeRule.onNode(hasText("Rab10 Prep, Batch 12", substring = true)).assertExistsWithWait(25_000)
            composeRule.onNode(hasText("Rab10 Prep, Batch 12", substring = true)).performClick()

            composeRule.onNodeWithContentDescription("Bench Mode").assertExistsWithWait()
            composeRule.onNodeWithContentDescription("Bench Mode").performClick()

            val commandField = composeRule.onNodeWithTag("benchCommandField")
            commandField.assertExistsWithWait()
            commandField.performTextInput("Read pH")
            composeRule.onNodeWithText("Run").performClick()
            runCatching { Espresso.closeSoftKeyboard() }

            composeRule.onNodeWithTag("bench_ocr_read_display").assertExistsWithWait(10_000)
            Thread.sleep(600)
            composeRule.onNodeWithTag("bench_ocr_read_display").performScrollTo().performClick()

            composeRule.onNodeWithTag("bench_ocr_save_static").assertExistsWithWait(15_000)
            composeRule.onNodeWithTag("bench_ocr_save_static").performScrollTo()
            Thread.sleep(600)
            composeRule.waitForIdle()
            captureWindowScreenshotWithPopups("steps-android", "bench-06-ocr-static")

            composeRule.onNodeWithText("Stream -> WebVTT").performScrollTo().performClick()
            composeRule.onNodeWithTag("bench_ocr_analyze_video").assertExistsWithWait(10_000)
            Thread.sleep(600)
            composeRule.onNodeWithTag("bench_ocr_analyze_video").performScrollTo().performClick()

            composeRule.onNodeWithTag("bench_ocr_save_stream").assertExistsWithWait(30_000)
            composeRule.onNodeWithTag("bench_ocr_save_stream").performScrollTo()
            Thread.sleep(600)
            composeRule.waitForIdle()
            captureWindowScreenshotWithPopups("steps-android", "bench-07-ocr-stream")

            val screenshotsDir = File(targetContext.getExternalFilesDir(null), "manual_screenshots")
            val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            device.executeShellCommand("rm -rf /sdcard/manual_screenshots_ocr")
            device.executeShellCommand("cp -r ${screenshotsDir.absolutePath} /sdcard/manual_screenshots_ocr")
        } finally {
            info.proteo.cupcakelims.bench.ui.BenchOCRTestHooks.staticFixtureFile = null
            info.proteo.cupcakelims.bench.ui.BenchOCRTestHooks.streamFixtureFile = null
        }
    }

    private fun SemanticsNodeInteraction.assertExistsWithWait(timeoutMillis: Long = 15_000) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching { fetchSemanticsNode() }.isSuccess
        }
    }

    private fun moveBenchToTimedStep() {
        if (composeRule.onAllNodesWithText("Incubate at", substring = true).fetchSemanticsNodes().isNotEmpty()) return
        composeRule.onAllNodesWithContentDescription("Next step").onFirst().performClick()
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithText("Incubate at", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForAnyText(substring: String, timeoutMillis: Long = 15_000) {
        composeRule.waitUntil(timeoutMillis) {
            composeRule.onAllNodesWithText(substring, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun captureWindowScreenshotWithPopups(lineup: String, name: String) {
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            ?: error("Could not capture full-window screenshot for $name")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val lineupDir = File(File(context.getExternalFilesDir(null), "manual_screenshots"), lineup)
        lineupDir.mkdirs()
        FileOutputStream(File(lineupDir, "$name.png")).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
    }

    private fun signInIfNeeded(
        baseUrl: String = "http://10.0.2.2:8003/api/v1/",
        username: String = "testuser",
        password: String = "testuser123"
    ) {
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Sessions").fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithText("Add Instance").fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithText("10.0.2.2", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        if (composeRule.onAllNodesWithText("Sessions").fetchSemanticsNodes().isNotEmpty()) {
            return
        }
        if (composeRule.onAllNodesWithText("10.0.2.2", substring = true).fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onAllNodesWithText("10.0.2.2", substring = true).onFirst().performClick()
            composeRule.waitUntil(15_000) {
                composeRule.onAllNodesWithText("Sessions").fetchSemanticsNodes().isNotEmpty() ||
                    runCatching { composeRule.onNodeWithTag("loginUsernameField").fetchSemanticsNode() }.isSuccess
            }
            if (composeRule.onAllNodesWithText("Sessions").fetchSemanticsNodes().isNotEmpty()) {
                return
            }
        } else {
            composeRule.onNodeWithText("Add Instance").performClick()
            composeRule.onNodeWithTag("addInstanceBaseUrlField").assertExistsWithWait()
            composeRule.onNodeWithTag("addInstanceBaseUrlField").performTextInput(baseUrl)
            composeRule.onNodeWithTag("addInstanceContinueButton").performClick()
        }
        composeRule.onNodeWithTag("loginUsernameField").assertExistsWithWait()
        composeRule.onNodeWithTag("loginUsernameField").performTextInput(username)
        composeRule.onNodeWithTag("loginPasswordField").performTextInput(password)
        composeRule.onNodeWithTag("loginSignInButton").performClick()
    }
}
