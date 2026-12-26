package info.proteo.cupcakelims.wear.shared

import org.junit.Assert.assertEquals
import org.junit.Test

class CupcakeDurationTest {
    @Test
    fun compactMatchesWebClient() {
        assertEquals("0s", CupcakeDuration.compact(0))
        assertEquals("45s", CupcakeDuration.compact(45))
        assertEquals("20m", CupcakeDuration.compact(1_200))
        assertEquals("4h", CupcakeDuration.compact(14_400))
        assertEquals("1h 30m 15s", CupcakeDuration.compact(5_415))
        assertEquals("1d 4h", CupcakeDuration.compact(100_800))
        assertEquals("1d 1s", CupcakeDuration.compact(86_401))
    }

    @Test
    fun clockShowsHoursOnceTimerReachesAnHour() {
        assertEquals("00:00", CupcakeDuration.clock(0))
        assertEquals("09:59", CupcakeDuration.clock(599))
        assertEquals("59:59", CupcakeDuration.clock(3_599))
        assertEquals("4:00:00", CupcakeDuration.clock(14_400))
        assertEquals("28:00:15", CupcakeDuration.clock(100_815))
        assertEquals("00:00", CupcakeDuration.clock(-5))
    }

    @Test
    fun spokenUsesWholeWords() {
        assertEquals("4 hours", CupcakeDuration.spoken(14_400))
        assertEquals("1 hour 1 minute 1 second", CupcakeDuration.spoken(3_661))
        assertEquals("0 seconds", CupcakeDuration.spoken(0))
    }

    @Test
    fun speakableTurnsShortDurationsIntoWords() {
        assertEquals("Timer started (4 hours).", CupcakeDuration.speakable("Timer started (4h)."))
        assertEquals("Start step timer (1 hour 30 minutes 1 second)", CupcakeDuration.speakable("Start step timer (1h 30m 1s)"))
        assertEquals("You said 1 day 4 hours", CupcakeDuration.speakable("You said 1d 4h"))
        assertEquals(
            "Spin at 5000 rpm in 10 mM Tris, 2.5h, 5ms",
            CupcakeDuration.speakable("Spin at 5000 rpm in 10 mM Tris, 2.5h, 5ms")
        )
    }

    @Test
    fun fieldsResolveToSecondsAndBack() {
        val parts = CupcakeDurationParts(days = 1, hours = 2, minutes = 3, seconds = 4)
        assertEquals(93_784, parts.totalSeconds)
        assertEquals(parts, CupcakeDurationParts.fromTotalSeconds(93_784))
        assertEquals(5_400, CupcakeDurationParts(minutes = 90).totalSeconds)
        assertEquals(CupcakeDurationParts(hours = 1, minutes = 30), CupcakeDurationParts.fromTotalSeconds(5_400))
    }
}
