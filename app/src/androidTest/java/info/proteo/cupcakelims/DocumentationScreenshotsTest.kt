package info.proteo.cupcakelims

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.hilt.work.HiltWorkerFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.OntologyPreferencesStore
import kotlinx.coroutines.runBlocking
import org.junit.rules.ExternalResource
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class DocumentationScreenshotsTest {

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
    fun settingsScreensDocumentationScreenshots() {
        signIn()

        composeRule.onNodeWithText("More").assertExistsWithWait()
        composeRule.onNodeWithText("More").performClick()
        composeRule.onNodeWithText("Appearance").assertExistsWithWait()
        composeRule.captureManualScreenshot("gui-android", "home", "The More tab: workspace, lab, and settings shortcuts.")

        visitRow("Appearance", "gui-android", "settings-appearance", "Appearance settings: light, dark or follow the system.")
        visitRow("Account", "gui-android", "settings-account", "Account settings: your profile and password.")
        visitRow("API Tokens", "gui-android", "settings-api-tokens", "API Tokens: long-lived tokens for scripts and other devices to call the API directly.")
        visitRow("protocols.io", "gui-android", "settings-protocols-io", "Connecting a protocols.io account to import and export protocols.")
        visitRow("Metadata", "gui-android", "settings-metadata", "Metadata settings, including the default SDRF schema.")
        visitRow("Ontology Browser", "gui-android", "settings-ontology-browser", "Browsing and searching ontology terms, offline or online.")
        visitRow("Vocabularies", "gui-android", "settings-vocabularies", "Browsing the vocabularies available to metadata columns.")
        visitRow("Transcription", "gui-android", "settings-transcription", "Transcription settings for audio and video annotations.")
    }

    private fun visitRow(label: String, lineup: String, name: String, caption: String) {
        composeRule.onNode(hasText(label)).performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("Back").assertExistsWithWait()
        composeRule.waitForIdle()
        if (label == "protocols.io") {
            val loading = composeRule.onNodeWithContentDescription("protocolsIOAccountLoading")
            val disconnected = composeRule.onNodeWithContentDescription("protocolsIOAccessTokenField")
            val connected = composeRule.onNodeWithContentDescription("More options")
            composeRule.waitUntil(15_000) {
                runCatching { loading.fetchSemanticsNode() }.isFailure &&
                    (runCatching { disconnected.fetchSemanticsNode() }.isSuccess ||
                        runCatching { connected.fetchSemanticsNode() }.isSuccess)
            }
        } else {
            Thread.sleep(1500)
            composeRule.waitForIdle()
        }
        composeRule.captureManualScreenshot(lineup, name, caption)
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithText("Appearance").assertExistsWithWait()
    }

    private fun SemanticsNodeInteraction.assertExistsWithWait(timeoutMillis: Long = 15_000) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching { fetchSemanticsNode() }.isSuccess
        }
    }

    private fun signIn(
        baseUrl: String = "http://10.0.2.2:8002/api/v1/",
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
