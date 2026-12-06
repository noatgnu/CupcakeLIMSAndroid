package info.proteo.cupcakelims.session.data

import info.proteo.cupcakelims.transcription.data.TranscriptionSegment
import java.util.Locale
import java.util.UUID

data class WebVTTCue(
    val id: String = UUID.randomUUID().toString(),
    val start: Double,
    val end: Double,
    val text: String
)

object WebVTTFormatter {

    private val sentenceEndings = setOf('.', '?', '!')
    private const val MAX_CUE_DURATION = 6.0

    fun format(segments: List<TranscriptionSegment>): String {
        if (segments.isEmpty()) return "WEBVTT\n"

        val cues = mutableListOf<WebVTTCue>()
        val cueWords = mutableListOf<TranscriptionSegment>()

        fun flush() {
            val first = cueWords.firstOrNull() ?: return
            val last = cueWords.last()
            cues.add(
                WebVTTCue(
                    start = first.timestamp,
                    end = last.timestamp + last.duration,
                    text = cueWords.joinToString(" ") { it.text }
                )
            )
            cueWords.clear()
        }

        for (segment in segments) {
            cueWords.add(segment)
            val cueStart = cueWords.first().timestamp
            val cueEnd = segment.timestamp + segment.duration
            val endsSentence = segment.text.lastOrNull()?.let { it in sentenceEndings } ?: false
            if (endsSentence || (cueEnd - cueStart) >= MAX_CUE_DURATION) {
                flush()
            }
        }
        flush()

        return serialize(cues)
    }

    fun formatSingleCue(text: String, duration: Double): String =
        serialize(listOf(WebVTTCue(start = 0.0, end = duration, text = text)))

    fun extractPlainText(vtt: String): String =
        vtt.split("\n")
            .filter { it.isNotEmpty() && it != "WEBVTT" && !it.contains("-->") }
            .joinToString(" ")

    fun parse(vtt: String): List<WebVTTCue> {
        val lines = vtt.replace("\r\n", "\n").split("\n")
        val cues = mutableListOf<WebVTTCue>()
        var index = 0

        while (index < lines.size) {
            val line = lines[index].trim()
            if (line.isEmpty() || line == "WEBVTT" || line.startsWith("WEBVTT ") || line.startsWith("NOTE")) {
                index += 1
                continue
            }
            if (!line.contains("-->")) {
                index += 1
                continue
            }
            val timestamps = parseTimestampLine(line)
            if (timestamps == null) {
                index += 1
                continue
            }
            val (start, end) = timestamps
            index += 1
            val textLines = mutableListOf<String>()
            while (index < lines.size && lines[index].trim().isNotEmpty()) {
                textLines.add(lines[index])
                index += 1
            }
            val text = textLines.joinToString("\n").trim()
            if (text.isNotEmpty()) {
                cues.add(WebVTTCue(start = start, end = end, text = text))
            }
        }
        return cues
    }

    fun serialize(cues: List<WebVTTCue>): String {
        val builder = StringBuilder("WEBVTT\n\n")
        for (cue in cues) {
            builder.append(timestamp(cue.start)).append(" --> ").append(timestamp(cue.end)).append("\n")
            builder.append(cue.text).append("\n\n")
        }
        return builder.toString()
    }

    private fun parseTimestampLine(line: String): Pair<Double, Double>? {
        val parts = line.split("-->")
        if (parts.size != 2) return null
        val startText = parts[0].trim()
        val endText = parts[1].trim().split(Regex("\\s+")).firstOrNull() ?: ""
        val start = parseTimestamp(startText) ?: return null
        val end = parseTimestamp(endText) ?: return null
        return start to end
    }

    private fun parseTimestamp(text: String): Double? {
        val components = text.split(":")
        if (components.size != 2 && components.size != 3) return null
        val seconds = components.last().toDoubleOrNull() ?: return null
        val minutes = components[components.size - 2].toDoubleOrNull() ?: return null
        val hours = if (components.size == 3) components[0].toDoubleOrNull() ?: return null else 0.0
        return hours * 3600 + minutes * 60 + seconds
    }

    private fun timestamp(seconds: Double): String {
        val hours = (seconds / 3600).toInt()
        val minutes = ((seconds % 3600) / 60).toInt()
        val secs = seconds % 60
        return String.format(Locale.US, "%02d:%02d:%06.3f", hours, minutes, secs)
    }
}
