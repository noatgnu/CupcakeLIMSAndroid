package info.proteo.cupcakelims.ui.text

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextOverflow
import info.proteo.cupcakelims.ui.theme.LocalReadingComfort

private val TAG_PATTERN = Regex("<[^>]+>")

private val ENTITIES = listOf(
    "&nbsp;" to " ",
    "&amp;" to "&",
    "&lt;" to "<",
    "&gt;" to ">",
    "&quot;" to "\"",
    "&#39;" to "'"
)

private val NUMERIC_ENTITY = Regex("&#(x?)([0-9a-fA-F]+);")

fun looksLikeHtml(text: String): Boolean = text.contains('<')

private val STRUCTURAL_CODES = setOf('<'.code, '>'.code, '&'.code, '"'.code, '\''.code)

private fun decodeNonStructuralNumericEntities(text: String): String =
    NUMERIC_ENTITY.replace(text) { match ->
        val radix = if (match.groupValues[1].isEmpty()) 10 else 16
        val code = match.groupValues[2].toIntOrNull(radix)
        when {
            code == null || code !in 1..0x10FFFF -> match.value
            code in STRUCTURAL_CODES -> match.value
            else -> String(Character.toChars(code))
        }
    }

fun sanitizeHtml(html: String): String = decodeNonStructuralNumericEntities(
    html
        .replace(Regex("(?is)<(script|style)\\b[^>]*>.*?</\\1\\s*>"), " ")
        .replace(Regex("(?is)<!DOCTYPE[^>]*>"), " ")
        .replace(Regex("(?is)<head\\b[^>]*>.*?</head\\s*>"), " ")
        .replace(Regex("(?is)<!--.*?-->"), " ")
)

private fun decodeEntities(text: String): String {
    var out = text
    ENTITIES.forEach { (entity, replacement) -> out = out.replace(entity, replacement) }
    return NUMERIC_ENTITY.replace(out) { match ->
        val radix = if (match.groupValues[1].isEmpty()) 10 else 16
        val code = match.groupValues[2].toIntOrNull(radix)
        if (code == null || code !in 1..0x10FFFF) " " else String(Character.toChars(code))
    }
}

fun htmlToPlainText(html: String): String {
    if (!looksLikeHtml(html)) return decodeEntities(html).trim()
    val stripped = TAG_PATTERN.replace(sanitizeHtml(html), " ")
    return decodeEntities(stripped).replace(Regex("\\s+"), " ").trim()
}

fun htmlToAnnotatedString(html: String): AnnotatedString {
    if (!looksLikeHtml(html)) return AnnotatedString(html)
    val fallback = htmlToPlainText(html)
    val rich = runCatching { AnnotatedString.fromHtml(sanitizeHtml(html)) }.getOrNull()
    return if (rich == null || rich.text.isBlank()) AnnotatedString(fallback) else rich
}

@Composable
fun HtmlText(
    html: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip
) {
    val annotated = remember(html) { htmlToAnnotatedString(html) }
    val resolvedStyle = LocalReadingComfort.current.applyToProtocolStyle(style)
    Text(
        text = annotated,
        modifier = modifier,
        style = resolvedStyle,
        maxLines = maxLines,
        overflow = overflow
    )
}
