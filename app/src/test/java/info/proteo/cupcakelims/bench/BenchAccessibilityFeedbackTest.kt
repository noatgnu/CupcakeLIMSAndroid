package info.proteo.cupcakelims.bench

import info.proteo.cupcakelims.bench.data.BenchAudioFeedback
import info.proteo.cupcakelims.bench.data.BenchEarconCue
import info.proteo.cupcakelims.bench.data.BenchEarconKind
import info.proteo.cupcakelims.bench.data.BenchFeedbackVerbosity
import info.proteo.cupcakelims.bench.data.BenchRunningTimerSnapshot
import info.proteo.cupcakelims.bench.data.BenchTimerMilestone
import info.proteo.cupcakelims.bench.data.BenchTimerMilestoneTracker
import info.proteo.cupcakelims.bench.data.BenchVisualCue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BenchAccessibilityFeedbackTest {

    @Test
    fun silencedFeedbackPlaysNothingButKeepsVisualCue() {
        val spoken = mutableListOf<String>()
        val haptics = mutableListOf<BenchEarconKind>()
        val earcons = mutableListOf<BenchEarconKind>()
        val feedback = BenchAudioFeedback(
            context = null,
            isScreenReaderActiveProvider = { false },
            hapticExecutor = { haptics.add(it) },
            audioEarconExecutor = { earcons.add(it) },
            customSpeechExecutor = { spoken.add(it) },
            isSilenced = true
        )

        feedback.playEarcon(BenchEarconKind.CAPTURED, BenchFeedbackVerbosity.FULL_READBACK)
        feedback.speak("Step 2 of 5", BenchFeedbackVerbosity.FULL_READBACK)

        assertTrue(spoken.isEmpty())
        assertTrue(haptics.isEmpty())
        assertTrue(earcons.isEmpty())
        assertFalse(feedback.isSpeaking.value)
        assertEquals(BenchEarconKind.CAPTURED, feedback.lastCue.value?.kind)
    }

    @Test
    fun skipsTtsWhenTalkBackIsActive() {
        val spoken = mutableListOf<String>()
        val feedback = BenchAudioFeedback(
            context = null,
            isScreenReaderActiveProvider = { true },
            hapticExecutor = {},
            audioEarconExecutor = {},
            customSpeechExecutor = { spoken.add(it) }
        )

        feedback.speak("Step 2 of 5", BenchFeedbackVerbosity.FULL_READBACK)

        assertTrue(spoken.isEmpty())
        assertNull(feedback.screenReaderAnnouncement.value)
    }

    @Test
    fun emitsScreenReaderAnnouncementOnlyWhenRequestedUnderTalkBack() {
        val spoken = mutableListOf<String>()
        val feedback = BenchAudioFeedback(
            context = null,
            isScreenReaderActiveProvider = { true },
            hapticExecutor = {},
            audioEarconExecutor = {},
            customSpeechExecutor = { spoken.add(it) }
        )

        feedback.speak("Add 50 microliters of buffer.", BenchFeedbackVerbosity.QUIET, announceWhenScreenReaderActive = true)

        assertTrue(spoken.isEmpty())
        assertEquals("Add 50 microliters of buffer.", feedback.screenReaderAnnouncement.value?.second)
        val first = feedback.screenReaderAnnouncement.value!!.first
        feedback.speak("Add 50 microliters of buffer.", BenchFeedbackVerbosity.QUIET, announceWhenScreenReaderActive = true)
        assertTrue(feedback.screenReaderAnnouncement.value!!.first != first)
    }

    @Test
    fun speaksNormallyWhenTalkBackIsOffAndVerbosityIsFullReadback() {
        val spoken = mutableListOf<String>()
        val feedback = BenchAudioFeedback(
            context = null,
            isScreenReaderActiveProvider = { false },
            hapticExecutor = {},
            audioEarconExecutor = {},
            customSpeechExecutor = { spoken.add(it) }
        )

        feedback.speak("Timer started.", BenchFeedbackVerbosity.EARCONS_ONLY)
        feedback.speak("Timer started.", BenchFeedbackVerbosity.FULL_READBACK)

        assertEquals(listOf("Timer started."), spoken)
    }

    @Test
    fun playsHapticAndSetsVisualCueEvenWhenQuiet() {
        val haptics = mutableListOf<BenchEarconKind>()
        val audioEarcons = mutableListOf<BenchEarconKind>()
        val feedback = BenchAudioFeedback(
            context = null,
            isScreenReaderActiveProvider = { false },
            hapticExecutor = { haptics.add(it) },
            audioEarconExecutor = { audioEarcons.add(it) },
            customSpeechExecutor = {}
        )

        feedback.playEarcon(BenchEarconKind.TIMER_DONE, BenchFeedbackVerbosity.QUIET)
        assertEquals(listOf(BenchEarconKind.TIMER_DONE), haptics)
        assertTrue(audioEarcons.isEmpty())
        assertEquals(BenchEarconKind.TIMER_DONE, feedback.lastCue.value?.kind)

        feedback.playEarcon(BenchEarconKind.ERROR, BenchFeedbackVerbosity.EARCONS_ONLY)
        assertEquals(listOf(BenchEarconKind.TIMER_DONE, BenchEarconKind.ERROR), haptics)
        assertEquals(listOf(BenchEarconKind.ERROR), audioEarcons)
        assertEquals(BenchEarconKind.ERROR, feedback.lastCue.value?.kind)
    }

    @Test
    fun navigationEarconsSkipTheCueAndHapticsCanBeTurnedOff() {
        val haptics = mutableListOf<BenchEarconKind>()
        val feedback = BenchAudioFeedback(
            context = null,
            isScreenReaderActiveProvider = { false },
            hapticExecutor = { haptics.add(it) },
            audioEarconExecutor = {},
            customSpeechExecutor = {}
        )

        feedback.playEarcon(BenchEarconKind.CAPTURED, BenchFeedbackVerbosity.FULL_READBACK, showsVisualCue = false)
        assertNull(feedback.lastCue.value)
        assertEquals(listOf(BenchEarconKind.CAPTURED), haptics)

        feedback.hapticsEnabled = false
        feedback.playEarcon(BenchEarconKind.ERROR, BenchFeedbackVerbosity.FULL_READBACK)
        assertEquals(listOf(BenchEarconKind.CAPTURED), haptics)
        assertEquals(BenchEarconKind.ERROR, feedback.lastCue.value?.kind)
    }

    @Test
    fun visualCueKeepsItsOwnMessageAndClearsWhenStatusMovesOn() {
        assertNull(BenchVisualCue.raisedBy(BenchEarconCue(BenchEarconKind.CONFIRM_NEEDED, 1), "Confirm?"))
        assertNull(BenchVisualCue.raisedBy(BenchEarconCue(BenchEarconKind.LISTENING, 2), "Listening"))

        val captured = BenchVisualCue.raisedBy(BenchEarconCue(BenchEarconKind.CAPTURED, 3), "Photo saved.")!!
        assertEquals("Photo saved.", captured.message)
        assertTrue(captured.survivesStatusChange("Photo saved."))
        assertFalse(captured.survivesStatusChange("Step 3 of 5"))
        assertFalse(captured.isDismissible)

        val done = BenchVisualCue.raisedBy(BenchEarconCue(BenchEarconKind.TIMER_DONE, 4), "Timer complete for Step 2.")!!
        assertTrue(done.survivesStatusChange("Step 3 of 5"))
        assertTrue(done.isDismissible)

        val warning = BenchVisualCue.raisedBy(BenchEarconCue(BenchEarconKind.TIMER_WARNING, 5), "1 minute remaining on Step 2.")!!
        assertFalse(warning.survivesStatusChange("Step 3 of 5"))
    }

    @Test
    fun timerMilestoneTrackerStaysQuietForThresholdsPassedBeforeItWasSeen() {
        val expired = listOf(BenchRunningTimerSnapshot("tk4", "Step 4", "e1#300", 300, 0))
        val tracker = BenchTimerMilestoneTracker()
        assertTrue(tracker.evaluate(expired).isEmpty())
        assertTrue(tracker.evaluate(expired).isEmpty())
        assertTrue(BenchTimerMilestoneTracker().evaluate(expired).isEmpty())

        val midway = BenchTimerMilestoneTracker()
        assertTrue(midway.evaluate(listOf(BenchRunningTimerSnapshot("tk5", "Step 5", "m1#300", 300, 45))).isEmpty())
        assertEquals(
            listOf(BenchTimerMilestone.TEN_SECONDS),
            midway.evaluate(listOf(BenchRunningTimerSnapshot("tk5", "Step 5", "m1#300", 300, 10))).map { it.milestone }
        )
    }

    @Test
    fun timerMilestoneTrackerFiresOneMinuteTenSecondsAndDoneOnce() {
        val tracker = BenchTimerMilestoneTracker()
        fun snap(remaining: Int, total: Int = 120, sig: String = "t1#120") = listOf(
            BenchRunningTimerSnapshot("tk1", "Step 1", sig, total, remaining)
        )

        assertTrue(tracker.evaluate(snap(90)).isEmpty())

        val m60 = tracker.evaluate(snap(60))
        assertEquals(listOf(BenchTimerMilestone.ONE_MINUTE), m60.map { it.milestone })
        assertEquals(BenchEarconKind.TIMER_WARNING, m60.first().earconKind)
        assertTrue(tracker.evaluate(snap(59)).isEmpty())

        val m10 = tracker.evaluate(snap(10))
        assertEquals(listOf(BenchTimerMilestone.TEN_SECONDS), m10.map { it.milestone })
        assertTrue(tracker.evaluate(snap(5)).isEmpty())

        val done = tracker.evaluate(snap(0))
        assertEquals(listOf(BenchTimerMilestone.DONE), done.map { it.milestone })
        assertEquals(BenchEarconKind.TIMER_DONE, done.first().earconKind)
        assertTrue(tracker.evaluate(snap(0)).isEmpty())

        assertTrue(tracker.evaluate(snap(120, total = 120, sig = "t2#120")).isEmpty())
        val rerun = tracker.evaluate(snap(60, total = 120, sig = "t2#120"))
        assertEquals(listOf(BenchTimerMilestone.ONE_MINUTE), rerun.map { it.milestone })
    }

    @Test
    fun timerMilestoneTrackerSkipsAlreadyPassedThresholdsForShortTimers() {
        val tracker = BenchTimerMilestoneTracker()
        assertTrue(
            tracker.evaluate(
                listOf(BenchRunningTimerSnapshot("tk2", "Step 2", "s1#30", 30, 30))
            ).isEmpty()
        )
        assertEquals(
            listOf(BenchTimerMilestone.TEN_SECONDS),
            tracker.evaluate(
                listOf(BenchRunningTimerSnapshot("tk2", "Step 2", "s1#30", 30, 10))
            ).map { it.milestone }
        )
        assertTrue(
            tracker.evaluate(
                listOf(BenchRunningTimerSnapshot("tk3", "Step 3", "s2#5", 5, 5))
            ).isEmpty()
        )
        assertEquals(
            listOf(BenchTimerMilestone.DONE),
            tracker.evaluate(
                listOf(BenchRunningTimerSnapshot("tk3", "Step 3", "s2#5", 5, 0))
            ).map { it.milestone }
        )
    }
}
