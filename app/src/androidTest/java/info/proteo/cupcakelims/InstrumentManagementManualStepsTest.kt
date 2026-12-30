package info.proteo.cupcakelims

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.core.content.IntentCompat
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.hilt.work.HiltWorkerFactory
import androidx.test.espresso.Espresso
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intended
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.espresso.intent.matcher.IntentMatchers.hasExtra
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
import org.hamcrest.Matchers.allOf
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
class InstrumentManagementManualStepsTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var ontologyPreferencesStore: OntologyPreferencesStore

    private val baseUrl = InstrumentationRegistry.getArguments().getString("baseUrl") ?: "http://10.0.2.2:8003/api/v1/"
    private val instrumentId = 1L
    private val instrumentName = "LTQ Orbitrap Velos"
    private val maintenanceLogId = 3L
    private val labGroupId = 1L
    private val labGroupName = "Translational Oncology Lab"
    private val invitedEmail = "hep3-collaborator@example.org"
    private val vendorName = "HEp-3 Service Partners"
    private val tableTemplateName = "HEp-3 dormancy template"
    private val templateTableName = "HEp-3 D14 follow-up"
    private val editedJobId = 3L
    private val editedJobName = "HEp-3 dormancy (PXD036453)"
    private val historyJobName = "HEp-3 pilot search"
    private val storedReagentId = 3L
    private val lowStockTitle = "Low Stock Alert: Trypsin Gold (MS Grade)"
    private val maintenanceDueTitle = "Maintenance Due: LTQ Orbitrap Velos"
    private val personMessageTitle = "Bench swap"
    private val client = OkHttpClient()
    private var token: String? = null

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
        copyScreenshotsOut()
        cleanUp()
    }

    private fun cleanUp() {
        runCatching {
            val detail = request("instruments/$instrumentId/")
            objects(detail.getJSONArray("support_information")).filter { it.optString("vendor_name") == vendorName }.forEach { info ->
                (objects(info.getJSONArray("vendor_contacts")) + objects(info.getJSONArray("manufacturer_contacts"))).forEach { contact ->
                    objects(contact.getJSONArray("contact_details")).forEach { request("external-contact-details/${it.getLong("id")}/", method = "DELETE") }
                    request("external-contacts/${contact.getLong("id")}/", method = "DELETE")
                }
                request("support-information/${info.getLong("id")}/", method = "DELETE")
            }
        }
        runCatching {
            objects(request("instrument-permissions/?instrument=$instrumentId&limit=100").getJSONArray("results"))
                .filter { it.optString("user_username") == "submitter" }
                .forEach { request("instrument-permissions/${it.getLong("id")}/", method = "DELETE") }
        }
        runCatching {
            objects(request("maintenance-log-annotations/?maintenance_log=$maintenanceLogId&limit=100").getJSONArray("results"))
                .forEach { request("maintenance-log-annotations/${it.getLong("id")}/", method = "DELETE") }
        }
        runCatching { instrumentFiles().forEach { request("instrument-annotations/${it.getLong("id")}/", method = "DELETE") } }
        runCatching { templateTables().forEach { request("metadata-tables/${it.getLong("id")}/", method = "DELETE") } }
        runCatching { restoreJobDetails() }
        runCatching { removeSeededNotifications() }
        runCatching {
            objects(request("lab-group-invitations/?lab_group=$labGroupId&limit=100").getJSONArray("results"))
                .filter { it.getString("invited_email") == invitedEmail }
                .forEach { request("lab-group-invitations/${it.getLong("id")}/", method = "DELETE") }
        }
    }

    @Test
    fun recordSupportInformationAndAVendorContact() {
        openInstrument()
        composeRule.onNodeWithTag("addSupportInformationButton").await().performScrollTo().performClick()
        composeRule.onNodeWithTag("supportVendorField").await().performTextInput(vendorName)
        composeRule.onNodeWithTag("supportManufacturerField").performTextInput("Thermo Fisher Scientific")
        composeRule.onNodeWithTag("supportSerialField").performTextInput("LTQ-VEL-0451")
        composeRule.onNodeWithTag("supportFrequencyField").performTextInput("90")
        composeRule.onNodeWithTag("supportWarrantyStartField").performTextInput("2025-01-15")
        composeRule.onNodeWithTag("supportWarrantyEndField").performTextInput("2027-01-14")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithTag("saveSupportInformationButton").performClick()
        composeRule.waitUntil(20_000) { support() != null }
        val supportId = support()!!.getLong("id")

        composeRule.onNodeWithTag("addVendorContact_$supportId").await().performScrollTo().performClick()
        composeRule.onNodeWithTag("contactNameField").await().performTextInput("Field service desk")
        composeRule.onNodeWithTag("contactEmailField").performTextInput("service@example.org")
        composeRule.onNodeWithTag("contactPhoneField").performTextInput("+1 555 0100")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithTag("saveContactButton").performClick()
        composeRule.waitUntil(20_000) { support()?.getJSONArray("vendor_contacts")?.length() == 1 }
        val contact = support()!!.getJSONArray("vendor_contacts").getJSONObject(0)
        assertEquals("Field service desk", contact.getString("contact_name"))
        assertEquals(
            setOf("email" to "service@example.org", "phone" to "+1 555 0100"),
            objects(contact.getJSONArray("contact_details")).map { it.getString("contact_type") to it.getString("contact_value") }.toSet()
        )
        assertEquals(90, support()!!.getInt("maintenance_frequency_days"))

        composeRule.onNodeWithTag("supportContact_Field service desk").await().performScrollTo()
        composeRule.onNodeWithTag("supportInformation_$supportId").performScrollTo()
        settle()
        composeRule.captureManualScreenshot(
            "steps-android", "instrument-support-01",
            "Support lists the vendor, manufacturer, serial number, service interval, warranty and contacts.", fullWindow = true
        )
    }

    @Test
    fun grantAndRevokeInstrumentAccess() {
        openInstrument()
        composeRule.onNodeWithTag("instrumentAccessButton").await().performClick()
        composeRule.onNodeWithTag("instrumentAccessUserSearch").await().performTextInput("submitter")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithTag("grantInstrumentAccess_submitter").await().performClick()
        composeRule.waitUntil(20_000) { permission() != null }
        composeRule.onNodeWithTag("permissionManage_submitter").await().performClick()
        composeRule.waitUntil(20_000) { permission()?.getBoolean("can_manage") == true }
        settle()
        composeRule.captureManualScreenshot(
            "steps-android", "instrument-access-01",
            "Instrument Access: who can view, book and manage this instrument.", fullWindow = true
        )
        composeRule.onNodeWithTag("revokeInstrumentAccess_submitter").performClick()
        composeRule.waitUntil(20_000) { permission() == null }
        composeRule.onNodeWithTag("closeInstrumentAccessButton").performClick()
    }

    @Test
    fun attachANoteAndAFileToAMaintenanceLog() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "orbitrap-calibration-report.txt")
        file.writeText("Mass calibration passed: 1.2 ppm RMS across the calibration mix.\n")
        openInstrument()
        composeRule.onNodeWithTag("maintenanceLogFiles_$maintenanceLogId").await().performScrollTo().performClick()
        composeRule.onNodeWithTag("maintenanceNoteField").await().performTextInput("Replaced the spray emitter before calibrating.")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithTag("addMaintenanceNoteButton").performClick()
        composeRule.waitUntil(20_000) { attachments().size == 1 }

        Intents.init()
        try {
            intending(hasAction(Intent.ACTION_OPEN_DOCUMENT)).respondWith(
                Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(file)))
            )
            composeRule.onNodeWithTag("attachMaintenanceFileButton").performClick()
            composeRule.waitUntil(30_000) { attachments().size == 2 }
            intended(hasAction(Intent.ACTION_OPEN_DOCUMENT))
        } finally {
            Intents.release()
        }
        val uploaded = attachments().first { it.optString("annotation_type") == "file" }
        assertTrue(uploaded.optString("file_url").isNotBlank())
        composeRule.onNodeWithTag("openMaintenanceAttachment_${uploaded.getLong("id")}").await()
        settle()
        composeRule.captureManualScreenshot(
            "steps-android", "instrument-maintenance-files-01",
            "Notes & Files on a maintenance log: written notes and attached reports.", fullWindow = true
        )
        composeRule.onNodeWithTag("closeMaintenanceAttachmentsButton").performClick()
    }

    @Test
    fun uploadADocumentToAnInstrument() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "ltq-velos-operating-guide.txt")
        file.writeText("LTQ Orbitrap Velos operating guide\n\n1. Check the vacuum reads below 1e-9 Torr before calibrating.\n")
        openInstrument()
        composeRule.onNodeWithTag("instrumentFilesButton").await().performClick()
        composeRule.onNodeWithTag("instrumentFileDescriptionField").await().performTextInput("Operating guide for the LTQ Orbitrap Velos")
        Espresso.closeSoftKeyboard()
        Intents.init()
        try {
            intending(hasAction(Intent.ACTION_OPEN_DOCUMENT)).respondWith(
                Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(file)))
            )
            composeRule.onNodeWithTag("uploadInstrumentFileButton").performClick()
            composeRule.waitUntil(30_000) { instrumentFiles().isNotEmpty() }
            intended(hasAction(Intent.ACTION_OPEN_DOCUMENT))
        } finally {
            Intents.release()
        }
        val uploaded = instrumentFiles().first()
        assertEquals("Manuals", uploaded.getString("folder_name"))
        assertTrue(uploaded.optString("file_url").isNotBlank())
        composeRule.onNodeWithTag("openInstrumentFile_${uploaded.getLong("id")}").await()
        settle()
        composeRule.captureManualScreenshot(
            "steps-android", "instrument-files-01",
            "Instrument Files keeps manuals, certificates and maintenance documents for the instrument.", fullWindow = true
        )
        composeRule.onNodeWithTag("closeInstrumentFilesButton").performClick()
    }

    @Test
    fun createATableFromATemplate() {
        val templateId = objects(request("metadata-table-templates/?limit=100").getJSONArray("results"))
            .first { it.getString("name") == tableTemplateName }.getLong("id")
        signIn()
        composeRule.onNodeWithText("Jobs").await().performClick()
        composeRule.onNodeWithTag("metadataTablesBrowserButton").await().performClick()
        composeRule.onNodeWithTag("newTableFromTemplateButton").await().performClick()
        composeRule.onNodeWithTag("createTableTemplatePicker").await().performClick()
        composeRule.onNodeWithTag("createTableTemplateOption_$templateId").await().performClick()
        composeRule.onNodeWithTag("createTableNameField").performTextInput(templateTableName)
        composeRule.onNodeWithTag("createTableSampleCountField").performTextClearance()
        composeRule.onNodeWithTag("createTableSampleCountField").performTextInput("6")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithTag("createTableLabGroupPicker").performClick()
        composeRule.onNodeWithText(labGroupName).await().performClick()
        settle()
        composeRule.captureManualScreenshot(
            "steps-android", "table-from-template-01",
            "New Table from Template: pick a template, then name the table and set its samples and lab group.", fullWindow = true
        )
        composeRule.onNodeWithTag("confirmCreateTableButton").performClick()
        composeRule.waitUntil(30_000) { templateTables().isNotEmpty() }
        val table = templateTables().first()
        assertEquals(6, table.getInt("sample_count"))
        assertEquals(labGroupId, table.getLong("lab_group"))
        composeRule.waitUntil(20_000) { composeRule.onAllNodesWithTag("confirmCreateTableButton").fetchSemanticsNodes().isEmpty() }
        Thread.sleep(2_000)
        settle()
        composeRule.captureManualScreenshot(
            "steps-android", "table-from-template-02",
            "The new table opens with the template's columns, ready to fill in.", fullWindow = true
        )
    }

    @Test
    fun editJobDetailsWithSuggestions() {
        request(
            "instrument-jobs/",
            json = JSONObject().put("job_name", historyJobName).put("job_type", "analysis")
                .put("search_engine", "MaxQuant").put("search_engine_version", "2.4.2")
        )
        signIn()
        composeRule.onNodeWithText("Jobs").await().performClick()
        composeRule.onNodeWithText("Sync Now").await().performClick()
        composeRule.onNodeWithTag("jobSearchField").await().performTextInput(editedJobName)
        Espresso.closeSoftKeyboard()
        composeRule.onNode(hasText(editedJobName) and !hasSetTextAction()).await().performClick()
        composeRule.onNodeWithTag("editJobDetailsButton").await().performScrollTo().performClick()
        composeRule.onNodeWithTag("jobDetailsSampleNumberField").await().performTextInput("13")
        composeRule.onNodeWithTag("jobDetailsMethodField").performTextInput("DDA")
        composeRule.onNodeWithTag("jobDetailsLocationField").performTextInput("Orbitrap Velos bench")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithTag("jobDetailsSearchEngineSuggestions").await().performClick()
        composeRule.onNodeWithTag("jobDetailsSearchEngineOption_MaxQuant").await()
        settle()
        composeRule.captureManualScreenshot(
            "steps-android", "job-details-01-suggestions",
            "Search engines and versions you used on earlier jobs are offered as suggestions.", fullWindow = true
        )
        composeRule.onNodeWithTag("jobDetailsSearchEngineOption_MaxQuant").performClick()
        composeRule.onNodeWithTag("jobDetailsSearchEngineVersionSuggestions").await().performClick()
        composeRule.onNodeWithTag("jobDetailsSearchEngineVersionOption_2.4.2").await().performClick()
        settle()
        composeRule.captureManualScreenshot(
            "steps-android", "job-details-02-filled",
            "Job Details: name, number of samples, search engine and version, method and location.", fullWindow = true
        )
        composeRule.onNodeWithTag("confirmJobDetailsButton").performClick()
        composeRule.waitUntil(20_000) { composeRule.onAllNodesWithTag("jobDetailsDialog").fetchSemanticsNodes().isEmpty() }
        val job = request("instrument-jobs/$editedJobId/")
        assertEquals(13, job.getInt("sample_number"))
        assertEquals("MaxQuant", job.getString("search_engine"))
        assertEquals("2.4.2", job.getString("search_engine_version"))
        assertEquals("DDA", job.getString("method"))
        assertEquals("Orbitrap Velos bench", job.getString("location"))
        assertEquals(editedJobName, job.getString("job_name"))
    }

    @Test
    fun browseSystemNotifications() {
        request("notifications/mark_all_read/?system_only=true", json = JSONObject())
        request("instruments/$instrumentId/send_test_notification/", json = JSONObject().put("notification_type", "maintenance_due"))
        request("stored-reagents/$storedReagentId/send_test_notification/", json = JSONObject().put("notification_type", "low_stock"))
        val userId = objects(request("users/?username=testuser").getJSONArray("results")).first().getLong("id")
        request(
            "notifications/",
            json = JSONObject().put("title", personMessageTitle).put("message", "Can we swap Tuesday slots?")
                .put("notification_type", "user").put("recipient", userId)
        )
        signIn()
        composeRule.onNodeWithText("More").await().performClick()
        composeRule.onNodeWithTag("notificationsRow").await().performClick()
        composeRule.onNodeWithTag("notificationRow_$lowStockTitle").await()
        composeRule.onNodeWithTag("notificationRow_$maintenanceDueTitle").await()
        assertTrue(composeRule.onAllNodesWithTag("notificationRow_$personMessageTitle").fetchSemanticsNodes().isEmpty())
        settle()
        composeRule.captureManualScreenshot(
            "steps-android", "notifications-01-inbox",
            "Notifications shows maintenance, booking and reagent alerts from the server. Unread ones are marked with a dot.",
            fullWindow = true
        )
        composeRule.onNodeWithTag("notificationRow_$lowStockTitle").performClick()
        composeRule.waitUntil(20_000) { composeRule.onAllNodesWithTag("notificationRow_$lowStockTitle").fetchSemanticsNodes().isEmpty() }
        composeRule.waitUntil(20_000) { composeRule.onAllNodesWithText("Trypsin Gold (MS Grade)").fetchSemanticsNodes().isNotEmpty() }
        settle()
        composeRule.captureManualScreenshot(
            "steps-android", "notifications-02-opened", "Tapping a reagent alert opens that reagent.", fullWindow = true
        )
        Espresso.pressBack()
        composeRule.onNodeWithTag("markAllNotificationsReadButton").await().performClick()
        composeRule.waitUntil(20_000) { composeRule.onAllNodesWithTag("notificationUnreadDot").fetchSemanticsNodes().isEmpty() }
        val states = objects(request("notifications/?limit=200").getJSONArray("results"))
            .associate { it.getString("title") to it.getBoolean("is_read") }
        assertEquals(true, states[lowStockTitle])
        assertEquals(true, states[maintenanceDueTitle])
        assertEquals(false, states[personMessageTitle])
    }

    @Test
    fun cancelASentLabGroupInvitation() {
        request("lab-groups/$labGroupId/invite_user/", json = JSONObject().put("invited_email", invitedEmail).put("message", "Join the HEp-3 dormancy project"))
        signIn()
        composeRule.onNodeWithText("More").await().performClick()
        composeRule.onNodeWithText("Lab Groups").await().performClick()
        composeRule.waitUntil(20_000) {
            composeRule.onAllNodesWithText(labGroupName).fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithText("Sync Now").fetchSemanticsNodes().isNotEmpty()
        }
        if (composeRule.onAllNodesWithText(labGroupName).fetchSemanticsNodes().isEmpty()) composeRule.onNodeWithText("Sync Now").performClick()
        composeRule.onNode(hasText(labGroupName) and !hasSetTextAction()).await(30_000).performClick()
        composeRule.onNodeWithTag("pendingInvitation_$invitedEmail").await().performScrollTo()
        settle()
        composeRule.captureManualScreenshot(
            "steps-android", "lab-group-invitations-01",
            "Pending Invitations lists the invitations nobody has answered yet.", fullWindow = true
        )
        composeRule.onNodeWithTag("cancelInvitation_$invitedEmail").performClick()
        composeRule.onNodeWithTag("confirmCancelInvitationButton").await().performClick()
        composeRule.waitUntil(20_000) { composeRule.onAllNodesWithTag("pendingInvitation_$invitedEmail").fetchSemanticsNodes().isEmpty() }
        val left = objects(request("lab-group-invitations/?lab_group=$labGroupId&limit=100").getJSONArray("results"))
            .filter { it.getString("invited_email") == invitedEmail }
        assertTrue(left.isNotEmpty() && left.all { it.getString("status") == "cancelled" })
    }

    @Test
    fun exportAProtocolAsHtml() {
        signIn()
        composeRule.onNode(hasText("Protocols") and hasClickAction()).await().performClick()
        composeRule.onNode(hasText("Expression and purification of Rab10", substring = true) and !hasSetTextAction()).await(30_000).performClick()
        Intents.init()
        try {
            intending(hasAction(Intent.ACTION_CHOOSER)).respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))
            composeRule.onNodeWithContentDescription("More options").await().performClick()
            composeRule.onNodeWithTag("exportProtocolHtmlButton").await().performClick()
            composeRule.waitUntil(20_000) { Intents.getIntents().any { it.action == Intent.ACTION_CHOOSER } }
            intended(allOf(hasAction(Intent.ACTION_CHOOSER), hasExtra(Intent.EXTRA_TITLE, "Export protocol")))
            val chooser = Intents.getIntents().first { it.action == Intent.ACTION_CHOOSER }
            val shared = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)!!
            assertTrue(shared.getStringExtra(Intent.EXTRA_TEXT).orEmpty().contains("token="))
        } finally {
            Intents.release()
        }
    }

    private fun openInstrument() {
        signIn()
        composeRule.onNodeWithText("More").await().performClick()
        composeRule.onNodeWithText("Instruments").await().performClick()
        composeRule.waitUntil(20_000) {
            composeRule.onAllNodesWithText(instrumentName).fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithText("Sync Now").fetchSemanticsNodes().isNotEmpty()
        }
        if (composeRule.onAllNodesWithText(instrumentName).fetchSemanticsNodes().isEmpty()) composeRule.onNodeWithText("Sync Now").performClick()
        composeRule.onNode(hasText(instrumentName) and !hasSetTextAction()).await(30_000).performClick()
        composeRule.onNodeWithText("Maintenance").await()
    }

    private fun support(): JSONObject? =
        objects(request("instruments/$instrumentId/").getJSONArray("support_information")).firstOrNull { it.optString("vendor_name") == vendorName }

    private fun permission(): JSONObject? =
        objects(request("instrument-permissions/?instrument=$instrumentId&limit=100").getJSONArray("results"))
            .firstOrNull { it.optString("user_username") == "submitter" }

    private fun attachments(): List<JSONObject> =
        objects(request("maintenance-log-annotations/?maintenance_log=$maintenanceLogId&limit=100").getJSONArray("results"))

    private fun instrumentFiles(): List<JSONObject> =
        objects(request("instrument-annotations/?instrument=$instrumentId&limit=100").getJSONArray("results"))
            .filter { it.getLong("instrument") == instrumentId }

    private fun templateTables(): List<JSONObject> =
        objects(request("metadata-tables/?search=${Uri.encode(templateTableName)}&limit=50").getJSONArray("results"))
            .filter { it.getString("name") == templateTableName }

    private fun restoreJobDetails() {
        objects(request("instrument-jobs/?search=${Uri.encode(historyJobName)}&limit=50").getJSONArray("results"))
            .filter { it.optString("job_name") == historyJobName }
            .forEach { request("instrument-jobs/${it.getLong("id")}/", method = "DELETE") }
        val cleared = JSONObject().put("job_name", editedJobName).put("sample_number", JSONObject.NULL)
            .put("search_engine", JSONObject.NULL).put("search_engine_version", JSONObject.NULL)
            .put("method", JSONObject.NULL).put("location", JSONObject.NULL)
        request("instrument-jobs/$editedJobId/", json = cleared, method = "PATCH")
    }

    private fun removeSeededNotifications() {
        val titles = setOf(lowStockTitle, maintenanceDueTitle, personMessageTitle)
        objects(request("notifications/?limit=200").getJSONArray("results"))
            .filter { it.optString("title") in titles }
            .forEach { request("notifications/${it.getString("id")}/", method = "DELETE") }
    }

    private fun settle() {
        composeRule.waitForIdle()
        Thread.sleep(500)
        composeRule.waitForIdle()
    }

    private fun copyScreenshotsOut() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val screenshotsDir = File(context.getExternalFilesDir(null), "manual_screenshots")
        val device = androidx.test.uiautomator.UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.executeShellCommand("mkdir -p /sdcard/manual_screenshots_gaps")
        device.executeShellCommand("cp -r ${screenshotsDir.absolutePath}/. /sdcard/manual_screenshots_gaps/")
    }

    private fun objects(array: JSONArray): List<JSONObject> = (0 until array.length()).map(array::getJSONObject)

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
