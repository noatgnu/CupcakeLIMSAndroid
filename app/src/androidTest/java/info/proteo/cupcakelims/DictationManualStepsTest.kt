package info.proteo.cupcakelims

import android.Manifest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.hilt.work.HiltWorkerFactory
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import info.proteo.cupcakelims.core.storage.TranscriptionStore
import info.proteo.cupcakelims.session.ui.AudioRecorderTestHooks
import info.proteo.cupcakelims.transcription.data.TranscriptionEngineKind
import info.proteo.cupcakelims.transcription.data.WhisperModelStore
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class DictationManualStepsTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var transcriptionStore: TranscriptionStore

    @Inject
    lateinit var modelStore: WhisperModelStore

    private val baseUrl = "http://10.0.2.2:8003/api/v1/"
    private val addAnnotationButton = SemanticsMatcher("add annotation button") {
        val tag = it.config.getOrNull(SemanticsProperties.TestTag)
        tag?.startsWith("addAnnotation_") == true || tag == "session.addTextNote"
    }
    private val client = OkHttpClient()
    private var token: String? = null

    @Before
    fun setUp() {
        hiltRule.inject()
        val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .grantRuntimePermission(targetContext.packageName, Manifest.permission.RECORD_AUDIO)
        initializeTestWorkManager(targetContext, workerFactory)
        token = request("auth/token/", json = JSONObject().put("username", "testuser").put("password", "testuser123"))
            .getString("access")
        removeAllTerms()
        val base = modelStore.variants.first { it.id == "base" }
        runBlocking {
            if (!modelStore.isDownloaded(base)) modelStore.download(base) { }.getOrThrow()
            transcriptionStore.setEngineKind(TranscriptionEngineKind.WHISPER)
            transcriptionStore.setSpokenLanguage("fr-FR")
        }
        val fixture = File(targetContext.cacheDir, "manual_dictation_fr_centrifuge.wav")
        InstrumentationRegistry.getInstrumentation().context.assets.open("dictation_fixtures/fr_centrifuge.wav").use { input ->
            fixture.outputStream().use { output -> input.copyTo(output) }
        }
        AudioRecorderTestHooks.fixtureFile = fixture
        AudioRecorderTestHooks.fixtureDurationSeconds = 8
    }

    @After
    fun tearDown() {
        AudioRecorderTestHooks.fixtureFile = null
        AudioRecorderTestHooks.fixtureDurationSeconds = 0
        runBlocking {
            transcriptionStore.setEngineKind(TranscriptionEngineKind.DEVICE)
            transcriptionStore.setSpokenLanguage("en-US")
        }
        runCatching { removeAllTerms() }
    }

    @Test
    fun captureDictationManualSteps() {
        signIn()

        bottomTab("More").await().performClick()
        composeRule.onNode(hasText("Transcription")).await().performScrollTo().performClick()
        addTerm("RAB8A", "rab eight a", "global")
        composeRule.captureManualScreenshot(
            "steps-android", "dictation-01-my-terms",
            "My Dictation Terms in Settings > Transcription, with a spoken form under Said as."
        )
        Espresso.closeSoftKeyboard()
        Espresso.pressBack()

        composeRule.onNode(hasText("Projects") and hasClickAction()).await().performScrollTo().performClick()
        composeRule.onAllNodesWithText("HEp-3 dormancy study").await().onFirst().performClick()
        addTerm("western blot", null, "project")
        composeRule.captureManualScreenshot(
            "steps-android", "dictation-02-project-terms",
            "A project's Dictation Terms are shared with everyone in the project."
        )
        returnToTabs()

        bottomTab("Protocols").await().performClick()
        composeRule.onAllNodesWithText("HEp-3 Cell Lysis and Tryptic Digestion").await().onFirst().performClick()
        composeRule.onNodeWithContentDescription("More options").await().performClick()
        composeRule.onNodeWithTag("protocolDictationTermsButton").await().performClick()
        addTerm("SDS-PAGE", "s d s page", "protocol")
        composeRule.captureManualScreenshot(
            "steps-android", "dictation-03-protocol-terms",
            "Dictation terms on a protocol are used in every session of that protocol.", fullWindow = true
        )
        returnToTabs()

        bottomTab("Sessions").await().performClick()
        openSessionWithSteps()
        composeRule.onAllNodes(addAnnotationButton).await().onFirst().performScrollTo().performClick()
        composeRule.onNodeWithText("Audio note").await().performClick()
        composeRule.onNodeWithText("Start Recording").await().performClick()
        composeRule.waitUntil(180_000) { composeRule.onAllNodesWithText("Translate to English").fetchSemanticsNodes().isNotEmpty() }
        composeRule.captureManualScreenshot(
            "steps-android", "dictation-04-transcript",
            "A French recording transcribed on the device by Whisper, with Translate to English below the transcript.",
            fullWindow = true
        )
        composeRule.onNodeWithText("Translate to English").performClick()
        composeRule.waitUntil(180_000) { composeRule.onAllNodesWithText("English Translation").fetchSemanticsNodes().isNotEmpty() }
        composeRule.captureManualScreenshot(
            "steps-android", "dictation-05-translation",
            "The English Translation is saved with the recording alongside the original transcript.", fullWindow = true
        )
        composeRule.onNodeWithText("Cancel").performClick()
        copyScreenshotsOut()
    }

    private fun openSessionWithSteps() {
        composeRule.onAllNodesWithText("HEp-3 Dormancy Run 1", substring = true).await()
        val count = composeRule.onAllNodesWithText("HEp-3 Dormancy Run 1", substring = true).fetchSemanticsNodes().size
        for (index in 0 until count) {
            composeRule.onAllNodesWithText("HEp-3 Dormancy Run 1", substring = true)[index].performClick()
            val opened = runCatching {
                composeRule.waitUntil(8_000) {
                    composeRule.onAllNodes(addAnnotationButton).fetchSemanticsNodes().isNotEmpty()
                }
            }.isSuccess
            if (opened) return
            returnToTabs()
            bottomTab("Sessions").await().performClick()
        }
        error("No HEp-3 Dormancy Run 1 session with steps was found")
    }

    private fun addTerm(text: String, spokenForm: String?, scope: String) {
        composeRule.onNodeWithTag("newDictationTermField_$scope").await().performScrollTo().performTextInput(text)
        if (spokenForm != null) {
            composeRule.onNodeWithTag("newDictationSpokenFormField_$scope").performTextInput(spokenForm)
        }
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithTag("addDictationTermButton_$scope").performClick()
        composeRule.onNodeWithTag("removeDictationTermButton_$text").await().performScrollTo()
        composeRule.waitForIdle()
    }

    private fun copyScreenshotsOut() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val screenshotsDir = File(context.getExternalFilesDir(null), "manual_screenshots")
        val device = androidx.test.uiautomator.UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.executeShellCommand("rm -rf /sdcard/manual_screenshots_dictation")
        device.executeShellCommand("cp -r ${screenshotsDir.absolutePath} /sdcard/manual_screenshots_dictation")
    }

    private fun signIn() {
        composeRule.waitUntil(20_000) {
            composeRule.onAllNodesWithText("Jobs").fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithText("Add Instance").fetchSemanticsNodes().isNotEmpty()
        }
        if (composeRule.onAllNodesWithText("Jobs").fetchSemanticsNodes().isNotEmpty()) return
        composeRule.onNodeWithText("Add Instance").performClick()
        composeRule.onNodeWithTag("addInstanceBaseUrlField").await().performTextInput(baseUrl)
        composeRule.onNodeWithTag("addInstanceContinueButton").performClick()
        composeRule.onNodeWithTag("loginUsernameField").await().performTextInput("testuser")
        composeRule.onNodeWithTag("loginPasswordField").performTextInput("testuser123")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithTag("loginSignInButton").performClick()
    }

    private fun returnToTabs() {
        Espresso.closeSoftKeyboard()
        repeat(4) {
            composeRule.waitForIdle()
            if (composeRule.onAllNodes(tabMatcher).fetchSemanticsNodes().isNotEmpty()) return
            val back = composeRule.onAllNodesWithContentDescription("Back")
            if (back.fetchSemanticsNodes().isNotEmpty()) back.onFirst().performClick() else Espresso.pressBack()
        }
    }

    private val tabMatcher = SemanticsMatcher("Role = Tab") { node ->
        node.config.getOrNull(SemanticsProperties.Role) == Role.Tab
    }

    private fun bottomTab(label: String): SemanticsNodeInteraction =
        composeRule.onNode(hasText(label) and tabMatcher)

    private fun SemanticsNodeInteraction.await(): SemanticsNodeInteraction {
        runCatching { composeRule.waitUntil(20_000) { runCatching { fetchSemanticsNode() }.isSuccess } }.onFailure {
            androidx.test.uiautomator.UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
                .dumpWindowHierarchy(File("/sdcard/Download/dictation_dump.xml"))
            throw it
        }
        return this
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteractionCollection.await(): androidx.compose.ui.test.SemanticsNodeInteractionCollection {
        composeRule.waitUntil(20_000) { fetchSemanticsNodes().isNotEmpty() }
        return this
    }

    private fun removeAllTerms() {
        val listing = request("transcription-terms/?limit=500")
        val results = listing.optJSONArray("results") ?: return
        for (index in 0 until results.length()) {
            request("transcription-terms/${results.getJSONObject(index).getLong("id")}/", method = "DELETE")
        }
    }

    private fun request(path: String, json: JSONObject? = null, method: String = if (json == null) "GET" else "POST"): JSONObject {
        val request = Request.Builder().url(baseUrl + path)
            .method(method, json?.toString()?.toRequestBody("application/json".toMediaType()))
        token?.let { request.header("Authorization", "Bearer $it") }
        return client.newCall(request.build()).execute().use { response ->
            val body = response.body?.string().orEmpty()
            check(response.isSuccessful) { "$method $path returned ${response.code}: $body" }
            if (body.isBlank()) JSONObject() else JSONObject(body)
        }
    }
}
