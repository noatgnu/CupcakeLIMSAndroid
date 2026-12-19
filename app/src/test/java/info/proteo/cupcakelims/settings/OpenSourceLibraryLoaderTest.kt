package info.proteo.cupcakelims.settings

import info.proteo.cupcakelims.settings.ui.OpenSourceLibraryLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OpenSourceLibraryLoaderTest {

    @Test
    fun parsesSortsAndDeduplicatesLibraries() {
        val catalog = OpenSourceLibraryLoader.parse(
            """
            {
              "libraries": [
                {"uniqueId": "b:zeta", "name": "zeta", "licenses": ["MIT"], "unknownField": 1},
                {"uniqueId": "a:alpha", "name": "Alpha", "artifactVersion": "1.0", "developers": [{"name": "Jane Doe"}, {"name": "Jane Doe"}], "licenses": ["Apache-2.0"]},
                {"uniqueId": "a:alpha", "name": "Alpha duplicate", "licenses": []},
                {"uniqueId": "c:beta", "name": "Beta", "organization": {"name": "Example Org"}, "developers": [{"name": "John Doe"}]}
              ],
              "licenses": {
                "MIT": {"name": "MIT License", "url": "https://spdx.org/licenses/MIT.html", "content": "MIT text"},
                "Apache-2.0": {"name": "Apache License 2.0"}
              }
            }
            """.trimIndent()
        )

        assertEquals(listOf("Alpha", "Beta", "zeta"), catalog.libraries.map { it.name })
        assertEquals("Jane Doe", catalog.libraries[0].author)
        assertEquals("Example Org", catalog.libraries[1].author)
        assertNull(catalog.libraries[2].author)
        assertEquals("MIT text", catalog.licenses["MIT"]?.content)
        assertNull(catalog.licenses["Apache-2.0"]?.content)
    }

    @Test
    fun reflowJoinsWrappedLinesAndKeepsParagraphs() {
        val text = "MIT License\n\nPermission is granted\n  to any person\nobtaining a copy.\n\n\nTHE SOFTWARE\nIS PROVIDED"
        assertEquals(
            "MIT License\n\nPermission is granted to any person obtaining a copy.\n\nTHE SOFTWARE IS PROVIDED",
            OpenSourceLibraryLoader.reflow(text)
        )
    }
}
