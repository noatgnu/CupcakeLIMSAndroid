package info.proteo.cupcakelims.data.backup

import android.content.Context
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.nio.file.Files
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PendingAnnotationFileStorageIsolationTest {

    private lateinit var tempFilesDir: File
    private lateinit var mockContext: Context
    private lateinit var storage: PendingAnnotationFileStorage

    @Before
    fun setUp() {
        tempFilesDir = Files.createTempDirectory("cupcake-pending-isolation").toFile()
        mockContext = mockk {
            every { filesDir } returns tempFilesDir
        }
        storage = PendingAnnotationFileStorage(mockContext)
    }

    @After
    fun tearDown() {
        tempFilesDir.deleteRecursively()
    }

    @Test
    fun deletingAttachmentInOneContextPreservesSameClientIdInAnotherContext() {
        val sharedId = UUID.randomUUID().toString()
        val sourceKey = PendingAnnotationFileStorage.contextKey("server-1")
        val restoredKey = PendingAnnotationFileStorage.contextKey("restored-1")
        val sourceBytes = "source-photo-bytes".toByteArray()
        val restoredBytes = "restored-photo-bytes".toByteArray()

        val sourceFileName = storage.persist(sourceBytes, sharedId, "jpg", sourceKey)
        val restoredFileName = storage.persist(restoredBytes, sharedId, "jpg", restoredKey)
        assertEquals(sourceFileName, restoredFileName)

        val sourceFile = storage.file(sourceFileName, sourceKey, allowLegacyFallback = false)
        val restoredFile = storage.file(restoredFileName, restoredKey, allowLegacyFallback = false)
        assertNotEquals(sourceFile.absolutePath, restoredFile.absolutePath)
        assertArrayEquals(sourceBytes, sourceFile.readBytes())
        assertArrayEquals(restoredBytes, restoredFile.readBytes())

        storage.remove(sourceFileName, sourceKey, allowLegacyFallback = false)
        assertFalse(sourceFile.exists())
        assertTrue(restoredFile.exists())
        assertArrayEquals(restoredBytes, restoredFile.readBytes())

        storage.removeContext(restoredKey)
        assertFalse(restoredFile.exists())
    }

    @Test
    fun legacyFallbackCanBeDisabledForRestoredNotebooks() {
        val clientId = UUID.randomUUID().toString()
        val legacyBytes = "legacy-flat-bytes".toByteArray()
        val restoredKey = PendingAnnotationFileStorage.contextKey("restored-2")
        val legacyName = storage.persist(legacyBytes, clientId, "jpg")

        val withFallback = PendingAnnotationFileStorage.resolveExistingFile(
            mockContext, legacyName, restoredKey, allowLegacyFallback = true
        )
        assertArrayEquals(legacyBytes, withFallback!!.readBytes())

        val withoutFallback = PendingAnnotationFileStorage.resolveExistingFile(
            mockContext, legacyName, restoredKey, allowLegacyFallback = false
        )
        assertNull(withoutFallback)

        storage.remove(legacyName, restoredKey, allowLegacyFallback = false)
        assertTrue(storage.file(legacyName).exists())
    }
}
