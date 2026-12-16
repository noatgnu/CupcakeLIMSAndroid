package info.proteo.cupcakelims.data.backup

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PortableFormatFixtureTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val assets = instrumentation.context.assets

    @Test
    fun readsEveryVersionsFixturesAndRejectsBrokenOnes() = runBlocking {
        val problems = mutableListOf<String>()
        val restoredVersions = mutableSetOf<String>()
        val majors = assets.list("").orEmpty().filter { it.matches(Regex("v[0-9]+")) }.sortedBy { it.drop(1).toInt() }
        assertTrue("No fixtures found. Run: git submodule update --init cupcake-portable-format", majors.isNotEmpty())
        for (major in majors) {
            val catalog = readJson("$major/manifest.json")
            for (entry in catalog.getValue("positive").jsonArray.map { it.jsonObject }) {
                val notebook = entry.string("kind") == "notebook"
                runCatching { if (notebook) restorePositive(major, entry) else readCodecPositive(major, entry) }
                    .onSuccess { problems += it; if (notebook) restoredVersions += entry.string("introducedIn")!! }
                    .onFailure { problems += "${entry.string("id")}: failed with $it" }
            }
            for (entry in catalog.getValue("negative").jsonArray.map { it.jsonObject }) {
                problems += if (entry.string("kind") == "notebook") rejectNegative(major, entry) else rejectCodecNegative(major, entry)
            }
        }
        val frozenVersions = readJson("frozen.json").getValue("versions").jsonObject.keys
        if (restoredVersions != frozenVersions) problems += "Restored notebooks from $restoredVersions, expected $frozenVersions"
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    private suspend fun restorePositive(major: String, entry: JsonObject): List<String> {
        val id = entry.string("id")!!
        val expected = readJson("$major/${entry.string("expectedFile")}")
        val work = File(context.cacheDir, "format-fixture-${UUID.randomUUID()}").apply { mkdirs() }
        val storage = PendingAnnotationFileStorage(context)
        var contextKey: String? = null
        try {
            val restored = NotebookBackupRestore.restore(context, copyAsset("$major/${entry.string("file")}", work), entry.string("passphrase")!!, work, id)
            contextKey = PendingAnnotationFileStorage.contextKey(restored.metadata.summary.storageKey)
            val problems = mutableListOf<String>()
            val meta = restored.metadata
            if (meta.sourcePlatform.name.lowercase() != expected.string("platform")) problems += "$id: platform ${meta.sourcePlatform}"
            val expectedCounts = expected.getValue("recordCounts").jsonObject.mapValues { it.value.jsonPrimitive.int }
            val wanted = expectedCounts.filter { it.value > 0 }
            val actual = meta.recordCounts.filter { it.value > 0 }
            for (key in (wanted.keys + actual.keys).sorted()) {
                if (wanted[key] != actual[key]) problems += "$id: $key restored ${actual[key] ?: 0}, expected ${wanted[key] ?: 0}"
            }
            val excluded = expected.getValue("excludedAttachments").jsonArray.map { it.jsonPrimitive.content }.toSet()
            if (meta.excludedAttachmentIds.toSet() != excluded) problems += "$id: excluded attachments ${meta.excludedAttachmentIds}"
            val stored = PendingAnnotationFileStorage.directory(context, contextKey).listFiles().orEmpty()
            for ((attachmentId, sha) in expected.getValue("attachmentsSha256").jsonObject) {
                val file = stored.firstOrNull { it.name.lowercase().startsWith(attachmentId.lowercase()) }
                if (file == null) {
                    problems += "$id: attachment $attachmentId not restored"
                } else if (sha256(file.readBytes()) != sha.jsonPrimitive.content) {
                    problems += "$id: attachment $attachmentId content differs"
                }
            }
            return problems
        } finally {
            contextKey?.let(storage::removeContext)
            work.deleteRecursively()
        }
    }

    private suspend fun rejectNegative(major: String, entry: JsonObject): List<String> {
        val id = entry.string("id")!!
        val work = File(context.cacheDir, "format-fixture-${UUID.randomUUID()}").apply { mkdirs() }
        val storage = PendingAnnotationFileStorage(context)
        try {
            val restored = NotebookBackupRestore.restore(context, copyAsset("$major/${entry.string("file")}", work), entry.string("passphrase")!!, work, id)
            storage.removeContext(PendingAnnotationFileStorage.contextKey(restored.metadata.summary.storageKey))
            return listOf("$id: was accepted but should fail with ${entry.string("expectedError")}")
        } catch (error: NotebookBackupRestore.RestoreException) {
            val name = error.failure.name.replaceFirstChar { it.lowercase() }
            return if (name == entry.string("expectedError")) emptyList() else listOf("$id: failed with $name, expected ${entry.string("expectedError")}")
        } finally {
            work.deleteRecursively()
        }
    }

    private fun readCodecPositive(major: String, entry: JsonObject): List<String> {
        val id = entry.string("id")!!
        val work = File(context.cacheDir, "format-fixture-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val file = copyAsset("$major/${entry.string("file")}", work)
            return when (entry.string("kind")) {
                "envelope" -> {
                    val plaintext = File(work, "plaintext")
                    NotebookBackupEnvelope.decrypt(file, plaintext, entry.string("passphrase")!!, 1L shl 26)
                    if (plaintext.readText() == entry.string("expectedPlaintextUtf8")) emptyList() else listOf("$id: plaintext differs")
                }
                "payload", "encrypted-payload" -> {
                    val payload = if (entry.string("kind") == "payload") file else File(work, "payload").also {
                        NotebookBackupEnvelope.decrypt(file, it, entry.string("passphrase")!!, 1L shl 26)
                    }
                    val manifest = NotebookBackupPayload.extract(payload, File(work, "extracted"), 1L shl 26)
                    val paths = entry.getValue("expectedEntryPaths").jsonArray.map { it.jsonPrimitive.content }
                    listOfNotNull(
                        "$id: platform ${manifest.metadata.platform}".takeIf { manifest.metadata.platform.name.lowercase() != entry.string("expectedPlatform") },
                        "$id: entries ${manifest.entries.map { it.path }}".takeIf { manifest.entries.map { it.path } != paths }
                    )
                }
                else -> listOf("$id: unknown kind ${entry.string("kind")}")
            }
        } finally {
            work.deleteRecursively()
        }
    }

    private fun rejectCodecNegative(major: String, entry: JsonObject): List<String> {
        val id = entry.string("id")!!
        val expected = entry.string("expectedError")
        val work = File(context.cacheDir, "format-fixture-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val file = copyAsset("$major/${entry.string("file")}", work)
            val failure = try {
                when (entry.string("kind")) {
                    "envelope" -> NotebookBackupEnvelope.decrypt(file, File(work, "plaintext"), entry.string("passphrase")!!, 1L shl 26)
                    "payload" -> NotebookBackupPayload.extract(file, File(work, "extracted"), 1L shl 26)
                    else -> return listOf("$id: unknown kind ${entry.string("kind")}")
                }
                null
            } catch (error: NotebookBackupEnvelope.EnvelopeException) {
                error.failure.name
            } catch (error: NotebookBackupPayload.PayloadException) {
                error.failure.name
            }?.replaceFirstChar { it.lowercase() }
            return if (failure == expected) emptyList() else listOf("$id: got ${failure ?: "accepted"}, expected $expected")
        } finally {
            work.deleteRecursively()
        }
    }

    private fun copyAsset(path: String, directory: File): File {
        val target = File(directory, path.substringAfterLast('/'))
        assets.open(path).use { input -> target.outputStream().use { input.copyTo(it) } }
        return target
    }

    private fun readJson(path: String): JsonObject = Json.parseToJsonElement(assets.open(path).bufferedReader().use { it.readText() }).jsonObject

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun JsonObject.string(key: String): String? = this[key]?.jsonPrimitive?.content
}
