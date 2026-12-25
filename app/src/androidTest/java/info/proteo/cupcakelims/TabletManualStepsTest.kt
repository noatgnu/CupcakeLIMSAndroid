package info.proteo.cupcakelims

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.hilt.work.HiltWorkerFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.OntologyPreferencesStore
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import javax.inject.Inject

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class TabletManualStepsTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val prepareStateRule = object : ExternalResource() {
        override fun before() {
            hiltRule.inject()
            initializeTestWorkManager(InstrumentationRegistry.getInstrumentation().targetContext, workerFactory)
            runBlocking {
                instanceRepository.leaveActiveContext()
                ontologyPreferencesStore.markPreloadPromptAnswered()
            }
        }
    }

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var instanceRepository: InstanceRepository

    @Inject
    lateinit var ontologyPreferencesStore: OntologyPreferencesStore

    @Test
    fun captureTabletManualSteps() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(context.resources.configuration.smallestScreenWidthDp >= 600)

        signIn()
        railItem("Protocols").assertExistsWithWait()

        tapRail("Sessions")
        composeRule.onNodeWithTag("sessionSearchField").assertExistsWithWait()
        waitForText("Rab10 Prep, Batch 12")
        listRow("Rab10 Prep, Batch 12").performClick()
        dismissNotNowIfPresent()
        waitForText("Using a 200", substring = true)
        capture("tablet-session-detail", "Sessions keeps the session list beside the open session, so you can switch runs without losing your place.")

        tapRail("Jobs")
        composeRule.onNodeWithTag("jobSearchField").assertExistsWithWait()
        waitForText("HEp-3 dormancy (PXD036453)")
        capture("tablet-jobs", "Jobs also adapts to a two-pane layout on a tablet.")
        listRow("HEp-3 dormancy (PXD036453)").performClick()
        waitForText("Funding")
        capture("tablet-job-detail", "Selecting a job shows its funding, lab group, staff and metadata table alongside the list.")

        tapRail("Storage")
        composeRule.onNodeWithTag("storageSearchField").assertExistsWithWait()
        waitForText("Proteomics Freezer")
        listRow("Proteomics Freezer").performClick()
        waitForText("Trypsin Gold (MS Grade)", substring = true)
        listRow("Trypsin Gold (MS Grade)").performClick()
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Trypsin Gold (MS Grade)", substring = true).fetchSemanticsNodes().size >= 2
        }
        capture("tablet-storage", "Storage shows a location's sub-locations and reagents beside the selected reagent's details.")

        tapRail("More")
        composeRule.onNodeWithText("Instruments").assertExistsWithWait()
        composeRule.onNodeWithText("Instruments").performClick()
        composeRule.onNodeWithTag("instrumentSearchField").assertExistsWithWait()
        waitForText("LTQ Orbitrap Velos")
        listRow("LTQ Orbitrap Velos").performClick()
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("LTQ Orbitrap Velos", substring = true).fetchSemanticsNodes().size >= 2
        }
        settle()
        capture("tablet-instruments", "Instruments lists bookable instruments beside the selected instrument's details and bookings.")
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        for (attempt in 0 until 3) {
            if (composeRule.onAllNodesWithText("Projects").fetchSemanticsNodes().isNotEmpty()) break
            device.pressBack()
            settle()
        }

        composeRule.onNodeWithText("Projects").assertExistsWithWait()
        composeRule.onNodeWithText("Projects").performClick()
        waitForText("HEp-3 dormancy study")
        listRow("HEp-3 dormancy study").performClick()
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("HEp-3 dormancy study", substring = true).fetchSemanticsNodes().size >= 2
        }
        settle()
        capture("tablet-projects", "Projects, Lab Groups and session folders follow the same list and detail layout.")
        for (attempt in 0 until 3) {
            if (runCatching { railItem("Protocols").fetchSemanticsNode() }.isSuccess) break
            device.pressBack()
            settle()
        }

        tapRail("Protocols")
        composeRule.onNodeWithTag("protocolList").assertExistsWithWait()
        waitForText("Expression and purification of Rab10 (1-181)")
        capture("tablet-protocols", "On a tablet, the navigation moves to a side rail, and Protocols shows the list and an empty detail pane side by side.")
        listRow("Expression and purification of Rab10 (1-181)").performClick()
        composeRule.onNodeWithText("Start Session").assertExistsWithWait()
        waitForText("Isolation of monomeric Rab10", substring = true)
        capture("tablet-protocol-detail", "Selecting a protocol shows its sections alongside the list, instead of covering it.")
    }

    private fun capture(name: String, caption: String) {
        settle()
        composeRule.captureManualScreenshot("gui-android-tablet", name, caption)
    }

    private fun settle() {
        composeRule.waitForIdle()
        Thread.sleep(800)
        composeRule.waitForIdle()
    }

    private fun listRow(text: String): SemanticsNodeInteraction {
        return composeRule.onAllNodes(hasText(text) and !hasSetTextAction())[0]
    }

    private fun waitForText(text: String, substring: Boolean = false) {
        composeRule.waitUntil(25_000) {
            composeRule.onAllNodes(hasText(text, substring = substring) and !hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun dismissNotNowIfPresent() {
        runCatching {
            composeRule.waitUntil(3_000) { composeRule.onAllNodesWithText("Not Now").fetchSemanticsNodes().isNotEmpty() }
        }
        if (composeRule.onAllNodesWithText("Not Now").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onAllNodesWithText("Not Now")[0].performClick()
            composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText("Not Now").fetchSemanticsNodes().isEmpty() }
        }
    }

    private fun tapRail(label: String) {
        railItem(label).assertExistsWithWait()
        railItem(label).performClick()
        composeRule.waitForIdle()
    }

    private fun railItem(label: String): SemanticsNodeInteraction {
        return composeRule.onNode(hasText(label) and SemanticsMatcher("Role = Tab") { node ->
            node.config.getOrNull(SemanticsProperties.Role) == Role.Tab
        })
    }

    private fun SemanticsNodeInteraction.assertExistsWithWait(timeoutMillis: Long = 15_000) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching { fetchSemanticsNode() }.isSuccess
        }
    }

    private fun signIn(
        baseUrl: String = "http://10.0.2.2:8003/api/v1/",
        username: String = "testuser",
        password: String = "testuser123"
    ) {
        composeRule.onNodeWithText("Add Instance").assertExistsWithWait()
        composeRule.onNodeWithText("Add Instance").performClick()
        composeRule.onNodeWithTag("addInstanceBaseUrlField").assertExistsWithWait()
        composeRule.onNodeWithTag("addInstanceBaseUrlField").performTextInput(baseUrl)
        composeRule.onNodeWithTag("addInstanceContinueButton").performClick()
        composeRule.onNodeWithTag("loginUsernameField").assertExistsWithWait()
        composeRule.onNodeWithTag("loginUsernameField").performTextInput(username)
        composeRule.onNodeWithTag("loginPasswordField").performTextInput(password)
        composeRule.onNodeWithTag("loginSignInButton").performClick()
    }
}
