package info.proteo.cupcakelims

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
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
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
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
class TableToolsManualStepsTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var ontologyPreferencesStore: OntologyPreferencesStore

    private val baseUrl = InstrumentationRegistry.getArguments().getString("baseUrl") ?: "http://10.0.2.2:8003/api/v1/"
    private val tableName = "HEp-3 SDRF tools"
    private val client = OkHttpClient()
    private var token: String? = null
    private var tableId = 0L

    @Before
    fun setUp() {
        hiltRule.inject()
        initializeTestWorkManager(InstrumentationRegistry.getInstrumentation().targetContext, workerFactory)
        runBlocking { ontologyPreferencesStore.markPreloadPromptAnswered() }
        token = request("auth/login/", json = JSONObject().put("username", "testuser").put("password", "testuser123")).getString("access_token")
        cleanUp()
        tableId = request("metadata-tables/", json = JSONObject().put("name", tableName).put("sample_count", 2)).getLong("id")
        addColumn("comment[data file]", "comment", "HEp-3_D0_rep1.raw")
        addColumn("characteristics[organism]", "characteristics", "homo sapiens")
        addColumn("source name", "source_name", "HEp-3 D0")
    }

    @After
    fun tearDown() {
        copyScreenshotsOut()
        cleanUp()
    }

    private fun copyScreenshotsOut() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val screenshotsDir = File(context.getExternalFilesDir(null), "manual_screenshots")
        val device = androidx.test.uiautomator.UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.executeShellCommand("mkdir -p /sdcard/manual_screenshots_gaps")
        device.executeShellCommand("cp -r ${screenshotsDir.absolutePath}/. /sdcard/manual_screenshots_gaps/")
    }

    private fun cleanUp() {
        runCatching {
            val tables = request("metadata-tables/?search=${encode(tableName)}&limit=50").getJSONArray("results")
            objects(tables).filter { it.getString("name") == tableName }.forEach { request("metadata-tables/${it.getLong("id")}/", method = "DELETE") }
        }
    }

    @Test
    fun validateATableAgainstSdrfSchemas() {
        openTable()
        openTool("validateSdrfMenuItem")
        composeRule.onNodeWithTag("validationSchema_ms-proteomics").await()
        composeRule.onNodeWithTag("runValidationButton").assertTextContains("Validate with 1 schema", substring = true)
        settle()
        composeRule.captureManualScreenshot(
            "steps-android", "table-tools-01-validate-setup",
            "Validate SDRF: choose the schemas to check against and the checks to run.", fullWindow = true
        )
        composeRule.onNodeWithTag("runValidationButton").performClick()
        composeRule.waitUntil(120_000) {
            composeRule.onAllNodesWithTag("validationReport").fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithTag("validationFailedMessage").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(composeRule.onAllNodesWithTag("validationFailedMessage").fetchSemanticsNodes().isEmpty())
        composeRule.onNode(hasText("Needs attention") and hasAnyAncestor(hasTestTag("validationSummary"))).await()
        composeRule.onNodeWithTag("validationSchemaResult_ms-proteomics").await()
        settle()
        composeRule.captureManualScreenshot(
            "steps-android", "table-tools-02-validate-report",
            "The report lists each problem with its row, column and a suggested fix.", fullWindow = true
        )
        composeRule.onNodeWithTag("closeValidationButton").performClick()
    }

    @Test
    fun overrideColumnsFromAFile() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "hep3-instrument-columns.tsv")
        file.writeText(
            "source name\tcharacteristics[organism]\tcomment[instrument]\n" +
                "HEp-3 D0\thomo sapiens\tNT=LTQ Orbitrap Velos;AC=MS:1001742\n" +
                "HEp-3 D7\thomo sapiens\tNT=LTQ Orbitrap Velos;AC=MS:1001742\n"
        )
        openTable()
        Intents.init()
        try {
            intending(hasAction(Intent.ACTION_OPEN_DOCUMENT)).respondWith(
                Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(file)))
            )
            openTool("columnOverrideMenuItem")
            composeRule.onNodeWithTag("chooseOverrideFileButton").await().performClick()
            composeRule.onNodeWithTag("columnOverrideRow_comment[instrument]").await()
            composeRule.onNodeWithTag("columnOverrideTarget_comment[instrument]").assertTextContains("Create new column", substring = true)
            composeRule.onNodeWithTag("columnOverrideTarget_source name").assertTextContains("source name", substring = true)
            settle()
            composeRule.captureManualScreenshot(
                "steps-android", "table-tools-03-override-mapping",
                "Each file column maps to a table column, a new column, or is ignored.", fullWindow = true
            )
            composeRule.onNodeWithTag("previewColumnOverrideButton").performClick()
            composeRule.onNodeWithTag("columnOverridePreview").await()
            composeRule.onNodeWithTag("columnOverrideAdd_comment[instrument]").await()
            settle()
            composeRule.captureManualScreenshot(
                "steps-android", "table-tools-04-override-preview",
                "The preview shows which columns change and which are added before anything is saved.", fullWindow = true
            )
            composeRule.onNodeWithTag("commitColumnOverrideButton").await().performClick()
            composeRule.onNodeWithTag("columnOverrideResult").await(60_000)
            composeRule.onNodeWithTag("doneColumnOverrideButton").performClick()
        } finally {
            Intents.release()
        }
        val columns = columns()
        assertTrue(columns.any { it.getString("name") == "comment[instrument]" })
        val sourceName = columns.first { it.getString("name") == "source name" }
        val values = listOf(sourceName.optString("value")) + modifierValues(sourceName)
        assertTrue("source name should now hold HEp-3 D7 for one sample: $values", values.any { it.contains("HEp-3 D7") })
    }

    @Test
    fun reorderColumnsBySchema() {
        assertEquals("comment[data file]", columns().first().getString("name"))
        openTable()
        openTool("reorderBySchemaMenuItem")
        composeRule.onNodeWithTag("reorderSchema_ms-proteomics").await()
        settle()
        composeRule.captureManualScreenshot(
            "steps-android", "table-tools-05-reorder",
            "Reorder by Schema puts the columns in the order the chosen schemas define.", fullWindow = true
        )
        composeRule.onNodeWithTag("confirmReorderBySchemaButton").performClick()
        composeRule.waitUntil(60_000) { columns().first().getString("name") == "source name" }
        composeRule.waitUntil(20_000) { composeRule.onAllNodesWithTag("confirmReorderBySchemaButton").fetchSemanticsNodes().isEmpty() }
        assertEquals("comment[data file]", columns().last().getString("name"))
    }

    private fun openTable() {
        signIn()
        composeRule.onNodeWithText("Jobs").await().performClick()
        composeRule.onNodeWithTag("metadataTablesBrowserButton").await().performClick()
        composeRule.onNodeWithTag("metadataTablesBrowserSearchField").await().performTextInput("SDRF tools")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithTag("metadataTableRow_$tableName").await().performClick()
    }

    private fun openTool(itemTag: String) {
        composeRule.waitUntil(20_000) {
            if (composeRule.onAllNodesWithTag(itemTag).fetchSemanticsNodes().isEmpty()) {
                runCatching { composeRule.onNodeWithTag("phoneSpreadsheetToolsMenuButton").performClick() }
                composeRule.waitForIdle()
            }
            composeRule.onAllNodes(hasTestTag(itemTag) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(itemTag).performScrollTo().performClick()
    }

    private fun settle() {
        composeRule.waitForIdle()
        Thread.sleep(500)
        composeRule.waitForIdle()
    }

    private fun addColumn(name: String, type: String, value: String) {
        request("metadata-columns/", json = JSONObject().put("metadata_table", tableId).put("name", name).put("type", type).put("value", value))
    }

    private fun columns(): List<JSONObject> =
        objects(request("metadata-tables/$tableId/").getJSONArray("columns")).sortedBy { it.getInt("column_position") }

    private fun modifierValues(column: JSONObject): List<String> =
        column.optJSONArray("modifiers")?.let { array -> objects(array).map { it.optString("value") } }.orEmpty()

    private fun objects(array: JSONArray): List<JSONObject> = (0 until array.length()).map(array::getJSONObject)

    private fun encode(value: String) = java.net.URLEncoder.encode(value, "UTF-8")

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

    private fun SemanticsNodeInteraction.await(timeout: Long = 20_000): SemanticsNodeInteraction {
        composeRule.waitUntil(timeout) { runCatching { fetchSemanticsNode() }.isSuccess }
        return this
    }

    private fun call(path: String, json: JSONObject?, method: String): String {
        val request = Request.Builder().url(baseUrl + path)
            .method(method, json?.toString()?.toRequestBody("application/json".toMediaType()))
        token?.let { request.header("Authorization", "Bearer $it") }
        return client.newCall(request.build()).execute().use { response ->
            val body = response.body?.string().orEmpty()
            check(response.isSuccessful) { "$method $path returned ${response.code}: $body" }
            body
        }
    }

    private fun request(path: String, json: JSONObject? = null, method: String = if (json == null) "GET" else "POST"): JSONObject =
        call(path, json, method).let { if (it.isBlank()) JSONObject() else JSONObject(it) }
}
