package info.proteo.cupcakelims.wear.shared

import java.util.Locale

data class CupcakeDurationParts(
    val days: Int = 0,
    val hours: Int = 0,
    val minutes: Int = 0,
    val seconds: Int = 0
) {
    val totalSeconds: Int
        get() = days.coerceAtLeast(0) * 86_400 +
            hours.coerceAtLeast(0) * 3_600 +
            minutes.coerceAtLeast(0) * 60 +
            seconds.coerceAtLeast(0)

    companion object {
        fun fromTotalSeconds(totalSeconds: Int): CupcakeDurationParts {
            var remaining = totalSeconds.coerceAtLeast(0)
            val days = remaining / 86_400
            remaining -= days * 86_400
            val hours = remaining / 3_600
            remaining -= hours * 3_600
            val minutes = remaining / 60
            return CupcakeDurationParts(days, hours, minutes, remaining - minutes * 60)
        }
    }
}

object CupcakeDuration {
    fun compact(totalSeconds: Int): String {
        val parts = CupcakeDurationParts.fromTotalSeconds(totalSeconds)
        val pieces = mutableListOf<String>()
        if (parts.days > 0) pieces += "${parts.days}d"
        if (parts.hours > 0) pieces += "${parts.hours}h"
        if (parts.minutes > 0) pieces += "${parts.minutes}m"
        if (parts.seconds > 0 || pieces.isEmpty()) pieces += "${parts.seconds}s"
        return pieces.joinToString(" ")
    }

    fun spoken(totalSeconds: Int): String {
        val parts = CupcakeDurationParts.fromTotalSeconds(totalSeconds)
        val pieces = mutableListOf<String>()
        fun add(value: Int, unit: String) {
            if (value > 0) pieces += "$value $unit${if (value == 1) "" else "s"}"
        }
        add(parts.days, "day")
        add(parts.hours, "hour")
        add(parts.minutes, "minute")
        add(parts.seconds, "second")
        return if (pieces.isEmpty()) "0 seconds" else pieces.joinToString(" ")
    }

    private val shortDuration = Regex("""(?<![\w.])(\d+)([dhms])(?!\w)""")
    private val unitWords = mapOf("d" to "day", "h" to "hour", "m" to "minute", "s" to "second")

    fun speakable(text: String): String = shortDuration.replace(text) { match ->
        val value = match.groupValues[1].toIntOrNull() ?: return@replace match.value
        val unit = unitWords[match.groupValues[2]] ?: return@replace match.value
        "$value $unit${if (value == 1) "" else "s"}"
    }

    fun clock(totalSeconds: Int): String {
        val clamped = totalSeconds.coerceAtLeast(0)
        val hours = clamped / 3_600
        val minutes = (clamped % 3_600) / 60
        val seconds = clamped % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }
}
