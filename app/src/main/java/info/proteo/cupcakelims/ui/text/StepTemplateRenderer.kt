package info.proteo.cupcakelims.ui.text

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import info.proteo.cupcakelims.protocol.data.StepReagentEntity
import java.util.Locale

object StepTemplateRenderer {
    private enum class TokenKind(
        val openMarker: String,
        val closeMarker: String,
        val background: Color,
        val foreground: Color
    ) {
        QUANTITY("\uE001", "\uE002", Color(0xFFCFE2FF), Color(0xFF052C65)),
        SCALED_QUANTITY("\uE003", "\uE004", Color(0xFFF8D7DA), Color(0xFF58151C)),
        NAME("\uE005", "\uE006", Color(0xFFCFF4FC), Color(0xFF055160)),
        UNIT("\uE007", "\uE008", Color(0xFFFFF3CD), Color(0xFF664D03)),
        MISSING("\uE009", "\uE00A", Color(0xFFE2E3E5), Color(0xFF41464B))
    }

    const val MISSING_REAGENT_LABEL = "Missing reagent"

    private val unresolvedToken = Regex(
        "%(?:[0-9]+|[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})\\.(?:scaled_quantity|quantity|name|unit)%",
        RegexOption.IGNORE_CASE
    )

    fun unresolvedTokenServerIds(stepDescription: String, reagents: List<StepReagentEntity>): List<Long> =
        Regex("%([0-9]+)\\.(?:scaled_quantity|quantity|name|unit)%", RegexOption.IGNORE_CASE)
            .findAll(substituteTokens(stepDescription, reagents, 1.0, withMarkers = false))
            .mapNotNull { it.groupValues[1].toLongOrNull() }
            .distinct()
            .toList()

    fun hasUnresolvedTokens(stepDescription: String, reagents: List<StepReagentEntity>): Boolean =
        unresolvedToken.containsMatchIn(substituteTokens(stepDescription, reagents, 1.0, withMarkers = false))

    fun formatQuantity(value: Double): String {
        val rounded = value.toLong()
        if (value == rounded.toDouble()) return rounded.toString()
        return String.format(Locale.US, "%.4f", value)
            .replace(Regex("0+$"), "")
            .replace(Regex("\\.$"), "")
    }

    fun renderPlainText(
        stepDescription: String,
        reagents: List<StepReagentEntity>,
        scalingFactor: Double = 1.0
    ): String {
        val substituted = markMissing(substituteTokens(stepDescription, reagents, scalingFactor, withMarkers = false), withMarkers = false)
        return htmlToPlainText(substituted).replace(Regex("\\s+([.,;:!?])"), "$1")
    }

    fun renderAnnotated(
        stepDescription: String,
        reagents: List<StepReagentEntity>,
        scalingFactor: Double = 1.0
    ): AnnotatedString {
        if (stepDescription.isBlank()) return AnnotatedString("")
        val substituted = markMissing(substituteTokens(stepDescription, reagents, scalingFactor, withMarkers = true), withMarkers = true)
        val parsed = htmlToAnnotatedString(substituted)
        val trimmed = trimTrailingWhitespace(parsed)
        return stripMarkersAndApplyStyles(trimmed)
    }

    private fun substituteTokens(
        stepDescription: String,
        reagents: List<StepReagentEntity>,
        scalingFactor: Double,
        withMarkers: Boolean
    ): String {
        if (reagents.isEmpty()) return stepDescription
        var result = stepDescription
        for (reagent in reagents) {
            val ids = buildList {
                reagent.serverId?.let { add(it.toString()) }
                add(reagent.clientId.lowercase())
            }
            val baseQty = formatQuantity(reagent.quantity)
            val scaledVal = if (reagent.scalable) {
                reagent.quantity * reagent.scalableFactor * scalingFactor
            } else {
                reagent.quantity
            }
            val scaledQty = formatQuantity(scaledVal)
            val name = reagent.reagentName.ifBlank { "Unknown" }
            val unit = reagent.reagentUnit

            for (id in ids) {
                result = result
                    .replace("%$id.quantity%", wrap(baseQty, TokenKind.QUANTITY, withMarkers), ignoreCase = true)
                    .replace("%$id.scaled_quantity%", wrap(scaledQty, TokenKind.SCALED_QUANTITY, withMarkers), ignoreCase = true)
                    .replace("%$id.name%", wrap(name, TokenKind.NAME, withMarkers), ignoreCase = true)
                    .replace("%$id.unit%", wrap(unit, TokenKind.UNIT, withMarkers), ignoreCase = true)
            }
        }
        return result
    }

    private fun markMissing(text: String, withMarkers: Boolean): String {
        val replacement = if (withMarkers) wrap(MISSING_REAGENT_LABEL, TokenKind.MISSING, true) else "[${MISSING_REAGENT_LABEL.lowercase()}]"
        return unresolvedToken.replace(text) { replacement }
    }

    private fun wrap(value: String, kind: TokenKind, withMarkers: Boolean): String =
        if (withMarkers) "${kind.openMarker}\u00A0$value\u00A0${kind.closeMarker}" else value

    private fun trimTrailingWhitespace(input: AnnotatedString): AnnotatedString {
        var end = input.length
        while (end > 0 && (input.text[end - 1] == '\n' || input.text[end - 1] == '\r' || input.text[end - 1] == ' ')) {
            end -= 1
        }
        return if (end == input.length) input else input.subSequence(0, end)
    }

    private fun stripMarkersAndApplyStyles(input: AnnotatedString): AnnotatedString {
        val openMap = TokenKind.entries.associateBy { it.openMarker[0] }
        val closeMap = TokenKind.entries.associateBy { it.closeMarker[0] }
        val text = input.text
        if (text.none { it in openMap || it in closeMap }) return input

        val indexMap = IntArray(text.length + 1)
        val cleanBuilder = StringBuilder(text.length)
        val tokenSpans = mutableListOf<Triple<Int, Int, TokenKind>>()
        var activeKind: TokenKind? = null
        var activeStart = 0

        for (i in text.indices) {
            indexMap[i] = cleanBuilder.length
            val ch = text[i]
            val opened = openMap[ch]
            val closed = closeMap[ch]
            when {
                opened != null -> {
                    activeKind = opened
                    activeStart = cleanBuilder.length
                }
                closed != null -> {
                    if (activeKind == closed && cleanBuilder.length > activeStart) {
                        tokenSpans.add(Triple(activeStart, cleanBuilder.length, closed))
                    }
                    activeKind = null
                }
                else -> cleanBuilder.append(ch)
            }
        }
        indexMap[text.length] = cleanBuilder.length

        return buildAnnotatedString {
            append(cleanBuilder.toString())
            for (range in input.spanStyles) {
                val mappedStart = indexMap[range.start.coerceIn(0, text.length)]
                val mappedEnd = indexMap[range.end.coerceIn(0, text.length)]
                if (mappedEnd > mappedStart) {
                    addStyle(range.item, mappedStart, mappedEnd)
                }
            }
            for ((start, end, kind) in tokenSpans) {
                addStyle(
                    SpanStyle(
                        background = kind.background,
                        color = kind.foreground,
                        fontWeight = FontWeight.SemiBold
                    ),
                    start,
                    end
                )
            }
        }
    }
}
