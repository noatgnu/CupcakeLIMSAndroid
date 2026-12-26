package info.proteo.cupcakelims

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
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
import androidx.compose.ui.test.printToLog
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
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.net.URLEncoder
import javax.inject.Inject

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class ProtocolAuthoringManualStepsTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    private val baseUrl = "http://10.0.2.2:8003/api/v1/"
    private val protocolTitle = "Rab10 starter culture"
    private val protocolDescription = "Starter culture for Rab10 (1-181) expression."
    private val sectionName = "Overnight culture"
    private val stepText = "Transfer the selected colony into 300 mL LB Broth Medium."
    private val sessionName = "Rab10 Starter Culture Run"
    private val note = "Selected an isolated colony. Labelled the flask Rab10-01."
    private val variationText = "Grown at 30 °C instead of 37 °C"
    private val client = OkHttpClient()
    private var token: String? = null

    @Before
    fun setUp() {
        hiltRule.inject()
        initializeTestWorkManager(InstrumentationRegistry.getInstrumentation().targetContext, workerFactory)
        token = request("auth/token/", json = JSONObject().put("username", "testuser").put("password", "testuser123"))
            .getString("access")
        removeLeftovers()
    }

    @After
    fun tearDown() {
        runCatching { removeLeftovers() }
    }

    @Test
    fun captureProtocolAndSessionAuthoring() {
        signIn()
        captureProtocolAuthoring()
        captureSessionAndTimers()
    }

    private fun captureProtocolAuthoring() {
        composeRule.onNode(hasText("Protocols") and hasClickAction()).await().performClick()
        composeRule.onNodeWithTag("newProtocolButton").await().performClick()
        composeRule.onNodeWithText("New Protocol").await()
        shot("protocol-01-create", "New Protocol prompts for a title, optional description, and visibility.")

        field("Title").performTextInput(protocolTitle)
        field("Description").performTextInput(protocolDescription)
        Espresso.closeSoftKeyboard()
        shot("protocol-02-filled", "Filling in the title and description for the protocol.")

        composeRule.onNode(hasText("Create") and hasClickAction()).performClick()
        Espresso.closeSoftKeyboard()
        composeRule.onNode(hasText(protocolTitle) and !hasSetTextAction()).await().performClick()
        composeRule.onNode(hasContentDescription("Add section")).await()
        shot("protocol-03-detail", "The new protocol opens on its detail screen, ready for sections.")

        composeRule.onNodeWithContentDescription("Add section").performClick()
        composeRule.onNodeWithText("Add Section").await()
        field("Description").performTextInput(sectionName)
        shot("protocol-04-add-section", "Adding a section to group related steps.")
        composeRule.onNode(hasText("Add") and hasClickAction()).performClick()
        composeRule.onNode(hasText(sectionName) and !hasSetTextAction()).await()
        shot("protocol-05-section-added", "The saved section appears under the protocol description.")

        composeRule.onNode(hasText(sectionName) and !hasSetTextAction()).performClick()
        composeRule.onNode(hasText("Add Step") and hasClickAction()).await().performClick()
        composeRule.onNodeWithTag("stepDurationMinutes").await()
        shot("protocol-06-add-step", "Opening a section and tapping Add Step to define a procedure step.")

        field("Description").performTextInput(stepText)
        composeRule.onNodeWithTag("stepDurationMinutes").performTextInput("20")
        shot("protocol-07-step-filled", "Entering the step instructions and an optional duration in days, hours, minutes and seconds.")
        composeRule.onNode(hasText("Add") and hasClickAction()).performClick()
        composeRule.onNode(hasText("Transfer the selected colony", substring = true) and !hasSetTextAction()).await()
        shot("protocol-08-step-added", "The saved step listed in the section with its 20 minute duration.")

        attachReagentAndInsertTokens()

        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithContentDescription("More options").await().performClick()
        composeRule.onNodeWithText("Rate protocol").await()
        shot("protocol-09-overflow", "The protocol overflow menu holds rating, access, export, and delete.")

        composeRule.onNodeWithText("Rate protocol").performClick()
        composeRule.onNodeWithText("Rate Protocol").await()
        shot("protocol-10-rate", "Rating a protocol's complexity and duration accuracy on a 0 to 10 scale.")
        composeRule.onNode(hasText("Cancel") and hasClickAction()).performClick()

        composeRule.onNodeWithContentDescription("More options").await().performClick()
        composeRule.onNodeWithText("Manage access").await().performClick()
        composeRule.onNodeWithText("Manage Access").await()
        shot("protocol-11-access", "Managing protocol editors and viewers.")
        composeRule.onNodeWithContentDescription("Back").performClick()

        composeRule.onNodeWithContentDescription("Back").await().performClick()
        composeRule.onNodeWithTag("protocolList").await()
        composeRule.onNode(hasText(protocolTitle) and !hasSetTextAction()).await()
        Espresso.closeSoftKeyboard()
        shot("protocols-list", "Protocols: your lab's reusable, versioned procedures.", lineup = "gui-android")

        composeRule.onNodeWithTag("importProtocolButton").performClick()
        composeRule.onNodeWithText("From a Link…").await()
        shot("protocol-12-import", "Importing a protocol from a link or from a connected protocols.io account.")
        Espresso.pressBack()
    }

    private fun attachReagentAndInsertTokens() {
        composeRule.onNodeWithContentDescription("Step actions").await().performClick()
        composeRule.onNodeWithText("Attach reagent").await().performClick()
        composeRule.onNodeWithTag("reagentNameField").await().performTextInput("LB Broth Medium")
        composeRule.onNodeWithTag("reagentSuggestion_LB Broth Medium").await().performClick()
        field("Quantity").performTextClearance()
        field("Quantity").performTextInput("300")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithTag("attachReagentButton").performClick()
        composeRule.onNode(hasText("300 mL") and !hasSetTextAction()).await()

        composeRule.onNodeWithContentDescription("Step actions").performClick()
        composeRule.onNodeWithText("Edit step").await().performClick()
        composeRule.onNodeWithText("Edit Step").await()
        field("Description").performTextClearance()
        field("Description").performTextInput("Transfer the selected colony into ")
        composeRule.onNodeWithTag("insertReagentTokenButton").await()
        shot("protocol-13-insert-reagent-button", "The Insert Reagent button appears next to a step's description field once a reagent is attached.")

        composeRule.onNodeWithTag("insertReagentTokenButton").performClick()
        composeRule.onNodeWithTag("reagentTokenOption_Quantity").await()
        shot("protocol-14-reagent-token-picker", "Picking a property inserts the matching %id.property% token at the cursor.")
        insertToken("Quantity")
        field("Description").performTextInput(" ")
        insertToken("Unit")
        field("Description").performTextInput(" ")
        insertToken("Name")
        field("Description").performTextInput(".")
        Espresso.closeSoftKeyboard()
        shot("protocol-15-tokens-filled", "A description built from literal text and inserted reagent tokens.")

        composeRule.onNode(hasText("Save") and hasClickAction()).performClick()
        composeRule.onNode(hasText("Transfer the selected colony", substring = true) and hasText("300", substring = true) and !hasSetTextAction()).await()
        shot("protocol-16-tokens-rendered", "Saved steps show the resolved reagent values highlighted instead of the raw tokens.")
    }

    private fun insertToken(title: String) {
        composeRule.onNodeWithTag("insertReagentTokenButton").performClick()
        composeRule.onNodeWithTag("reagentTokenOption_$title").await().performClick()
        composeRule.waitForIdle()
    }

    private fun captureSessionAndTimers() {
        composeRule.onNode(hasText("Sessions") and hasClickAction()).await().performClick()
        composeRule.onNodeWithContentDescription("New session").await().performClick()
        composeRule.onNodeWithText("New Session").await()
        shot("session-01-create", "New Session lets you name the run, set visibility, and attach protocols.")

        field("Name (optional)").performTextInput(sessionName)
        Espresso.closeSoftKeyboard()
        composeRule.onNode(hasText(protocolTitle) and !hasSetTextAction()).await().performClick()
        shot("session-02-filled", "Naming the session and checking the protocol to attach.")
        composeRule.onNode(hasText("Create") and hasClickAction()).performClick()

        val startTimer = hasText("Start Timer") and hasClickAction()
        composeRule.waitUntil(20_000) {
            composeRule.onAllNodes(startTimer).fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodes(hasText(sessionName) and !hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
        }
        if (composeRule.onAllNodes(startTimer).fetchSemanticsNodes().isEmpty()) {
            shot("sessions-list", "Sessions: your lab notebook for running a protocol step by step.", lineup = "gui-android")
            composeRule.onAllNodes(hasText(sessionName) and !hasSetTextAction()).onFirst().performClick()
        }
        composeRule.onNode(startTimer).await()
        Thread.sleep(500)
        shot("session-03-detail", "A session opens with its attached protocol sections, steps, and timers.")
        shot("timer-01-step", "A timed protocol step displays its duration alongside Start Timer.")

        composeRule.onNode(startTimer).performClick()
        composeRule.onNode(hasText("Stop") and hasClickAction()).await()
        Thread.sleep(2_500)
        shot("session-04-timer-running", "Starting a step timer counts down live with Stop and Reset controls.")
        shot("timer-02-running", "Starting the timer counts down live with Stop and Reset controls.")

        composeRule.onNode(hasText("Stop") and hasClickAction()).performClick()
        composeRule.onNode(hasText("Resume") and hasClickAction()).await()
        Thread.sleep(500)
        shot("timer-03-paused", "Stopping the timer holds the remaining countdown, ready to Resume or Reset.")

        composeRule.onNode(hasText("Reset") and hasClickAction()).performClick()
        val confirmReset = composeRule.onAllNodes(hasText("Reset Timer") and hasClickAction()).fetchSemanticsNodes()
        if (confirmReset.isNotEmpty()) {
            composeRule.onAllNodes(hasText("Reset Timer") and hasClickAction()).onFirst().performClick()
        }
        composeRule.onNode(hasText("20:00", substring = true)).await()
        Thread.sleep(500)
        shot("timer-04-reset", "Reset restores the timer to the step’s original 20:00 duration.")

        composeRule.onNodeWithTag("session.addTextNote").await().performClick()
        composeRule.onNodeWithTag("annotationKind_text").await()
        shot("session-05-annotation-picker", "Add annotation lists the note, media, sketch, and calculator types.")
        composeRule.onNodeWithTag("annotationKind_text").performClick()
        composeRule.onNodeWithText("Add Note").await()
        field("Note").performTextInput(note)
        shot("session-06-note-filled", "Recording a bench observation in the Add Note dialog.")
        composeRule.onNode(hasText("Save") and hasClickAction()).performClick()
        composeRule.onNode(hasText(note) and !hasSetTextAction()).await()
        Thread.sleep(500)
        shot("session-07-annotation-added", "Saved annotations appear directly under the step they belong to.")

        composeRule.onAllNodes(hasText("Add variation", substring = true) and hasClickAction()).onFirst().await().performClick()
        composeRule.onNodeWithTag("variationDescriptionField").await().performTextInput(variationText)
        composeRule.onNodeWithTag("variationDurationMinutes").performTextInput("90")
        composeRule.onNode(hasText("1h 30m")).await()
        Espresso.closeSoftKeyboard()
        shot("session-variation-01-dialog", "Add variation records how this run differed from the step, with its own duration. 90 minutes rolls over to 1h 30m.")
        composeRule.onNodeWithTag("saveVariationButton").performClick()
        composeRule.onNode(hasText("Variation: $variationText (1h 30m)")).await()
        Thread.sleep(500)
        shot("session-variation-02-added", "The saved variation appears under its step for everyone in the session.")

        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNode(hasText(sessionName) and !hasSetTextAction()).await()
        Espresso.closeSoftKeyboard()
        shot("sessions-list", "Sessions: your lab notebook for running a protocol step by step.", lineup = "gui-android")
    }

    private fun field(label: String): SemanticsNodeInteraction =
        composeRule.onNode(hasSetTextAction() and hasText(label, substring = true)).await()

    private fun shot(name: String, caption: String, lineup: String = "steps-android") {
        composeRule.waitForIdle()
        Thread.sleep(400)
        composeRule.captureManualScreenshot(lineup, name, caption, fullWindow = true)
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
        composeRule.onNode(hasText("Protocols") and hasClickAction()).await()
    }

    private fun SemanticsNodeInteraction.await(): SemanticsNodeInteraction {
        runCatching {
            composeRule.waitUntil(20_000) { runCatching { fetchSemanticsNode() }.isSuccess }
        }.onFailure {
            composeRule.onRoot(useUnmergedTree = true).printToLog("ProtocolAuthoring")
        }.getOrThrow()
        return this
    }

    private fun removeLeftovers() {
        val sessions = request("sessions/?search=${URLEncoder.encode(sessionName, "UTF-8")}").getJSONArray("results")
        for (i in 0 until sessions.length()) {
            val item = sessions.getJSONObject(i)
            if (item.optString("name") == sessionName) request("sessions/${item.getLong("id")}/", method = "DELETE")
        }
        val protocols = request("protocols/?search=${URLEncoder.encode(protocolTitle, "UTF-8")}").getJSONArray("results")
        for (i in 0 until protocols.length()) {
            val item = protocols.getJSONObject(i)
            if (item.optString("protocol_title") == protocolTitle) request("protocols/${item.getLong("id")}/", method = "DELETE")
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
