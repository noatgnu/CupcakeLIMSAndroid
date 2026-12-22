package info.proteo.cupcakelims

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.hilt.work.HiltWorkerFactory
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckResult
import com.google.android.apps.common.testing.accessibility.framework.integrations.espresso.AccessibilityValidator
import com.google.android.apps.common.testing.accessibility.framework.integrations.espresso.AccessibilityViewCheckException
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.AppearanceStore
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.OntologyPreferencesStore
import info.proteo.cupcakelims.data.backup.TutorialNotebook
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import kotlinx.coroutines.runBlocking
import org.hamcrest.BaseMatcher
import org.hamcrest.Description
import org.hamcrest.Matcher
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import javax.inject.Inject

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class AccessibilityAuditUITest {

    private data class KnownException(
        val checkClassSimpleName: String,
        val messageSubstring: String,
        val reason: String
    ) {
        fun matches(result: AccessibilityCheckResult): Boolean {
            val checkName = result.sourceCheckClass?.simpleName.orEmpty()
            val message = result.getMessage(java.util.Locale.US)?.toString().orEmpty()
            return checkName == checkClassSimpleName && message.contains(messageSubstring, ignoreCase = true)
        }
    }

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val prepareStateRule = object : ExternalResource() {
        override fun before() {
            hiltRule.inject()
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            initializeTestWorkManager(context, workerFactory)
            runBlocking {
                if (knownInstanceStore.isTutorialActive()) {
                    instanceRepository.exitTutorial()
                }
                TutorialNotebook.clearProgress(context)
                ontologyPreferencesStore.markPreloadPromptAnswered()
                databaseProvider.deleteNotebookFiles(TutorialNotebook.STORAGE_KEY)
                pendingStorage.removeContext(TutorialNotebook.attachmentContextKey())
                databaseProvider.deleteNotebookFiles(null)
                pendingStorage.removeContext(PendingAnnotationFileStorage.contextKey(null))
                appearanceStore.setLargerTapTargets(false)
                appearanceStore.resetBenchInputConfig()
                instanceRepository.leaveActiveContext()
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
    lateinit var knownInstanceStore: KnownInstanceStore

    @Inject
    lateinit var ontologyPreferencesStore: OntologyPreferencesStore

    @Inject
    lateinit var databaseProvider: CupcakeDatabaseProvider

    @Inject
    lateinit var pendingStorage: PendingAnnotationFileStorage

    @Inject
    lateinit var appearanceStore: AppearanceStore

    @Before
    fun configureAccessibilityChecks() {
        val validator = AccessibilityValidator()
        validator.setRunChecksFromRootView(true)
        if (KNOWN_EXCEPTIONS.isNotEmpty()) {
            validator.setSuppressingResultMatcher(buildSuppressionMatcher(KNOWN_EXCEPTIONS))
        }
        composeRule.enableAccessibilityChecks(validator)
    }

    @Test
    fun loginAndCoreScreensPassAccessibilityAudit() {
        val allFailures = mutableListOf<String>()

        composeRule.onNodeWithText("Continue Offline").await()
        auditCurrentScreen("InstanceStart", allFailures)

        composeRule.onNodeWithText("Continue Offline").performClick()
        composeRule.onNodeWithTag("tab.more").await()
        clickTab("tab.more")
        composeRule.onNodeWithText("Appearance").await()
        auditCurrentScreen("MoreSettings", allFailures)

        composeRule.onNodeWithText("Appearance").performScrollTo().performClick()
        composeRule.onNodeWithText("Step Text Size").await()
        auditCurrentScreen("AppearanceSettings", allFailures)
        composeRule.onNodeWithContentDescription("Back").await().performClick()

        composeRule.onNodeWithText("Accessibility").await().performScrollTo().performClick()
        composeRule.onNodeWithTag("protocolLineSpacingPicker").await()
        auditCurrentScreen("AccessibilitySettings", allFailures)

        composeRule.onNodeWithTag("benchInputSettingsLink").await().performScrollTo().performClick()
        composeRule.onNodeWithTag("singleKeyShortcutsToggle").await()
        auditCurrentScreen("BenchInputSettings", allFailures)
        composeRule.onNodeWithContentDescription("Back").await().performClick()

        composeRule.onNodeWithContentDescription("Back").await().performClick()

        composeRule.onNodeWithText("Help").await().performScrollTo().performClick()
        composeRule.onNodeWithTag("settingsTutorialButton").await().performClick()
        composeRule.onNodeWithTag("tutorialStartButton_find-your-way-around").await()
        auditCurrentScreen("TutorialList", allFailures)

        composeRule.onNode(hasScrollAction()).await()
            .performScrollToNode(hasTestTag("tutorialStartButton_find-your-way-around"))
        composeRule.onNodeWithTag("tutorialStartButton_find-your-way-around").await().performClick()
        composeRule.onNodeWithTag("tutorialStepTitle").await()
        auditCurrentScreen("ProtocolsWithTutorialOverlay", allFailures)

        repeat(10) {
            if (runCatching { composeRule.onNodeWithTag("tutorialFinishKeepExploringButton").fetchSemanticsNode() }.isSuccess) {
                return@repeat
            }
            val nextNode = composeRule.onNodeWithTag("tutorialNextButton")
            val skipNode = composeRule.onNodeWithTag("tutorialSkipButton")
            when {
                runCatching { nextNode.fetchSemanticsNode() }.isSuccess -> nextNode.performClick()
                runCatching { skipNode.fetchSemanticsNode() }.isSuccess -> skipNode.performClick()
            }
            composeRule.waitUntil(5_000) {
                runCatching { composeRule.onNodeWithTag("tutorialFinishKeepExploringButton").fetchSemanticsNode() }.isSuccess ||
                    runCatching { composeRule.onNodeWithTag("tutorialStepTitle").fetchSemanticsNode() }.isSuccess
            }
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("tutorialFinishKeepExploringButton").await().performClick()
        clickTab("tab.protocols")

        composeRule.onNodeWithTag("protocolListItem_$RAB10_PROTOCOL_ID").await().performClick()
        composeRule.onNode(hasText("Expression and purification of Rab10", substring = true)).await()
        auditCurrentScreen("ProtocolDetail", allFailures)

        composeRule.onNodeWithContentDescription("Back").await().performClick()
        clickTab("tab.storage")
        composeRule.onNode(hasText("-20°C Freezer", substring = true)).await()
        auditCurrentScreen("Storage", allFailures)

        clickTab("tab.sessions")
        composeRule.onNode(hasText(SEEDED_SESSION_NAME) and !hasTestTag("tutorialStepBody")).await()
        auditCurrentScreen("SessionsList", allFailures)

        composeRule.onNode(hasText(SEEDED_SESSION_NAME) and !hasTestTag("tutorialStepBody")).performClick()
        composeRule.onNodeWithContentDescription("Bench Mode").await()
        auditCurrentScreen("SessionDetail", allFailures)

        composeRule.onNodeWithTag("sessionViewOptionsButton").performClick()
        composeRule.onNodeWithTag("hideScratchedToggle").await()
        auditCurrentScreen("SessionViewOptions", allFailures, inTopmostWindow = true)
        Espresso.pressBack()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("sessionViewOptionsSheet").fetchSemanticsNodes().isEmpty()
        }

        composeRule.onNodeWithContentDescription("Bench Mode").performClick()
        composeRule.onNodeWithTag("benchCommandField").await()
        auditCurrentScreen("BenchMode", allFailures)

        if (allFailures.isNotEmpty()) {
            fail("Android accessibility audit failures:\n" + allFailures.joinToString("\n"))
        }
    }

    @Test
    fun benchModeRemappedControlsAndLargerTapTargetsDriveSession() {
        composeRule.onNodeWithText("Continue Offline").await().performClick()
        composeRule.onNodeWithTag("tab.more").await()
        clickTab("tab.more")

        composeRule.onNodeWithText("Accessibility").await().performScrollTo().performClick()
        composeRule.onNodeWithTag("largerTapTargetsToggle").await().performScrollTo().performClick()

        composeRule.onNodeWithTag("benchInputSettingsLink").await().performScrollTo().performClick()
        composeRule.onNodeWithTag("benchInputSettingsList").await()
            .performScrollToNode(hasTestTag("remappableKeysHeader"))
        composeRule.onNodeWithTag("remappableKeysHeader").await().performClick()
        composeRule.onNodeWithTag("benchInputSettingsList").await()
            .performScrollToNode(hasTestTag("keyBinding_f21"))
        composeRule.onNodeWithTag("keyBinding_f21").await().performClick()
        composeRule.onNodeWithTag("actionOption_captureOCR").await().performClick()

        composeRule.onNodeWithContentDescription("Back").await().performClick()
        composeRule.onNodeWithContentDescription("Back").await().performClick()

        composeRule.onNodeWithText("Help").await().performScrollTo().performClick()
        composeRule.onNodeWithTag("settingsTutorialButton").await().performClick()
        composeRule.onNode(hasScrollAction()).await()
            .performScrollToNode(hasTestTag("tutorialStartButton_find-your-way-around"))
        composeRule.onNodeWithTag("tutorialStartButton_find-your-way-around").await().performClick()
        composeRule.onNodeWithTag("tutorialStepTitle").await()

        repeat(10) {
            if (runCatching { composeRule.onNodeWithTag("tutorialFinishKeepExploringButton").fetchSemanticsNode() }.isSuccess) {
                return@repeat
            }
            val nextNode = composeRule.onNodeWithTag("tutorialNextButton")
            val skipNode = composeRule.onNodeWithTag("tutorialSkipButton")
            when {
                runCatching { nextNode.fetchSemanticsNode() }.isSuccess -> nextNode.performClick()
                runCatching { skipNode.fetchSemanticsNode() }.isSuccess -> skipNode.performClick()
            }
            composeRule.waitUntil(5_000) {
                runCatching { composeRule.onNodeWithTag("tutorialFinishKeepExploringButton").fetchSemanticsNode() }.isSuccess ||
                    runCatching { composeRule.onNodeWithTag("tutorialStepTitle").fetchSemanticsNode() }.isSuccess
            }
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("tutorialFinishKeepExploringButton").await().performClick()

        clickTab("tab.sessions")
        composeRule.onNode(hasText(SEEDED_SESSION_NAME) and !hasTestTag("tutorialStepBody")).await().performClick()
        composeRule.onNodeWithContentDescription("Bench Mode").await().performClick()
        composeRule.onNodeWithTag("benchCommandField").await()

        val nextStepBounds = composeRule.onNodeWithTag("bench.nextStep").await().getUnclippedBoundsInRoot()
        org.junit.Assert.assertTrue(
            "Expected larger tap target >= 56dp, got ${nextStepBounds.height}",
            nextStepBounds.height >= 56.dp
        )

        composeRule.onNode(hasTestTag("benchStepCounter") and hasText("Step 1 of", substring = true)).await()
        composeRule.onNodeWithTag("benchCommandField").await().performClick()
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.dispatchKeyEvent(AndroidKeyEvent(AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_F15))
        }
        composeRule.onNode(hasTestTag("benchStepCounter") and hasText("Step 2 of", substring = true)).await()

        composeRule.activityRule.scenario.onActivity { activity ->
            activity.dispatchKeyEvent(AndroidKeyEvent(AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_F13))
        }
        composeRule.onNode(hasTestTag("benchStepCounter") and hasText("Step 1 of", substring = true)).await()

        composeRule.activityRule.scenario.onActivity { activity ->
            activity.dispatchKeyEvent(AndroidKeyEvent(AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_ESCAPE))
        }
        composeRule.waitForIdle()

        composeRule.activityRule.scenario.onActivity { activity ->
            activity.dispatchKeyEvent(AndroidKeyEvent(AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_PAGE_DOWN))
        }
        composeRule.onNode(hasTestTag("benchStepCounter") and hasText("Step 2 of", substring = true)).await()

        composeRule.activityRule.scenario.onActivity { activity ->
            activity.dispatchKeyEvent(AndroidKeyEvent(AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_F21))
        }
        composeRule.onNodeWithTag("bench_ocr_read_display").await()
    }

    private fun auditCurrentScreen(screen: String, failures: MutableList<String>, inTopmostWindow: Boolean = false) {
        composeRule.waitForIdle()
        try {
            val root = if (inTopmostWindow) composeRule.onAllNodes(isRoot()).onLast() else composeRule.onRoot()
            root.tryPerformAccessibilityChecks()
        } catch (error: AccessibilityViewCheckException) {
            error.results.forEach { result ->
                val checkName = result.sourceCheckClass?.simpleName ?: "UnknownCheck"
                val message = result.getMessage(java.util.Locale.US)?.toString() ?: result.toString()
                failures.add("[$screen] $checkName: $message")
            }
        }
    }

    private fun clickTab(tag: String) {
        composeRule.onNodeWithTag(tag).await()
        runCatching { Espresso.closeSoftKeyboard() }
        composeRule.waitUntil(5_000) {
            val insets = ViewCompat.getRootWindowInsets(composeRule.activity.window.decorView)
            insets?.isVisible(WindowInsetsCompat.Type.ime()) != true
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(tag).performClick()
    }

    private fun SemanticsNodeInteraction.await(): SemanticsNodeInteraction {
        composeRule.waitUntil(15_000) { runCatching { fetchSemanticsNode() }.isSuccess }
        return this
    }

    private fun buildSuppressionMatcher(exceptions: List<KnownException>): Matcher<AccessibilityCheckResult> =
        object : BaseMatcher<AccessibilityCheckResult>() {
            override fun matches(item: Any?): Boolean {
                val result = item as? AccessibilityCheckResult ?: return false
                return exceptions.any { it.matches(result) }
            }

            override fun describeTo(description: Description) {
                description.appendText("known Android accessibility exceptions")
            }
        }

    companion object {
        private const val RAB10_PROTOCOL_ID = "11111111-0000-4000-8000-000000000001"
        private const val SEEDED_SESSION_NAME = "Rab10 Prep, Batch 12"

        private val KNOWN_EXCEPTIONS: List<KnownException> = emptyList()
    }
}
