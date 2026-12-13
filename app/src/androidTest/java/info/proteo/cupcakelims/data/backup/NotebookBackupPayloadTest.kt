package info.proteo.cupcakelims.data.backup

import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import info.proteo.cupcakelims.data.backup.NotebookBackupPayload.Failure
import info.proteo.cupcakelims.data.backup.NotebookBackupPayload.PayloadException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import org.json.JSONObject
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class NotebookBackupPayloadTest {
    @Test
    fun opensPayloadWrittenBySwift() = withDirectory { root ->
        val input = root.resolve("payload").apply { writeBytes(Base64.decode(appleFixture, Base64.DEFAULT)) }
        val output = root.resolve("restored")
        val manifest = NotebookBackupPayload.extract(input, output, 75)
        assertEquals(1, manifest.recordSchemaVersion)
        assertEquals(NotebookBackupPayload.Platform.Apple, manifest.metadata.platform)
        assertEquals(listOf(71L, 4L), manifest.entries.map { it.byteCount })
        verifyFiles(output)
    }

    @Test
    fun packagesRecordsAndAttachmentsThroughTheEncryptedEnvelope() = withDirectory { root ->
        val input = root.resolve("records").apply { writeText(record) }
        val attachment = root.resolve("photo").apply { writeBytes(photo) }
        val packed = root.resolve("payload")
        val encrypted = root.resolve("notebook.cupcakebackup")
        val decoded = root.resolve("decoded")
        val output = root.resolve("restored")
        val metadata = NotebookBackupPayload.Metadata(
            NotebookBackupPayload.Platform.Android, "fixture", "25", listOf("00000000-0000-0000-0000-000000000003")
        )
        NotebookBackupPayload.write(metadata, listOf(
            NotebookBackupPayload.Source(NotebookBackupPayload.EntryKind.Records, "sessions", input),
            NotebookBackupPayload.Source(NotebookBackupPayload.EntryKind.Attachment, attachmentId, attachment)
        ), packed)
        NotebookBackupEnvelope.encrypt(packed, encrypted, "test passphrase")
        NotebookBackupEnvelope.decrypt(encrypted, decoded, "test passphrase", 4096)
        val manifest = NotebookBackupPayload.extract(decoded, output, 75)
        assertEquals(metadata, manifest.metadata)
        verifyFiles(output)
    }

    @Test
    fun rejectsInvalidPathsHashesSizesAndIncompletePayloads() = withDirectory { root ->
        val source = root.resolve("payload")
        val output = root.resolve("restored")
        val baseline = Base64.decode(appleFixture, Base64.DEFAULT)
        fun reject(data: ByteArray, failure: Failure, limit: Long = 75) {
            source.writeBytes(data)
            val error = assertThrows(PayloadException::class.java) { NotebookBackupPayload.extract(source, output, limit) }
            assertEquals(failure, error.failure)
            assertFalse(output.exists())
            assertEquals(listOf("payload"), root.list().orEmpty().toList())
        }
        reject(baseline, Failure.SizeLimitExceeded, 74)
        reject(baseline.copyOf(baseline.size - 1), Failure.InvalidContents)
        reject(baseline + byteArrayOf(0), Failure.InvalidContents)
        reject(baseline.copyOf().apply { this[lastIndex] = 0 }, Failure.InvalidContents)
        reject(baseline.copyOf().apply { byteArrayOf(0, 0x10, 0, 1).copyInto(this, 8) }, Failure.SizeLimitExceeded)
        val name = baseline.toString(Charsets.UTF_8).indexOf("sessions")
        assertTrue(name >= 0)
        reject(baseline.copyOf().apply { "../abcde".encodeToByteArray().copyInto(this, name) }, Failure.InvalidManifest)
    }

    @Test
    fun rejectsUnversionedAndNewerRecordSchemasBeforeExtraction() = withDirectory { root ->
        val input = root.resolve("payload")
        val destination = root.resolve("restored")
        val bytes = Base64.decode(appleFixture, Base64.DEFAULT)
        val length = ByteBuffer.wrap(bytes, 8, 4).int
        val manifest = JSONObject(bytes.copyOfRange(12, 12 + length).decodeToString())

        fun write() {
            val json = manifest.toString().encodeToByteArray()
            input.writeBytes(bytes.copyOf(8) + ByteBuffer.allocate(4).putInt(json.size).array() +
                json + bytes.copyOfRange(12 + length, bytes.size))
        }

        manifest.put("schemaVersion", 25)
        manifest.remove("recordSchemaVersion")
        write()
        val unversioned = assertThrows(PayloadException::class.java) {
            NotebookBackupPayload.extract(input, destination, 75)
        }
        assertEquals(Failure.InvalidManifest, unversioned.failure)
        manifest.put("recordSchemaVersion", 2)
        write()
        val unsupported = assertThrows(PayloadException::class.java) {
            NotebookBackupPayload.extract(input, destination, 75)
        }
        assertEquals(Failure.UnsupportedRecordSchema, unsupported.failure)
        assertEquals(2, unsupported.recordSchemaVersion)
        assertEquals(listOf("payload"), root.list().orEmpty().toList())
    }

    private fun verifyFiles(output: File) {
        assertEquals(record, output.resolve("records/sessions.ndjson").readText())
        assertArrayEquals(photo, output.resolve("attachments/$attachmentId.bin").readBytes())
    }

    private fun withDirectory(test: (File) -> Unit) {
        val root = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
            .resolve("backup-payload-${UUID.randomUUID()}")
        assertTrue(root.mkdir())
        try {
            test(root)
        } finally {
            root.deleteRecursively()
        }
    }

    private companion object {
        const val attachmentId = "00000000-0000-0000-0000-000000000002"
        const val record = "{\"id\":\"00000000-0000-0000-0000-000000000001\",\"name\":\"Offline session\"}\n"
        val photo = byteArrayOf(1, 3, 5, 7)
        const val appleFixture = "Q1VQUEFZMDEAAAHDeyJlbnRyaWVzIjpbeyJieXRlQ291bnQiOjcxLCJpZGVudGlmaWVyIjoic2Vzc2lvbnMiLCJraW5kIjoicmVjb3JkcyIsInNoYTI1NiI6IjBhZWU0MzE0OWJkNjNjMDE2MzMwNDZiMDUwMDNhZDU0YjM5YWEzZjk1NGFjNWU3MzllZWRlZjFjZTVkYWU3YmIifSx7ImJ5dGVDb3VudCI6NCwiaWRlbnRpZmllciI6IjAwMDAwMDAwLTAwMDAtMDAwMC0wMDAwLTAwMDAwMDAwMDAwMiIsImtpbmQiOiJhdHRhY2htZW50Iiwic2hhMjU2IjoiZTZlOGNiNDI5ODY0YjhlOGQ3ZmU5NWU1MzM2MGRiZDAwNzU2MzE2ODEzZmIxZTRhMDNhNzc4ZDQ2MzJkYmRlNiJ9XSwibWV0YWRhdGEiOnsiYXBwVmVyc2lvbiI6ImZpeHR1cmUiLCJleGNsdWRlZEF0dGFjaG1lbnRzIjpbXSwicGxhdGZvcm0iOiJhcHBsZSIsInNjaGVtYVZlcnNpb24iOiIxLjAuMCJ9LCJyZWNvcmRTY2hlbWFWZXJzaW9uIjoxLCJ2ZXJzaW9uIjoxfXsiaWQiOiIwMDAwMDAwMC0wMDAwLTAwMDAtMDAwMC0wMDAwMDAwMDAwMDEiLCJuYW1lIjoiT2ZmbGluZSBzZXNzaW9uIn0KAQMFBw=="
    }
}
