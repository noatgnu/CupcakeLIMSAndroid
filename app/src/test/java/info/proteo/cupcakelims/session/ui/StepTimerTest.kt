package info.proteo.cupcakelims.session.ui

import info.proteo.cupcakelims.session.data.TimeKeeperEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class StepTimerTest {

    private fun timeKeeper(
        started: Boolean,
        startTime: String? = null,
        currentDuration: Int = 120
    ) = TimeKeeperEntity(
        serverId = 1,
        sessionClientId = "s",
        stepClientId = "step",
        started = started,
        startTime = startTime,
        currentDuration = currentDuration,
        originalDuration = 120
    )

    @Test
    fun `a stopped timer shows its stored remaining duration`() {
        assertEquals(120, remainingSeconds(timeKeeper(started = false), System.currentTimeMillis()))
    }

    @Test
    fun `a running timer counts down from its start time`() {
        val start = Instant.parse("2026-08-13T10:00:00Z")
        val now = start.plusSeconds(30).toEpochMilli()
        assertEquals(90, remainingSeconds(timeKeeper(true, start.toString()), now))
    }

    @Test
    fun `a running timer never goes negative`() {
        val start = Instant.parse("2026-08-13T10:00:00Z")
        val now = start.plusSeconds(500).toEpochMilli()
        assertEquals(0, remainingSeconds(timeKeeper(true, start.toString()), now))
    }

    @Test
    fun `a running timer with no start time falls back to stored duration`() {
        assertEquals(120, remainingSeconds(timeKeeper(true, null), System.currentTimeMillis()))
    }

    @Test
    fun `an unparseable start time falls back rather than throwing`() {
        assertEquals(120, remainingSeconds(timeKeeper(true, "not-a-time"), System.currentTimeMillis()))
    }

    @Test
    fun `formats as minutes and seconds, adding hours once the timer reaches an hour`() {
        assertEquals("02:00", formatTimer(120))
        assertEquals("00:07", formatTimer(7))
        assertEquals("10:05", formatTimer(605))
        assertEquals("4:00:00", formatTimer(14_400))
        assertEquals("1:30:05", formatTimer(5_405))
    }
}
