package info.proteo.cupcakelims

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class AdvancedAutofillManualStepsTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var ontologyPreferencesStore: OntologyPreferencesStore

    private val baseUrl = InstrumentationRegistry.getArguments().getString("baseUrl") ?: "http://10.0.2.2:8003/api/v1/"
    private val tableName = "HEp-3 TMT fractions"
    private val client = OkHttpClient()
    private var token: String? = null
    private var tableId = 0L
    private var fractionColumnId = 0L
    private var labelColumnId = 0L

    @Before
    fun setUp() {
        hiltRule.inject()
        initializeTestWorkManager(InstrumentationRegistry.getInstrumentation().targetContext, workerFactory)
        runBlocking { ontologyPreferencesStore.markPreloadPromptAnswered() }
        token = request("auth/login/", json = JSONObject().put("username", "testuser").put("password", "testuser123")).getString("access_token")
        val existing = request("metadata-tables/?search=${tableName.replace(" ", "%20")}&limit=50").getJSONArray("results")
        (0 until existing.length()).map(existing::getJSONObject).filter { it.optString("name") == tableName }
            .forEach { runCatching { request("metadata-tables/${it.getLong("id")}/", method = "DELETE") } }
        tableId = request("metadata-tables/", json = JSONObject().put("name", tableName).put("sample_count", 12)).getLong("id")
        fractionColumnId = column("comment[fraction identifier]")
        labelColumnId = column("comment[label]")
    }

    @After
    fun tearDown() {
        if (tableId != 0L) runCatching { request("metadata-tables/$tableId/", method = "DELETE") }
    }

    @Test
    fun advancedAutofillFillsEveryFractionAndLabelCombination() {
        signIn()
        composeRule.onNodeWithText("Jobs").await().performClick()
        composeRule.onNodeWithTag("metadataTablesBrowserButton").await().performClick()
        composeRule.onNodeWithTag("metadataTablesBrowserSearchField").await().performTextInput("HEp-3 TMT")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithTag("metadataTableRow_$tableName").await().performClick()
        composeRule.onNodeWithTag("phoneSpreadsheetToolsMenuButton").await().performClick()
        composeRule.onNodeWithTag("advancedAutofillMenuItem").await().performClick()

        composeRule.onNodeWithTag("advancedAutofillTargetSampleCountField").await()
        chooseColumn(0, "comment[fraction identifier]")
        field("autofillVariationEndField_0").performTextClearance()
        field("autofillVariationEndField_0").performTextInput("4")
        composeRule.onNodeWithTag("addAutofillVariationButton").performScrollTo().performClick()
        chooseColumn(1, "comment[label]")
        composeRule.onNodeWithTag("autofillVariationType_1_list").performScrollTo().performClick()
        field("autofillVariationValuesField_1").performTextInput("TMT126, TMT127N, TMT127C")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithTag("advancedAutofillTemplateSamplesField").performScrollTo()
        composeRule.waitForIdle()
        composeRule.captureManualScreenshot(
            "steps-android", "metadata-advanced-autofill-01-dialog",
            "Advanced Autofill with a fraction range and a TMT label list.", fullWindow = true
        )

        composeRule.onNodeWithTag("applyAdvancedAutofillButton").performClick()
        composeRule.onNodeWithText("Filled 12 sample(s) across 2 column(s).").await()
        composeRule.onNodeWithText("OK").performClick()

        val columns = request("metadata-tables/$tableId/").getJSONArray("columns")
        assertEquals(
            listOf("1" to "1-3", "2" to "4-6", "3" to "7-9", "4" to "10-12"),
            modifiers(columns, fractionColumnId)
        )
        assertEquals(
            listOf("TMT126" to "1,4,7,10", "TMT127N" to "2,5,8,11", "TMT127C" to "3,6,9,12"),
            modifiers(columns, labelColumnId)
        )
        copyScreenshotsOut()
    }

    private fun chooseColumn(index: Int, name: String) {
        composeRule.onNodeWithTag("autofillVariationColumnMenu_$index").performScrollTo().performClick()
        composeRule.onNodeWithTag("autofillVariationColumnMenu_${index}_option_$name").await().performClick()
    }

    private fun field(tag: String): SemanticsNodeInteraction = composeRule.onNodeWithTag(tag).performScrollTo()

    private fun modifiers(columns: JSONArray, columnId: Long): List<Pair<String, String>> {
        val column = (0 until columns.length()).map(columns::getJSONObject).first { it.getLong("id") == columnId }
        val modifiers = column.getJSONArray("modifiers")
        return (0 until modifiers.length()).map(modifiers::getJSONObject).map { it.getString("value") to it.getString("samples") }
    }

    private fun column(name: String): Long = request(
        "metadata-columns/",
        json = JSONObject().put("metadata_table", tableId).put("name", name).put("type", "comment")
    ).getLong("id")

    private fun copyScreenshotsOut() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val screenshotsDir = File(context.getExternalFilesDir(null), "manual_screenshots")
        val device = androidx.test.uiautomator.UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.executeShellCommand("rm -rf /sdcard/manual_screenshots_autofill")
        device.executeShellCommand("cp -r ${screenshotsDir.absolutePath} /sdcard/manual_screenshots_autofill")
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
