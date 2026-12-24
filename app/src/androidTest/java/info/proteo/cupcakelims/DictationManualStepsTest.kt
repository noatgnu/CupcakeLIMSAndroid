package info.proteo.cupcakelims

import android.Manifest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsOn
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
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.OntologyPreferencesStore
import info.proteo.cupcakelims.core.storage.TranscriptionStore
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.transcription.queue.TranscriptionQueue
import info.proteo.cupcakelims.session.ui.AudioRecorderTestHooks
import info.proteo.cupcakelims.transcription.data.DeviceSpeechTranscriptionEngine
import info.proteo.cupcakelims.transcription.data.TranscriptionEngineKind
import info.proteo.cupcakelims.transcription.data.WhisperModelStore
import java.io.File
import javax.inject.Inject
import info.proteo.cupcakelims.downloads.RangeDownloader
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

    @Inject
    lateinit var transcriptionQueue: TranscriptionQueue

    @Inject
    lateinit var instanceRepository: InstanceRepository

    @Inject
    lateinit var databaseProvider: CupcakeDatabaseProvider

    @Inject
    lateinit var ontologyPreferencesStore: OntologyPreferencesStore

    @Inject
    lateinit var deviceEngine: DeviceSpeechTranscriptionEngine

    private val arguments = InstrumentationRegistry.getArguments()
    private val baseUrl = arguments.getString("baseUrl") ?: "http://10.0.2.2:8003/api/v1/"
    private val whisperVariant = arguments.getString("whisperVariant") ?: "base"
    private val timings = JSONObject()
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
        val chosen = modelStore.variants.first { it.id == whisperVariant }
        modelStore.variants.filter { it.multilingual && it.id != chosen.id }.forEach { modelStore.delete(it) }
        runBlocking {
            if (!modelStore.isDownloaded(chosen)) {
                val started = System.currentTimeMillis()
                val partial = File(targetContext.cacheDir, "test-model.part")
                RangeDownloader(OkHttpClient()).fetch(chosen.downloadUrl, partial, chosen.approximateBytes) { _, _ -> }
                modelStore.install(chosen.id, partial)
                timings.put("modelDownloadMs", System.currentTimeMillis() - started)
            }
            transcriptionStore.setEngineKind(TranscriptionEngineKind.WHISPER)
            transcriptionStore.setSpokenLanguage("fr-FR")
            ontologyPreferencesStore.markPreloadPromptAnswered()
        }
        removeFixtureNotes()
        removeSessionFixtureNotes()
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
        runCatching { removeFixtureNotes() }
    }

    @Test
    fun sessionAudioNoteTranscribesInTheBackground() {
        signIn()
        bottomTab("Sessions").await().performClick()
        openSessionWithSteps()
        val instanceId = instanceRepository.currentContext().instanceIdOrNull()
        val started = System.currentTimeMillis()

        composeRule.onNodeWithTag("addSessionAnnotation").await().performScrollTo().performClick()
        composeRule.onNodeWithTag("annotationKind_audio").await().performClick()
        composeRule.onNodeWithText("Start Recording").await().performClick()
        composeRule.onNodeWithText("Recording ready", substring = true).await()
        composeRule.onNodeWithText("Save").performClick()

        composeRule.waitUntil(20_000) {
            composeRule.onAllNodesWithText("Record Audio").fetchSemanticsNodes().isEmpty() &&
                composeRule.onAllNodesWithText("on this device…", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("sessionAnnotationsSection").performScrollTo()
        composeRule.waitForIdle()
        composeRule.captureManualScreenshot(
            "steps-android", "session-annotations-01-queued",
            "A session audio note is saved straight away and waits in the on-device transcription queue.",
            fullWindow = true
        )

        composeRule.waitUntil(600_000) { runBlocking { transcriptionQueue.pendingCount(instanceId) } == 0 }
        val dao = databaseProvider.databaseFor(instanceId).stepAnnotationDao()
        composeRule.waitUntil(60_000) {
            runBlocking { dao.all() }.any { it.stepClientId.isEmpty() && it.annotationType == "audio" && it.createdAt >= started && it.serverId != null }
        }
        val note = runBlocking { dao.all() }.first {
            it.stepClientId.isEmpty() && it.annotationType == "audio" && it.createdAt >= started
        }
        org.junit.Assert.assertTrue("Transcript: ${note.transcription}", note.transcription.orEmpty().contains("surnageant", ignoreCase = true))
        org.junit.Assert.assertEquals("fr-FR", note.transcriptionLanguage)

        composeRule.waitUntil(30_000) {
            request("session-annotations/${note.serverId}/").optString("transcription").contains("surnageant", ignoreCase = true)
        }
        val server = request("session-annotations/${note.serverId}/")
        org.junit.Assert.assertTrue(server.optBoolean("transcribed"))

        composeRule.waitUntil(30_000) {
            composeRule.onAllNodesWithText("surnageant", substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithText("Uploading audio note", substring = true).fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag("sessionAnnotationsSection").performScrollTo()
        composeRule.waitForIdle()
        composeRule.captureManualScreenshot(
            "steps-android", "session-annotations-02-transcribed",
            "The transcript fills in under the session audio note when the device finishes.",
            fullWindow = true
        )
    }

    @Test
    fun captureDictationManualSteps() {
        signIn()

        bottomTab("More").await().performClick()
        composeRule.onNode(hasText("Transcription")).await().performScrollTo().performClick()
        addTerm("LRRK2", "lark two", "global")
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
        composeRule.onAllNodesWithText("Expression and purification of Rab10 (1-181)").await().onFirst().performClick()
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
        val instanceId = instanceRepository.currentContext().instanceIdOrNull()
        val serverNotesBefore = serverAnnotationIds()

        composeRule.onAllNodes(addAnnotationButton).await().onFirst().performScrollTo().performClick()
        composeRule.onNodeWithTag("annotationKind_audio").await().performClick()
        composeRule.onNodeWithText("Start Recording").await().performClick()
        composeRule.onNodeWithText("Recording ready", substring = true).await()
        composeRule.onNodeWithTag("audio.translateToEnglish").await().performClick().assertIsOn()
        composeRule.waitForIdle()
        composeRule.captureManualScreenshot(
            "steps-android", "dictation-04-record",
            "Record Audio with Also translate to English switched on. Save closes the dialog straight away.",
            fullWindow = true
        )
        val queueStarted = System.currentTimeMillis()
        composeRule.onNodeWithText("Save").performClick()

        composeRule.onAllNodes(addAnnotationButton).await().onFirst().performScrollTo().performClick()
        composeRule.onNodeWithTag("annotationKind_audio").await().performClick()
        composeRule.onNodeWithText("Start Recording").await().performClick()
        composeRule.onNodeWithText("Recording ready", substring = true).await()
        composeRule.onNodeWithText("Save").performClick()
        timings.put("secondNoteSavedAfterMs", System.currentTimeMillis() - queueStarted)

        composeRule.waitUntil(20_000) {
            composeRule.onAllNodesWithText("Record Audio").fetchSemanticsNodes().isEmpty() &&
                composeRule.onAllNodesWithText("on this device…", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodes(addAnnotationButton).onFirst().performScrollTo()
        composeRule.waitForIdle()
        composeRule.captureManualScreenshot(
            "steps-android", "dictation-05-queued",
            "Both notes are saved. Each one shows its place in the on-device transcription queue, with Cancel.",
            fullWindow = true
        )

        composeRule.waitUntil(600_000) { runBlocking { transcriptionQueue.pendingCount(instanceId) } == 0 }
        timings.put("transcribeBothMs", System.currentTimeMillis() - queueStarted)
        val newNotes = runBlocking {
            databaseProvider.databaseFor(instanceId).stepAnnotationDao().all()
                .filter { it.annotationType == "audio" && it.serverId !in serverNotesBefore }
        }
        org.junit.Assert.assertEquals(newNotes.joinToString { "${it.clientId}:${it.serverId}:${it.transcription}" }, 2, newNotes.size)
        newNotes.forEach { note ->
            org.junit.Assert.assertTrue(
                "Transcript for ${note.clientId}: ${note.transcription}",
                note.transcription.orEmpty().contains("surnageant", ignoreCase = true)
            )
            org.junit.Assert.assertEquals("fr-FR", note.transcriptionLanguage)
        }
        org.junit.Assert.assertEquals(1, newNotes.count { !it.translation.isNullOrBlank() })
        composeRule.waitUntil(30_000) {
            composeRule.onAllNodesWithText("English:", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        org.junit.Assert.assertTrue(
            composeRule.onAllNodesWithText("on this device…", substring = true).fetchSemanticsNodes().isEmpty()
        )
        composeRule.onAllNodes(addAnnotationButton).onFirst().performScrollTo()
        composeRule.waitForIdle()

        timings.put("whisperVariant", whisperVariant)
        timings.put("nativeLibrary", info.proteo.cupcakelims.transcription.data.WhisperNative.loadedLibrary)
        timings.put("device", "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
        timings.put("texts", org.json.JSONArray(newNotes.map { "${it.transcription} | ${it.translation}" }))
        File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "manual_screenshots/dictation_timings.json")
            .writeText(timings.toString(2))
        composeRule.captureManualScreenshot(
            "steps-android", "dictation-06-transcribed",
            "The transcripts fill in on their own, with the English translation under the note that asked for it.",
            fullWindow = true
        )
        copyScreenshotsOut()
    }

    @Test
    fun deviceEngineQueueTranscribesWhileTheAppIsInTheBackground() {
        val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        org.junit.Assume.assumeTrue(
            "English on-device speech recognition is not installed on this phone",
            runBlocking { deviceEngine.supportsOnDeviceRecognition("en-US") }
        )
        runBlocking {
            transcriptionStore.setEngineKind(TranscriptionEngineKind.DEVICE)
            transcriptionStore.setSpokenLanguage("en-US")
        }
        val fixture = File(targetContext.cacheDir, "device_dictation_en_centrifuge.wav")
        InstrumentationRegistry.getInstrumentation().context.assets.open("dictation_fixtures/en_centrifuge.wav").use { input ->
            fixture.outputStream().use { output -> input.copyTo(output) }
        }
        AudioRecorderTestHooks.fixtureFile = fixture
        AudioRecorderTestHooks.fixtureDurationSeconds = 6
        val warmUp = runBlocking { runCatching { deviceEngine.transcribe(fixture, "en-US", emptyList()) } }
        android.util.Log.i("DeviceEngineQueueTest", "Warm-up: ${warmUp.getOrNull()?.text ?: warmUp.exceptionOrNull()}")
        org.junit.Assume.assumeTrue("This phone reports English as installed but cannot load the speech pack", warmUp.isSuccess)

        signIn()
        bottomTab("Sessions").await().performClick()
        openSessionWithSteps()
        val instanceId = instanceRepository.currentContext().instanceIdOrNull()
        val serverNotesBefore = serverAnnotationIds()

        repeat(2) {
            composeRule.onAllNodes(addAnnotationButton).await().onFirst().performScrollTo().performClick()
            composeRule.onNodeWithTag("annotationKind_audio").await().performClick()
            composeRule.onNodeWithText("Start Recording").await().performClick()
            composeRule.onNodeWithText("Recording ready", substring = true).await()
            composeRule.onNodeWithText("Save").performClick()
            composeRule.waitUntil(20_000) { composeRule.onAllNodesWithText("Record Audio").fetchSemanticsNodes().isEmpty() }
        }
        val queuedAt = System.currentTimeMillis()
        org.junit.Assert.assertTrue(runBlocking { transcriptionQueue.pendingCount(instanceId) } > 0)

        androidx.test.uiautomator.UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).pressHome()
        val deadline = System.currentTimeMillis() + 300_000
        while (runBlocking { transcriptionQueue.pendingCount(instanceId) } > 0 && System.currentTimeMillis() < deadline) {
            Thread.sleep(500)
        }
        org.junit.Assert.assertEquals(0, runBlocking { transcriptionQueue.pendingCount(instanceId) })
        val elapsed = System.currentTimeMillis() - queuedAt

        val newNotes = runBlocking {
            databaseProvider.databaseFor(instanceId).stepAnnotationDao().all()
                .filter { it.annotationType == "audio" && it.serverId !in serverNotesBefore }
        }
        val summary = newNotes.joinToString { "${it.clientId}:${it.transcriptionLanguage}:${it.transcription}" }
        android.util.Log.i("DeviceEngineQueueTest", "Transcribed in ${elapsed}ms on ${android.os.Build.MODEL}: $summary")
        org.junit.Assert.assertEquals(summary, 2, newNotes.size)
        newNotes.forEach { note ->
            org.junit.Assert.assertTrue(
                "Transcript for ${note.clientId}: ${note.transcription}",
                note.transcription.orEmpty().contains("supernatant", ignoreCase = true)
            )
            org.junit.Assert.assertTrue(note.transcription.orEmpty().startsWith("WEBVTT"))
            org.junit.Assert.assertEquals("en-US", note.transcriptionLanguage)
        }
    }

    private fun removeFixtureNotes() {
        val results = request("step-annotations/?limit=1000").getJSONArray("results")
        (0 until results.length()).map { results.getJSONObject(it) }
            .filter { it.optString("annotation_type") == "audio" }
            .filter {
                it.isNull("transcription") ||
                    it.optString("transcription").contains("surnageant") ||
                    it.optString("transcription").contains("supernatant", ignoreCase = true)
            }
            .forEach { request("step-annotations/${it.getLong("id")}/", method = "DELETE") }
    }

    private fun removeSessionFixtureNotes() {
        val results = request("session-annotations/?limit=1000").getJSONArray("results")
        (0 until results.length()).map { results.getJSONObject(it) }
            .filter { it.optString("annotation_type") == "audio" }
            .filter { it.isNull("transcription") || it.optString("transcription").contains("surnageant") }
            .forEach { request("session-annotations/${it.getLong("id")}/", method = "DELETE") }
    }

    private fun serverAnnotationIds(): Set<Long?> {
        val results = request("step-annotations/?limit=1000").getJSONArray("results")
        return (0 until results.length()).mapTo(mutableSetOf()) { results.getJSONObject(it).getLong("id") }
    }

    private fun openSessionWithSteps() {
        composeRule.onAllNodesWithText("Rab10 Prep, Batch 12", substring = true).await()
        val count = composeRule.onAllNodesWithText("Rab10 Prep, Batch 12", substring = true).fetchSemanticsNodes().size
        for (index in 0 until count) {
            composeRule.onAllNodesWithText("Rab10 Prep, Batch 12", substring = true)[index].performClick()
            val opened = runCatching {
                composeRule.waitUntil(8_000) {
                    composeRule.onAllNodes(addAnnotationButton).fetchSemanticsNodes().isNotEmpty()
                }
            }.isSuccess
            if (opened) return
            returnToTabs()
            bottomTab("Sessions").await().performClick()
        }
        error("No Rab10 Prep, Batch 12 session with steps was found")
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
