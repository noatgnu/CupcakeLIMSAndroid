package info.proteo.cupcakelims

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.hilt.work.HiltWorkerFactory
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import info.proteo.cupcakelims.core.storage.OntologyPreferencesStore
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class MetadataTablesBrowserManualStepsTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var ontologyPreferencesStore: OntologyPreferencesStore

    private val baseUrl = InstrumentationRegistry.getArguments().getString("baseUrl") ?: "http://10.0.2.2:8003/api/v1/"
    private val tableName = "HEp-3 plate map"
    private val client = OkHttpClient()
    private var token: String? = null
    private var tableId = 0L

    @Before
    fun setUp() {
        hiltRule.inject()
        initializeTestWorkManager(InstrumentationRegistry.getInstrumentation().targetContext, workerFactory)
        runBlocking { ontologyPreferencesStore.markPreloadPromptAnswered() }
        token = request("auth/login/", json = JSONObject().put("username", "testuser").put("password", "testuser123")).getString("access_token")
        val existing = request("metadata-tables/?search=${tableName.replace(" ", "%20")}&limit=50").getJSONArray("results")
        (0 until existing.length()).map(existing::getJSONObject).filter { it.optString("name") == tableName }
            .forEach { runCatching { request("metadata-tables/${it.getLong("id")}/", method = "DELETE") } }
        tableId = request(
            "metadata-tables/",
            json = JSONObject().put("name", tableName).put("sample_count", 6).put("description", "Plate layout for the HEp-3 dormancy follow-up")
        ).getLong("id")
        request(
            "metadata-columns/",
            json = JSONObject().put("metadata_table", tableId).put("name", "characteristics[organism]")
                .put("type", "characteristics").put("value", "Homo sapiens")
        )
    }

    @After
    fun tearDown() {
        if (tableId != 0L) runCatching { request("metadata-tables/$tableId/", method = "DELETE") }
    }

    @Test
    fun browseEditOpenAndDeleteAMetadataTable() {
        signIn()
        composeRule.onNodeWithText("Jobs").await().performClick()
        composeRule.onNodeWithTag("metadataTablesBrowserButton").await().performClick()
        composeRule.onNodeWithTag("metadataTablesBrowserSearchField").await().performTextInput("HEp-3 plate")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithTag("metadataTableRow_$tableName").await()
        composeRule.onNodeWithText("1 column · 1-6 · testuser").await()
        composeRule.waitForIdle()
        composeRule.captureManualScreenshot(
            "steps-android", "metadata-tables-01-browser",
            "The Metadata Tables browser, searched for a table.", fullWindow = true
        )

        composeRule.onNodeWithTag("metadataTableActions_$tableName").performClick()
        composeRule.onNodeWithTag("editMetadataTableMenuButton_$tableName").await().performClick()
        composeRule.onNodeWithTag("metadataTableEditSampleCountField").await().performTextClearance()
        composeRule.onNodeWithTag("metadataTableEditSampleCountField").performTextInput("4")
        Espresso.closeSoftKeyboard()
        composeRule.waitForIdle()
        composeRule.captureManualScreenshot(
            "steps-android", "metadata-tables-02-edit",
            "Editing a table's name, sample count, lab group and status.", fullWindow = true
        )
        composeRule.onNodeWithTag("saveMetadataTableEditButton").performClick()
        composeRule.onNodeWithText("Reducing the sample count from 6 to 4 removes the values in samples 5 to 6.").await()
        assertEquals(6, request("metadata-tables/$tableId/").getInt("sample_count"))
        composeRule.onNodeWithTag("confirmSampleCountReductionButton").performClick()
        composeRule.onNodeWithText("1 column · 1-4 · testuser").await()
        assertEquals(4, request("metadata-tables/$tableId/").getInt("sample_count"))

        composeRule.onNodeWithTag("metadataTableRow_$tableName").performClick()
        composeRule.onNode(hasText(tableName) and !hasSetTextAction()).await()
        composeRule.onNodeWithText("organism", substring = true).await()
        Espresso.pressBack()

        composeRule.onNodeWithTag("metadataTableActions_$tableName").await().performClick()
        composeRule.onNodeWithTag("deleteMetadataTableMenuButton_$tableName").await().performClick()
        composeRule.onNodeWithTag("confirmDeleteMetadataTableButton").await().performClick()
        composeRule.waitUntil(20_000) { composeRule.onAllNodesWithTag("metadataTableRow_$tableName").fetchSemanticsNodes().isEmpty() }
        assertEquals(404, status("metadata-tables/$tableId/"))
        tableId = 0L
        copyScreenshotsOut()
    }

    private fun copyScreenshotsOut() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val screenshotsDir = File(context.getExternalFilesDir(null), "manual_screenshots")
        val device = androidx.test.uiautomator.UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.executeShellCommand("rm -rf /sdcard/manual_screenshots_metadata_tables")
        device.executeShellCommand("cp -r ${screenshotsDir.absolutePath} /sdcard/manual_screenshots_metadata_tables")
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

    private fun status(path: String): Int {
        val request = Request.Builder().url(baseUrl + path).header("Authorization", "Bearer $token").build()
        return client.newCall(request).execute().use { it.code }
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
