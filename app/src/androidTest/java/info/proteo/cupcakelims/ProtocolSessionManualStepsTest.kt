package info.proteo.cupcakelims

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToLog
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.hilt.work.HiltWorkerFactory
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class ProtocolSessionManualStepsTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    private val baseUrl = "http://10.0.2.2:8003/api/v1/"
    private val protocolTitle = "Rab10 (1-181) expression and purification"
    private val sessionName = "Rab10 overnight culture session"
    private val sectionName = "Overnight culture"
    private val instruction = "Transfer the selected colony into"
    private val reagentName = "LB broth medium"
    private val note = "Selected an isolated colony. Labelled the flask Rab10-01."
    private val client = OkHttpClient()
    private val createdPaths = mutableListOf<String>()
    private var token: String? = null

    @Before
    fun setUp() {
        hiltRule.inject()
        initializeTestWorkManager(InstrumentationRegistry.getInstrumentation().targetContext, workerFactory)
        token = request("auth/token/", json = JSONObject().put("username", "testuser").put("password", "testuser123"))
            .getString("access")
        val protocol = create("protocols/", JSONObject().put("protocol_title", protocolTitle)
            .put("protocol_description", "Expression, phosphorylation, purification and quality control of Rab10 (1-181)."))
        val section = create("sections/", JSONObject().put("protocol", protocol).put("section_description", sectionName))
        val step = create("steps/", JSONObject().put("protocol", protocol).put("step_section", section)
            .put("step_description", instruction).put("step_duration", 0))
        val reagent = create("reagents/", JSONObject().put("name", reagentName).put("unit", "mL"))
        val link = create("step-reagents/", JSONObject().put("step", step).put("reagent_id", reagent)
            .put("quantity", 300).put("scalable", true).put("scalable_factor", 1))
        request("steps/$step/", JSONObject().put("step_description",
            "<p>$instruction %$link.scaled_quantity% %$link.unit% %$link.name%.</p>"), method = "PATCH")
        val session = create("sessions/", JSONObject().put("name", sessionName).put("protocols", JSONArray().put(protocol)))
        val annotation = request("step-annotations/", JSONObject().put("session", session).put("step", step)
            .put("annotation_data", JSONObject().put("annotation", note).put("annotation_type", "text")))
        createdPaths += "annotations/${annotation.getLong("annotation")}/"
        createdPaths += "step-annotations/${annotation.getLong("id")}/"
    }

    @After
    fun tearDown() {
        createdPaths.asReversed().forEach { path -> runCatching { request(path, method = "DELETE") } }
    }

    @Test
    fun captureProtocolAndSessionDetails() {
        signIn()
        composeRule.onNode(hasText("Protocols") and hasClickAction()).await().performClick()
        composeRule.onNodeWithText("Sync Now").await().performClick()
        composeRule.onNodeWithTag("protocolSearchField").await().performTextInput(protocolTitle)
        Espresso.closeSoftKeyboard()
        composeRule.onNode(hasText(protocolTitle) and !hasSetTextAction()).await().performClick()
        composeRule.onNodeWithText(sectionName).await().performClick()
        val renderedStep = hasText(instruction, substring = true) and hasText("300", substring = true) and
            hasText(reagentName, substring = true)
        composeRule.onNode(renderedStep).await()
        composeRule.captureManualScreenshot("steps-android", "rab10-protocol-section",
            "The Overnight culture section shows the resolved step reagent templates.")

        composeRule.onNodeWithContentDescription("Back").await().performClick()
        composeRule.onNode(hasText("Sessions") and hasClickAction()).await().performClick()
        val sessionSearch = composeRule.onNodeWithTag("sessionSearchField")
        val back = composeRule.onNodeWithContentDescription("Back")
        composeRule.waitUntil(10_000) {
            runCatching { sessionSearch.fetchSemanticsNode() }.isSuccess ||
                runCatching { back.fetchSemanticsNode() }.isSuccess
        }
        if (runCatching { sessionSearch.fetchSemanticsNode() }.isFailure) back.performClick()
        sessionSearch.await().performTextInput(sessionName)
        Espresso.closeSoftKeyboard()
        composeRule.onNode(hasText(sessionName) and !hasSetTextAction()).await().performClick()
        composeRule.onNode(renderedStep).await()
        composeRule.onNodeWithText(note).await()
        composeRule.captureManualScreenshot("steps-android", "rab10-session",
            "The Rab10 session shows the resolved step reagent and its saved annotation.")
    }

    private fun signIn() {
        composeRule.waitUntil(20_000) {
            composeRule.onAllNodesWithText("Protocols").fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithText("Add Instance").fetchSemanticsNodes().isNotEmpty()
        }
        if (composeRule.onAllNodesWithText("Protocols").fetchSemanticsNodes().isNotEmpty()) return
        composeRule.onNodeWithText("Add Instance").performClick()
        composeRule.onNodeWithTag("addInstanceBaseUrlField").await().performTextInput(baseUrl)
        composeRule.onNodeWithTag("addInstanceContinueButton").performClick()
        composeRule.onNodeWithTag("loginUsernameField").await().performTextInput("testuser")
        composeRule.onNodeWithTag("loginPasswordField").performTextInput("testuser123")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithTag("loginSignInButton").performClick()
    }

    private fun SemanticsNodeInteraction.await(): SemanticsNodeInteraction {
        runCatching {
            composeRule.waitUntil(20_000) { runCatching { fetchSemanticsNode() }.isSuccess }
        }.onFailure {
            composeRule.onRoot().printToLog("Rab10ManualSteps")
        }.getOrThrow()
        return this
    }

    private fun create(path: String, json: JSONObject): Long =
        request(path, json = json).getLong("id").also { createdPaths += "$path$it/" }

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
