package info.proteo.cupcakelims.ui

import info.proteo.cupcakelims.ui.text.htmlToPlainText
import info.proteo.cupcakelims.ui.text.looksLikeHtml
import info.proteo.cupcakelims.ui.text.sanitizeHtml
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlTextTest {

    @Test
    fun `plain text is returned untouched`() {
        assertEquals("Add 5 mL of buffer", htmlToPlainText("Add 5 mL of buffer"))
        assertFalse(looksLikeHtml("Add 5 mL of buffer"))
    }

    @Test
    fun `a full protocols io document reduces to its readable body`() {
        val html = """
            <!DOCTYPE html PUBLIC "-//W3C//DTD HTML 4.01//EN" "http://www.w3.org/TR/html4/strict.dtd">
            <html>
            <head>
            <meta http-equiv="Content-Type" content="text/html; charset=UTF-8">
            <style type="text/css">p { margin: 0; }</style>
            </head>
            <body><p>Incubate at <b>37&#176;C</b> for 30 minutes.</p></body>
            </html>
        """.trimIndent()

        val text = htmlToPlainText(html)

        assertFalse(text.contains("DOCTYPE"))
        assertFalse(text.contains("<"))
        assertFalse(text.contains("margin"))
        assertFalse(text.contains("Content-Type"))
        assertTrue(text.contains("Incubate at"))
        assertTrue(text.contains("for 30 minutes."))
    }

    @Test
    fun `script and style contents are dropped rather than read out`() {
        val html = "<div><script>var x = 1;</script><style>.a{color:red}</style>Real text</div>"
        val text = htmlToPlainText(html)
        assertEquals("Real text", text)
    }

    @Test
    fun `common entities are decoded`() {
        assertEquals(
            "Tris & HCl <buffer> \"stock\" it's",
            htmlToPlainText("<p>Tris &amp; HCl &lt;buffer&gt; &quot;stock&quot; it&#39;s</p>")
        )
    }

    @Test
    fun `nbsp becomes a space and runs of whitespace collapse`() {
        assertEquals("Mix well then spin", htmlToPlainText("<p>Mix&nbsp;well\n\n   then    spin</p>"))
    }

    @Test
    fun `tags are replaced by a separator so words do not run together`() {
        assertEquals("First Second", htmlToPlainText("<p>First</p><p>Second</p>"))
    }

    @Test
    fun `a style block inside the body is stripped, not read out as css`() {
        val html = "<html><body><style type=\"text/css\">p.p1 {margin: 0.0px; color: #000000}</style>" +
            "<p class=\"p1\">Mix reagents</p></body></html>"
        val text = htmlToPlainText(html)
        assertFalse(text.contains("margin"))
        assertFalse(text.contains("#000000"))
        assertEquals("Mix reagents", text)
    }

    @Test
    fun `numeric entities are decoded in both decimal and hex`() {
        assertEquals("A B", htmlToPlainText("<p>A&#10;B</p>"))
        assertEquals("37°C", htmlToPlainText("<p>37&#176;C</p>"))
        assertEquals("37°C", htmlToPlainText("<p>37&#xB0;C</p>"))
    }

    @Test
    fun `sanitize decodes ordinary numeric entities so the rich renderer never shows them`() {
        val cleaned = sanitizeHtml("<p>Mix reagents&#10;at 37&#176;C</p>")
        assertFalse(cleaned.contains("&#10;"))
        assertFalse(cleaned.contains("&#176;"))
        assertTrue(cleaned.contains("°C"))
    }

    @Test
    fun `sanitize leaves structural entities escaped so they are not parsed as tags`() {
        val cleaned = sanitizeHtml("<p>use &#60;buffer&#62; and &#38; sign</p>")
        assertTrue(cleaned.contains("&#60;"))
        assertTrue(cleaned.contains("&#62;"))
        assertTrue(cleaned.contains("&#38;"))
    }

    @Test
    fun `html comments are dropped`() {
        assertEquals("Visible", htmlToPlainText("<p><!-- hidden note -->Visible</p>"))
    }

    @Test
    fun `sanitize keeps the formatting tags the rich renderer needs`() {
        val cleaned = sanitizeHtml("<html><head><title>x</title></head><body><b>Bold</b></body></html>")
        assertTrue(cleaned.contains("<b>"))
        assertFalse(cleaned.contains("<title>"))
    }

    @Test
    fun `an html looking string without tags is still detected by the guard`() {
        assertTrue(looksLikeHtml("<p>hi</p>"))
        assertFalse(looksLikeHtml("no markup here"))
    }
}
