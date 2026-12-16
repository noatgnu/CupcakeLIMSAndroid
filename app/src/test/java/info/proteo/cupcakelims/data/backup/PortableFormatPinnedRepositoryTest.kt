package info.proteo.cupcakelims.data.backup

import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PortableFormatPinnedRepositoryTest {
    private val repository = File("../cupcake-portable-format")
    private val root = File(repository, "fixtures")

    @Test
    fun pinnedFormatRepositoryIsCompleteAndUnchanged() {
        val frozen = Json.parseToJsonElement(File(root, "frozen.json").readText()).jsonObject.getValue("versions").jsonObject
        val pinVersion = File(repository, "VERSION").readText().trim()
        val catalogs = root.listFiles().orEmpty().filter { it.isDirectory && it.name.matches(Regex("v[0-9]+")) }
            .map { Json.parseToJsonElement(File(it, "manifest.json").readText()).jsonObject }
        assertTrue(catalogs.isNotEmpty())
        for ((version, files) in frozen) {
            assertTrue("$version is newer than the pinned $pinVersion", compareVersions(version, pinVersion) <= 0)
            for ((relativePath, sha) in files.jsonObject) {
                val digest = MessageDigest.getInstance("SHA-256").digest(File(root, relativePath).readBytes())
                assertEquals("$relativePath differs from contract $version", sha.jsonPrimitive.content, digest.joinToString("") { "%02x".format(it) })
            }
        }
        val notebookVersions = catalogs.flatMap { it.getValue("positive").jsonArray }.map { it.jsonObject }
            .filter { it["kind"]?.jsonPrimitive?.content == "notebook" }
            .map { it.getValue("introducedIn").jsonPrimitive.content }
            .toSet()
        assertEquals(frozen.keys, notebookVersions)
    }

    private fun compareVersions(a: String, b: String): Int {
        val pa = a.split(".").map(String::toInt)
        val pb = b.split(".").map(String::toInt)
        return pa.zip(pb).map { (x, y) -> x.compareTo(y) }.firstOrNull { it != 0 } ?: 0
    }
}
