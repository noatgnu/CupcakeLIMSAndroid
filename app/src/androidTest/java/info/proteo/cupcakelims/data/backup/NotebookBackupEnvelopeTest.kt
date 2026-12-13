package info.proteo.cupcakelims.data.backup

import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import info.proteo.cupcakelims.data.backup.NotebookBackupEnvelope.EnvelopeException
import info.proteo.cupcakelims.data.backup.NotebookBackupEnvelope.Failure
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CancellationException

@RunWith(AndroidJUnit4::class)
class NotebookBackupEnvelopeTest {
    @Test
    fun opensIndependentAndAppleVectors() = withDirectory { root ->
        val source = root.resolve("vector.cupcakebackup")
        val fixtures = listOf(
            referenceVector to "Offline notebook\n",
            appleVector to "Written by Cupcake on Apple\n"
        )
        for ((index, fixture) in fixtures.withIndex()) {
            val (encoded, plaintext) = fixture
            val output = root.resolve("restored-$index")
            source.writeBytes(Base64.decode(encoded, Base64.DEFAULT))
            NotebookBackupEnvelope.decrypt(source, output, "Cupcake cafe\u0301 🧁", plaintext.length.toLong())
            assertEquals(plaintext, output.readText())
        }
    }

    @Test
    fun roundTripsEmptyAndMultiChunkBackupsAndRejectsReorderedFrames() = withDirectory { root ->
        val input = root.resolve("payload")
        val backup = root.resolve("notebook.cupcakebackup")
        val restored = root.resolve("restored")
        val chunkSize = 1_048_576
        val payload = ByteArray(2 * chunkSize + 3) { if (it < chunkSize) 0x42 else 0x24 }
        for (contents in listOf(payload, ByteArray(0))) {
            input.writeBytes(contents)
            NotebookBackupEnvelope.encrypt(input, backup, passphrase)
            NotebookBackupEnvelope.decrypt(backup, restored, passphrase, contents.size.toLong())
            assertArrayEquals(contents, restored.readBytes())
            if (contents.isNotEmpty()) {
                val wire = backup.readBytes()
                val start = 37
                val middle = start + chunkSize + 20
                val end = middle + chunkSize + 20
                backup.writeBytes(
                    wire.copyOfRange(0, start) + wire.copyOfRange(middle, end) +
                        wire.copyOfRange(start, middle) + wire.copyOfRange(end, wire.size)
                )
                reject(Failure.AuthenticationFailed, backup, root, contents.size.toLong())
            }
            backup.delete()
            restored.delete()
        }
    }

    @Test
    fun rejectsTamperingWrongPassphraseTruncationAndResourceLimits() = withDirectory { root ->
        val source = root.resolve("vector.cupcakebackup")
        val bytes = Base64.decode(referenceVector, Base64.DEFAULT)
        source.writeBytes(bytes)
        reject(Failure.AuthenticationFailed, source, root, password = "wrong")
        reject(Failure.SizeLimitExceeded, source, root, maximum = 16)

        source.writeBytes(bytes.copyOf().apply { this[41] = (this[41].toInt() xor 1).toByte() })
        reject(Failure.AuthenticationFailed, source, root)
        source.writeBytes(bytes.copyOf(bytes.size - 20))
        reject(Failure.MalformedFile, source, root)
        source.writeBytes(bytes + byteArrayOf(0))
        reject(Failure.MalformedFile, source, root)

        source.writeBytes(bytes.copyOf().apply { this[8] = 2 })
        reject(Failure.UnsupportedFormat, source, root)
        source.writeBytes(bytes.copyOf().apply { fill(-1, 9, 13) })
        reject(Failure.UnsupportedFormat, source, root)
        source.writeBytes(bytes.copyOf().apply { byteArrayOf(0, 0x10, 0, 1).copyInto(this, 37) })
        reject(Failure.MalformedFile, source, root)
    }

    @Test
    fun cancellationAndExistingDestinationPreservePrivateFiles() = withDirectory { root ->
        val source = root.resolve("vector.cupcakebackup")
        val output = root.resolve("restored")
        source.writeBytes(Base64.decode(referenceVector, Base64.DEFAULT))
        var checks = 0
        assertThrows(CancellationException::class.java) {
            NotebookBackupEnvelope.decrypt(source, output, passphrase, 17) {
                if (++checks == 3) throw CancellationException()
            }
        }
        assertFalse(output.exists())

        output.writeText("existing")
        assertThrows(IOException::class.java) {
            NotebookBackupEnvelope.decrypt(source, output, passphrase, 17)
        }
        assertEquals("existing", output.readText())
        assertTrue(root.listFiles().orEmpty().none { it.name.startsWith(".cupcake-") })
    }

    private fun reject(
        expected: Failure, source: File, root: File, maximum: Long = 1_048_576, password: String = passphrase
    ) {
        val output = root.resolve("rejected")
        val error = assertThrows(EnvelopeException::class.java) {
            NotebookBackupEnvelope.decrypt(source, output, password, maximum)
        }
        assertEquals(expected, error.failure)
        assertFalse(output.exists())
        assertTrue(root.listFiles().orEmpty().none { it.name.startsWith(".cupcake-") })
    }

    private fun withDirectory(test: (File) -> Unit) {
        val root = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
            .resolve("backup-envelope-${UUID.randomUUID()}")
        assertTrue(root.mkdir())
        try {
            test(root)
        } finally {
            root.deleteRecursively()
        }
    }

    private companion object {
        const val passphrase = "Cupcake café 🧁"
        const val referenceVector = "Q1VQQ0FLRUIBAAknwAABAgMEBQYHCAkKCwwNDg+goaKjpKWmpwAAABHwPCTZ4LCesmdQB9sxDEqL6QQlaf1XpF+xatTVoYw78aMAAAAA+MOw8gvDVA2clGbUX/1nHg=="
        const val appleVector = "Q1VQQ0FLRUIBAAknwMEZu6Ge3mzoppXwiDzmkYIDioZDMlUDDwAAABz6ag5mTC1HZHE2r7y4pU9DxEY+O0h76pRuJZbI04w/lo90YVWk8Apjm3pkbAAAAAB0wNRSapAvPEdhVpF3LUa3"
    }
}
