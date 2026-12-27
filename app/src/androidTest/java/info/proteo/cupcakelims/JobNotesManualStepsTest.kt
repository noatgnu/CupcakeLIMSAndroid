package info.proteo.cupcakelims

import android.Manifest
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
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
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.OntologyPreferencesStore
import info.proteo.cupcakelims.core.storage.TranscriptionStore
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.downloads.RangeDownloader
import info.proteo.cupcakelims.session.ui.AudioRecorderTestHooks
import info.proteo.cupcakelims.transcription.data.TranscriptionEngineKind
import info.proteo.cupcakelims.transcription.data.WhisperModelStore
import info.proteo.cupcakelims.transcription.queue.TranscriptionQueue
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class JobNotesManualStepsTest {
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

    @Inject
    lateinit var transcriptionQueue: TranscriptionQueue

    @Inject
    lateinit var instanceRepository: InstanceRepository

    @Inject
    lateinit var databaseProvider: CupcakeDatabaseProvider

    @Inject
    lateinit var ontologyPreferencesStore: OntologyPreferencesStore

    private val arguments = InstrumentationRegistry.getArguments()
    private val baseUrl = arguments.getString("baseUrl") ?: "http://10.0.2.2:8003/api/v1/"
    private val whisperVariant = arguments.getString("whisperVariant") ?: "base"
    private val jobName = "HEp-3 follow-up run"
    private val textNote = "Samples are in the -80 freezer, rack B. Please run them with the 60 min gradient."
    private val client = OkHttpClient()
    private var token: String? = null
    private var jobId = 0L

    @Before
    fun setUp() {
        hiltRule.inject()
        val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .grantRuntimePermission(targetContext.packageName, Manifest.permission.RECORD_AUDIO)
        initializeTestWorkManager(targetContext, workerFactory)
        val login = request("auth/login/", json = JSONObject().put("username", "testuser").put("password", "testuser123"))
        token = login.getString("access_token")
        val userId = login.getJSONObject("user").getLong("id")
        val jobs = request("instrument-jobs/?limit=500").getJSONArray("results")
        val source = (0 until jobs.length()).map(jobs::getJSONObject).first { it.optString("job_name") == "HEp-3 dormancy (PXD036453)" }
        (0 until jobs.length()).map(jobs::getJSONObject).filter { it.optString("job_name") == jobName }
            .forEach { runCatching { request("instrument-jobs/${it.getLong("id")}/", method = "DELETE") } }
        jobId = request(
            "instrument-jobs/",
            json = JSONObject().put("job_name", jobName).put("job_type", "analysis")
                .put("lab_group", source.getLong("lab_group")).put("staff", JSONArray().put(userId))
        ).getLong("id")

        val chosen = modelStore.variants.first { it.id == whisperVariant }
        runBlocking {
            if (!modelStore.isDownloaded(chosen)) {
                val partial = File(targetContext.cacheDir, "test-model.part")
                RangeDownloader(OkHttpClient()).fetch(chosen.downloadUrl, partial, chosen.approximateBytes) { _, _ -> }
                modelStore.install(chosen.id, partial)
            }
            transcriptionStore.setEngineKind(TranscriptionEngineKind.WHISPER)
            transcriptionStore.setSpokenLanguage("fr-FR")
            ontologyPreferencesStore.markPreloadPromptAnswered()
        }
        val fixture = File(targetContext.cacheDir, "manual_job_note_fr_centrifuge.wav")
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
        if (jobId != 0L) runCatching { request("instrument-jobs/$jobId/", method = "DELETE") }
    }

    @Test
    fun captureJobNotesManualSteps() {
        signIn()
        composeRule.onNodeWithText("Jobs").await().performClick()
        composeRule.onNodeWithText("Sync Now").await().performClick()
        composeRule.onNodeWithTag("jobSearchField").await().performTextInput(jobName)
        Espresso.closeSoftKeyboard()
        composeRule.onNode(hasText(jobName) and !hasSetTextAction()).await().performClick()

        composeRule.onNodeWithTag("jobNotesEmpty").await().performScrollTo()
        composeRule.onNodeWithTag("jobNoteRole_user").performClick().assertIsSelected()
        composeRule.onNodeWithTag("addJobNoteButton").performScrollTo()
        composeRule.waitForIdle()
        composeRule.captureManualScreenshot(
            "steps-android", "job-notes-01-empty",
            "The Notes section at the bottom of a job, posting as the requester.", fullWindow = true
        )

        composeRule.onNodeWithTag("addJobNoteButton").performClick()
        composeRule.onNodeWithTag("annotationKind_text").await()
        composeRule.captureManualScreenshot(
            "steps-android", "job-notes-02-add",
            "Add note offers text, photo, video, sketch and audio.", fullWindow = true
        )
        composeRule.onNodeWithTag("annotationKind_text").performClick()
        composeRule.onNodeWithTag("jobNoteTextField").await().performTextInput(textNote)
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithTag("saveJobNoteButton").performClick()
        composeRule.waitUntil(20_000) { composeRule.onAllNodesWithText(textNote).fetchSemanticsNodes().isNotEmpty() }

        val instanceId = instanceRepository.currentContext().instanceIdOrNull()
        val dao = databaseProvider.databaseFor(instanceId).jobNoteDao()
        composeRule.onNodeWithTag("jobNoteRole_staff").performScrollTo().performClick().assertIsSelected()
        composeRule.onNodeWithTag("addJobNoteButton").performScrollTo().performClick()
        composeRule.onNodeWithTag("annotationKind_audio").await().performClick()
        composeRule.onNodeWithText("Start Recording").await().performClick()
        composeRule.onNodeWithText("Recording ready", substring = true).await()
        composeRule.onNodeWithText("Save").performClick()
        composeRule.waitUntil(20_000) { composeRule.onAllNodesWithText("Record Audio").fetchSemanticsNodes().isEmpty() }

        composeRule.waitUntil(600_000) { runBlocking { transcriptionQueue.pendingCount(instanceId) } == 0 }
        composeRule.waitUntil(60_000) {
            runBlocking { dao.all() }.any { it.annotationType == "audio" && it.serverId != null && it.transcription != null }
        }
        val audio = runBlocking { dao.all() }.first { it.annotationType == "audio" }
        assertEquals("staff", audio.role)
        assertTrue("Transcript: ${audio.transcription}", audio.transcription.orEmpty().contains("surnageant", ignoreCase = true))
        val text = runBlocking { dao.all() }.first { it.annotationType == "text" }
        assertEquals("user", text.role)
        assertEquals("user", request("instrument-job-annotations/${text.serverId}/").optString("role"))
        assertEquals("staff", request("instrument-job-annotations/${audio.serverId}/").optString("role"))

        composeRule.waitUntil(30_000) {
            composeRule.onAllNodesWithText("surnageant", substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithTag("deviceTranscriptionStatus_${audio.clientId}").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag("addJobNoteButton").performScrollTo()
        composeRule.waitForIdle()
        composeRule.captureManualScreenshot(
            "steps-android", "job-notes-03-notes",
            "A requester note and a core staff audio note, each with its colour indicator and the transcript.", fullWindow = true
        )
        copyScreenshotsOut()
    }

    private fun copyScreenshotsOut() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val screenshotsDir = File(context.getExternalFilesDir(null), "manual_screenshots")
        val device = androidx.test.uiautomator.UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.executeShellCommand("rm -rf /sdcard/manual_screenshots_job_notes")
        device.executeShellCommand("cp -r ${screenshotsDir.absolutePath} /sdcard/manual_screenshots_job_notes")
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

    private fun SemanticsNodeInteraction.await(): SemanticsNodeInteraction {
        composeRule.waitUntil(20_000) { runCatching { fetchSemanticsNode() }.isSuccess }
        return this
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
