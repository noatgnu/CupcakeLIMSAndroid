package info.proteo.cupcakelims.bench.data

import kotlin.math.abs
import kotlin.math.roundToInt

object BenchUnitConverter {
    private enum class Dimension { VOLUME, MASS, COUNT }

    private val scales: Map<String, Pair<Dimension, Int>> = mapOf(
        "nL" to (Dimension.VOLUME to -9), "µL" to (Dimension.VOLUME to -6), "mL" to (Dimension.VOLUME to -3), "L" to (Dimension.VOLUME to 0),
        "ng" to (Dimension.MASS to -9), "µg" to (Dimension.MASS to -6), "mg" to (Dimension.MASS to -3), "g" to (Dimension.MASS to 0), "kg" to (Dimension.MASS to 3),
        "U" to (Dimension.COUNT to 0)
    )

    fun canonicalUnit(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed in scales) return trimmed
        return BenchCommandParser.normalizeUnit(trimmed)
    }

    fun convert(quantity: Double, from: String, to: String): Double? {
        val sourceText = from.trim().lowercase()
        if (sourceText.isNotEmpty() && sourceText == to.trim().lowercase()) return quantity
        val source = canonicalUnit(from) ?: return null
        val target = canonicalUnit(to) ?: return null
        if (source == target) return quantity
        val (sourceDimension, sourceExponent) = scales[source] ?: return null
        val (targetDimension, targetExponent) = scales[target] ?: return null
        if (sourceDimension != targetDimension) return null
        val difference = sourceExponent - targetExponent
        var factor = 1.0
        repeat(abs(difference)) { factor *= 10 }
        return if (difference >= 0) quantity * factor else quantity / factor
    }
}

object BenchNarrationGuards {
    data class TimerMention(val action: String, val negated: Boolean, val durationSeconds: Int?)

    private val negationRegex = Regex(
        """\b(?:don't|dont|do not|didn't|didnt|did not|doesn't|does not|not|never|no need to|without|won't|wont|will not|shouldn't|should not|hold off(?: on)?|skip(?:ped|ping)?|avoid)\b"""
    )
    private val restockRegex = Regex(
        """\b(?:restock(?:ed|ing)?|replenish(?:ed|ing)?|refill(?:ed|ing)?|top(?:ped)? up|received|new (?:bottle|lot|batch|stock)|add(?:ed)? (?:it |them )?(?:back )?to (?:the )?(?:stock|inventory))\b"""
    )
    private val timerContextRegex = Regex("""\b(?:timer|countdown|incubat\w*)\b""")
    private val durationRegex = Regex("""\b(\d+(?:\.\d+)?|[a-z]+(?:-[a-z]+)?)\s*-?\s*(hours?|hrs?|hr|minutes?|mins?|min|seconds?|secs?|sec)\b""")
    private val actionRegexes: List<Pair<String, Regex>> = listOf(
        "stop" to Regex("""\b(?:stop(?:ping|ped)?|paus(?:e|ing|ed)|halt(?:ing|ed)?)\b"""),
        "reset" to Regex("""\b(?:reset(?:ting)?|restart(?:ing|ed)?)\b"""),
        "start" to Regex("""\b(?:start(?:ing|ed)?|begin(?:ning)?|began|resum(?:e|ing|ed)|run(?:ning)?|incubat(?:e|ing|ed))\b""")
    )

    fun normalized(text: String): String = text.replace('’', '\'').lowercase()

    fun isExplicitRestock(transcript: String): Boolean = restockRegex.containsMatchIn(normalized(transcript))

    fun isNegated(clause: String): Boolean = negationRegex.containsMatchIn(normalized(clause))

    fun timerMention(clause: String): TimerMention? {
        val lower = normalized(clause)
        val duration = durationSeconds(lower)
        if (!timerContextRegex.containsMatchIn(lower) && duration == null) return null
        val best = actionRegexes
            .mapNotNull { (action, regex) -> regex.find(lower)?.let { action to it.range.first } }
            .minByOrNull { it.second } ?: return null
        val negationAt = negationRegex.find(lower)?.range?.first
        val negated = negationAt != null && negationAt < best.second
        return TimerMention(best.first, negated, if (best.first == "start") duration else null)
    }

    fun durationSeconds(text: String): Int? {
        val lower = normalized(text)
        for (match in durationRegex.findAll(lower)) {
            val token = match.groupValues[1]
            val value = if (token == "a" || token == "an") 1.0 else BenchCommandParser.parseNumberToken(token)
            if (value == null || value <= 0.0) continue
            val unit = match.groupValues[2]
            val multiplier = when {
                unit.startsWith("h") -> 3600.0
                unit.startsWith("m") -> 60.0
                else -> 1.0
            }
            return (value * multiplier).roundToInt()
        }
        return null
    }

    fun timerMentions(transcript: String): List<TimerMention> =
        BenchSLMNarrationExtractor.clauses(transcript).mapNotNull { timerMention(it) }

    fun apply(proposal: BenchSLMToolProposal, transcript: String): BenchSLMToolProposal {
        val restock = isExplicitRestock(transcript)
        val reagentActions = proposal.reagentActions.map { call ->
            if (call.actionType == "add" && !restock) call.copy(actionType = "reserve") else call
        }
        val mentions = timerMentions(transcript)
        val affirmed = mentions.filter { !it.negated }.map { it.action }.toSet()
        val negated = mentions.filter { it.negated }.map { it.action }.toSet()
        val spokenStartDuration = mentions.firstOrNull { it.action == "start" && !it.negated && it.durationSeconds != null }?.durationSeconds
        val timers = proposal.timers.mapNotNull { call ->
            when {
                call.action in negated && call.action !in affirmed -> null
                call.action == "start" -> call.copy(durationSeconds = call.durationSeconds ?: spokenStartDuration)
                else -> call
            }
        }
        return proposal.copy(reagentActions = reagentActions, timers = timers)
    }
}
