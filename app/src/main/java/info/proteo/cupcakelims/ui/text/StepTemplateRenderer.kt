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
        UNIT("\uE007", "\uE008", Color(0xFFFFF3CD), Color(0xFF664D03))
    }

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
        val substituted = substituteTokens(stepDescription, reagents, scalingFactor, withMarkers = false)
        return htmlToPlainText(substituted).replace(Regex("\\s+([.,;:!?])"), "$1")
    }

    fun renderAnnotated(
        stepDescription: String,
        reagents: List<StepReagentEntity>,
        scalingFactor: Double = 1.0
    ): AnnotatedString {
        if (stepDescription.isBlank()) return AnnotatedString("")
        val substituted = substituteTokens(stepDescription, reagents, scalingFactor, withMarkers = true)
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
            val id = reagent.serverId ?: continue
            val baseQty = formatQuantity(reagent.quantity)
            val scaledVal = if (reagent.scalable) {
                reagent.quantity * reagent.scalableFactor * scalingFactor
            } else {
                reagent.quantity
            }
            val scaledQty = formatQuantity(scaledVal)
            val name = reagent.reagentName.ifBlank { "Unknown" }
            val unit = reagent.reagentUnit

            result = result
                .replace("%$id.quantity%", wrap(baseQty, TokenKind.QUANTITY, withMarkers))
                .replace("%$id.scaled_quantity%", wrap(scaledQty, TokenKind.SCALED_QUANTITY, withMarkers))
                .replace("%$id.name%", wrap(name, TokenKind.NAME, withMarkers))
                .replace("%$id.unit%", wrap(unit, TokenKind.UNIT, withMarkers))
        }
        return result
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
