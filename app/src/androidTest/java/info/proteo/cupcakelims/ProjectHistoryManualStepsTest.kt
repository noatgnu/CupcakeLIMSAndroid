package info.proteo.cupcakelims

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class ProjectHistoryManualStepsTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    private val baseUrl = "http://10.0.2.2:8003/api/v1/"
    private val projectName = "HEp-3 dormancy study"
    private val jobName = "HEp-3 dormancy project metadata"
    private val columnName = "characteristics[organism]"
    private val suggestion = "Homo sapiens"
    private val client = OkHttpClient()
    private val createdPaths = mutableListOf<String>()
    private var token: String? = null
    private var columnId = 0L

    @Before
    fun setUp() {
        hiltRule.inject()
        initializeTestWorkManager(InstrumentationRegistry.getInstrumentation().targetContext, workerFactory)
        token = request("auth/token/", json = JSONObject().put("username", "testuser").put("password", "testuser123"))
            .getString("access")
        val project = create("projects/", JSONObject().put("project_name", projectName))
        val session = create("sessions/", JSONObject().put("name", "Rab10 Prep, Batch 11").put("projects", JSONArray().put(project)))
        val annotation = create(
            "session-annotations/",
            JSONObject().put("session", session).put(
                "annotation_data", JSONObject().put("annotation_type", "text").put("annotation", "Sample preparation observations")
            )
        )
        val column = JSONObject().put("name", columnName).put("type", "characteristics")
        request("session-annotations/$annotation/add_metadata_column/", json = JSONObject(column.toString()).put("value", suggestion))
        val table = create("metadata-tables/", JSONObject().put("name", "HEp-3 sample metadata").put("sample_count", 1))
        columnId = request("metadata-tables/$table/add_column/", json = JSONObject().put("column_data", column))
            .getJSONObject("column").getLong("id")
        val labGroup = create("lab-groups/", JSONObject().put("name", "Translational Oncology"))
        create(
            "instrument-jobs/",
            JSONObject().put("job_name", jobName).put("job_type", "analysis").put("project", project).put("metadata_table", table)
                .put("lab_group", labGroup)
        )
    }

    @After
    fun tearDown() {
        createdPaths.asReversed().forEach { path -> runCatching { request(path, method = "DELETE") } }
    }

    @Test
    fun captureProjectHistoryManualSteps() {
        signIn()
        composeRule.onNodeWithText("Jobs").await().performClick()
        composeRule.onNodeWithText("Sync Now").await().performClick()
        composeRule.onNodeWithTag("jobSearchField").await().performTextInput(jobName)
        Espresso.closeSoftKeyboard()
        composeRule.onNode(hasText(jobName) and !hasSetTextAction()).await().performClick()

        composeRule.onNodeWithText("Project: $projectName").await()
        composeRule.captureManualScreenshot("steps-android", "job-project-assignment", "The job belongs to the same project as the session.")

        composeRule.onNodeWithTag("openMetadataEditorButton").await().performScrollTo().performClick()
        composeRule.onNodeWithTag("metadataTableListRow_$columnName").await().performScrollTo().performClick()
        val suggestedValue = composeRule.onNodeWithText(suggestion).await()
        suggestedValue.performScrollTo()
        composeRule.captureManualScreenshot(
            "steps-android", "job-project-suggestions",
            "Project Session Annotations offers the organism value from the session.", fullWindow = true
        )
        suggestedValue.performClick()
        composeRule.onNode(hasText(suggestion) and hasSetTextAction()).await()
        composeRule.onNodeWithText("Save").await().performClick()
        composeRule.onNode(hasText(suggestion) and !hasSetTextAction()).await()
        assertEquals(suggestion, request("metadata-columns/$columnId/").getString("value"))
        composeRule.captureManualScreenshot(
            "steps-android", "job-project-suggestion-saved", "The job metadata shows the organism value after saving."
        )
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
