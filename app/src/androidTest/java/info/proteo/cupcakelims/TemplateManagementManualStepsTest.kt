package info.proteo.cupcakelims

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class TemplateManagementManualStepsTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var ontologyPreferencesStore: OntologyPreferencesStore

    private val baseUrl = InstrumentationRegistry.getArguments().getString("baseUrl") ?: "http://10.0.2.2:8003/api/v1/"
    private val tableTemplateName = "HEp-3 TMT plate template"
    private val columnTemplateName = "HEp-3 cell line"
    private val tableName = "HEp-3 column settings"
    private val client = OkHttpClient()
    private var token: String? = null
    private var tableTemplateId = 0L
    private var tableId = 0L

    @Before
    fun setUp() {
        hiltRule.inject()
        initializeTestWorkManager(InstrumentationRegistry.getInstrumentation().targetContext, workerFactory)
        runBlocking { ontologyPreferencesStore.markPreloadPromptAnswered() }
        token = request("auth/login/", json = JSONObject().put("username", "testuser").put("password", "testuser123")).getString("access_token")
        cleanUp()
    }

    @After
    fun tearDown() {
        cleanUp()
    }

    private fun cleanUp() {
        runCatching {
            val templates = request("metadata-table-templates/?search=${encode(tableTemplateName)}&limit=50").getJSONArray("results")
            objects(templates).filter { it.getString("name").startsWith(tableTemplateName) }
                .forEach { request("metadata-table-templates/${it.getLong("id")}/", method = "DELETE") }
        }
        runCatching {
            val mine = requestArray("column-templates/my_templates/?search=${encode(columnTemplateName)}")
            objects(mine).filter { it.getString("name").startsWith(columnTemplateName) }
                .forEach { request("column-templates/${it.getLong("id")}/", method = "DELETE") }
        }
        runCatching {
            val tables = request("metadata-tables/?search=${encode(tableName)}&limit=50").getJSONArray("results")
            objects(tables).filter { it.getString("name") == tableName }.forEach { request("metadata-tables/${it.getLong("id")}/", method = "DELETE") }
        }
    }

    @Test
    fun manageATableTemplateAndItsColumns() {
        tableTemplateId = request(
            "metadata-table-templates/",
            json = JSONObject().put("name", tableTemplateName).put("description", "TMT 11-plex layout for the HEp-3 follow-up").put("visibility", "private")
        ).getLong("id")
        addTemplateColumn("characteristics[organism]", "characteristics", "homo sapiens")
        addTemplateColumn("comment[label]", "comment", null)

        openBrowserMenu("tableTemplatesMenuItem")
        composeRule.onNodeWithTag("tableTemplateSearchField").await().performTextInput("HEp-3 TMT")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithTag("tableTemplateRow_$tableTemplateName").await()
        composeRule.waitForIdle()
        composeRule.captureManualScreenshot("steps-android", "table-templates-01-list", "Table Templates, searched for a template.", fullWindow = true)

        composeRule.onNodeWithTag("tableTemplateRow_$tableTemplateName").performClick()
        composeRule.onNodeWithTag("addTemplateColumnButton").await().performScrollTo().performClick()
        composeRule.onNodeWithTag("addTemplateColumnNameField").await().performTextInput("comment[fraction identifier]")
        composeRule.onNodeWithTag("addTemplateColumnTypeMenu").performClick()
        composeRule.onNodeWithTag("addTemplateColumnTypeMenu_option_comment").await().performClick()
        composeRule.onNodeWithTag("confirmAddTemplateColumnButton").performClick()
        composeRule.onNodeWithTag("templateColumnRow_comment[fraction identifier]").await()
        assertEquals(listOf("characteristics[organism]", "comment[label]", "comment[fraction identifier]"), templateColumnNames())

        composeRule.onNodeWithContentDescription("Move comment[fraction identifier] up").performScrollTo().performClick()
        composeRule.waitUntil(20_000) { templateColumnNames() == listOf("characteristics[organism]", "comment[fraction identifier]", "comment[label]") }

        clickWhenEnabled("templateColumnRow_comment[label]")
        composeRule.onNodeWithTag("columnSettingsMandatoryToggle").await().performClick()
        composeRule.onNodeWithTag("saveColumnSettingsButton").performClick()
        composeRule.waitUntil(20_000) { templateColumn("comment[label]")?.getBoolean("mandatory") == true }

        clickWhenEnabled("templateColumnSelectModeButton")
        clickWhenEnabled("templateColumnRow_comment[label]")
        clickWhenEnabled("templateColumnRow_comment[fraction identifier]")
        composeRule.onNodeWithTag("templateColumnBulkStaffOnlyButton").performScrollTo().performClick()
        composeRule.waitUntil(20_000) {
            listOf("comment[label]", "comment[fraction identifier]").all { templateColumn(it)?.getBoolean("staff_only") == true }
        }
        composeRule.onNodeWithTag("templateColumnSelectModeButton").performScrollTo().performClick()
        composeRule.onNodeWithTag("tableTemplateEditorList").performScrollToIndex(0)
        composeRule.waitForIdle()
        composeRule.captureManualScreenshot(
            "steps-android", "table-templates-02-editor",
            "A table template's details, visibility and columns, with two staff-only columns.", fullWindow = true
        )

        openMenuItem(
            { composeRule.onNodeWithTag("templateColumnActions_comment[fraction identifier]").performScrollTo().performClick() },
            "deleteTemplateColumnMenuButton_comment[fraction identifier]"
        )
        composeRule.waitUntil(20_000) { templateColumnNames() == listOf("characteristics[organism]", "comment[label]") }
        assertTrue(composeRule.onAllNodesWithText("Couldn't delete column").fetchSemanticsNodes().isEmpty())
        copyScreenshotsOut()
    }

    @Test
    fun createShareAndDeleteAColumnTemplate() {
        openBrowserMenu("columnTemplatesMenuItem")
        composeRule.onNodeWithTag("newColumnTemplateButton").await().performClick()
        composeRule.onNodeWithTag("columnTemplateNameField").await().performTextInput(columnTemplateName)
        composeRule.onNodeWithTag("columnTemplateCategoryField").performTextInput("Sample")
        composeRule.onNodeWithTag("columnTemplateTagsField").performTextInput("hep-3, dormancy")
        composeRule.onNodeWithTag("columnTemplateColumnNameField").performScrollTo().performTextInput("characteristics[cell line]")
        composeRule.onNodeWithTag("columnTemplateDefaultValueField").performScrollTo().performTextInput("HEp-3")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithTag("saveColumnTemplateButton").performClick()
        composeRule.waitUntil(20_000) { columnTemplate() != null }
        val created = columnTemplate()!!
        assertEquals("characteristics[cell line]", created.getString("column_name"))
        assertEquals(listOf("hep-3", "dormancy"), strings(created.getJSONArray("tags")))
        assertEquals("HEp-3", created.getString("default_value"))

        composeRule.onNodeWithTag("columnTemplateSearchField").await().performTextInput("HEp-3 cell")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithTag("columnTemplateRow_$columnTemplateName").await()
        composeRule.waitForIdle()
        composeRule.captureManualScreenshot("steps-android", "column-templates-01-list", "My Column Templates, searched for a template.", fullWindow = true)

        composeRule.onNodeWithTag("columnTemplateActions_$columnTemplateName").performClick()
        composeRule.onNodeWithTag("shareColumnTemplateMenuButton_$columnTemplateName").await().performClick()
        composeRule.onNodeWithTag("columnTemplateShareUserSearchField").await().performTextInput("sharecheck")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithTag("shareColumnTemplateWith_sharecheck_view").await().performClick()
        composeRule.onNodeWithTag("columnTemplateShare_sharecheck").await()
        val shares = request("template-shares/?template_id=${created.getLong("id")}").getJSONArray("results")
        assertEquals(listOf("sharecheck" to "view"), objects(shares).map { it.getString("user_username") to it.getString("permission_level") })
        composeRule.waitForIdle()
        composeRule.captureManualScreenshot("steps-android", "column-templates-02-share", "Sharing a column template with one person.", fullWindow = true)
        composeRule.onNodeWithContentDescription("Remove share for sharecheck").performClick()
        composeRule.waitUntil(20_000) { composeRule.onAllNodesWithTag("columnTemplateShare_sharecheck").fetchSemanticsNodes().isEmpty() }
        assertEquals(0, request("template-shares/?template_id=${created.getLong("id")}").getJSONArray("results").length())
        composeRule.onNodeWithTag("columnTemplateShareDoneButton").performClick()

        composeRule.onNodeWithTag("columnTemplateActions_$columnTemplateName").await().performClick()
        composeRule.onNodeWithTag("deleteColumnTemplateMenuButton_$columnTemplateName").await().performClick()
        composeRule.onNodeWithTag("confirmDeleteColumnTemplateButton").await().performClick()
        composeRule.waitUntil(20_000) { columnTemplate() == null }
        copyScreenshotsOut()
    }

    @Test
    fun changeAColumnsSettingsInTheTableEditor() {
        tableId = request("metadata-tables/", json = JSONObject().put("name", tableName).put("sample_count", 4)).getLong("id")
        val columnId = request(
            "metadata-columns/",
            json = JSONObject().put("metadata_table", tableId).put("name", "characteristics[organism]").put("type", "characteristics")
        ).getLong("id")

        signIn()
        composeRule.onNodeWithText("Jobs").await().performClick()
        composeRule.onNodeWithTag("metadataTablesBrowserButton").await().performClick()
        composeRule.onNodeWithTag("metadataTablesBrowserSearchField").await().performTextInput("HEp-3 column")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithTag("metadataTableRow_$tableName").await().performClick()
        openMenuItem(
            { composeRule.onNodeWithContentDescription("Column actions for characteristics[organism]").performClick() },
            "columnSettingsMenuItem_characteristics[organism]"
        )
        composeRule.onNodeWithTag("columnSettingsNameField").await()
        composeRule.onNodeWithTag("columnSettingsReadonlyToggle").performClick()
        composeRule.onNodeWithTag("columnSettingsMandatoryToggle").performClick()
        composeRule.waitForIdle()
        composeRule.captureManualScreenshot(
            "steps-android", "metadata-column-settings-01",
            "Column Settings: the SDRF name, type, ontology type and flags.", fullWindow = true
        )
        composeRule.onNodeWithTag("saveColumnSettingsButton").performClick()
        composeRule.waitUntil(20_000) { request("metadata-columns/$columnId/").getBoolean("readonly") }
        val column = request("metadata-columns/$columnId/")
        assertTrue(column.getBoolean("mandatory"))
        assertFalse(column.getBoolean("staff_only"))
        copyScreenshotsOut()
    }

    private fun openBrowserMenu(itemTag: String) {
        signIn()
        composeRule.onNodeWithText("Jobs").await().performClick()
        composeRule.onNodeWithTag("metadataTablesBrowserButton").await().performClick()
        composeRule.onNodeWithTag("metadataTemplatesMenuButton").await().performClick()
        composeRule.onNodeWithTag(itemTag).await().performClick()
    }

    private fun addTemplateColumn(name: String, type: String, value: String?) {
        val data = JSONObject().put("name", name).put("type", type)
        value?.let { data.put("value", it) }
        request("metadata-table-templates/$tableTemplateId/add_column/", json = JSONObject().put("column_data", data))
    }

    private fun templateColumns(): List<JSONObject> =
        objects(request("metadata-table-templates/$tableTemplateId/").getJSONArray("user_columns")).sortedBy { it.getInt("column_position") }

    private fun templateColumnNames(): List<String> = templateColumns().map { it.getString("name") }

    private fun templateColumn(name: String): JSONObject? = templateColumns().firstOrNull { it.getString("name") == name }

    private fun columnTemplate(): JSONObject? =
        objects(requestArray("column-templates/my_templates/?search=${encode(columnTemplateName)}")).firstOrNull { it.getString("name") == columnTemplateName }

    private fun objects(array: JSONArray): List<JSONObject> = (0 until array.length()).map(array::getJSONObject)

    private fun strings(array: JSONArray): List<String> = (0 until array.length()).map(array::getString)

    private fun encode(value: String) = java.net.URLEncoder.encode(value, "UTF-8")

    private fun copyScreenshotsOut() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val screenshotsDir = File(context.getExternalFilesDir(null), "manual_screenshots")
        val device = androidx.test.uiautomator.UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.executeShellCommand("rm -rf /sdcard/manual_screenshots_templates")
        device.executeShellCommand("cp -r ${screenshotsDir.absolutePath} /sdcard/manual_screenshots_templates")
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

    private fun clickWhenEnabled(tag: String) {
        composeRule.waitUntil(20_000) { composeRule.onAllNodes(hasTestTag(tag) and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag(tag).performScrollTo().performClick()
    }

    private fun openMenuItem(openMenu: () -> Unit, itemTag: String) {
        composeRule.waitUntil(20_000) {
            if (composeRule.onAllNodesWithTag(itemTag).fetchSemanticsNodes().isEmpty()) {
                runCatching { openMenu() }
                composeRule.waitForIdle()
            }
            composeRule.onAllNodesWithTag(itemTag).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(itemTag).performClick()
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

    private fun requestArray(path: String): JSONArray = JSONArray(call(path, null, "GET"))
}
