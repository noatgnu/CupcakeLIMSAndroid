package info.proteo.cupcakelims.bench

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import info.proteo.cupcakelims.bench.ui.BenchScreenReaderAnnouncer
import org.junit.Rule
import org.junit.Test

class BenchScreenReaderAnnouncerTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun announcesNewMessagesThroughAPoliteLiveRegionAndSkipsTheOneAlreadyShown() {
        var announcement by mutableStateOf<Pair<Long, String>?>(1L to "Stale message")
        composeRule.setContent { BenchScreenReaderAnnouncer(announcement) }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("benchScreenReaderAnnouncement").assertTextEquals("")

        announcement = 2L to "Add 50 microliters of buffer."
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("benchScreenReaderAnnouncement")
            .assertTextEquals("Add 50 microliters of buffer.")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))

        announcement = 3L to "Add 50 microliters of buffer."
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("benchScreenReaderAnnouncement")
            .assertTextEquals("Add 50 microliters of buffer.")
    }
}
