package info.proteo.cupcakelims.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.net.Uri
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import java.util.zip.ZipFile

@RunWith(AndroidJUnit4::class)
class NotebookRecoveryArchiveTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), CupcakeDatabase::class.java)

    @Test
    fun readableNotebookExportsOnlyReferencedAttachmentsAndReportsMissingFiles() = withNotebook { context, instanceId, database ->
        val pending = PendingAnnotationFileStorage.directory(context).apply { mkdirs() }
        val photo = pending.resolve("$instanceId.jpg")
        val unrelated = pending.resolve("$instanceId-unrelated.jpg")
        val missing = "$instanceId.m4a"
        val photoBytes = byteArrayOf(1, 3, 5, 7)
        photo.writeBytes(photoBytes)
        unrelated.writeBytes(byteArrayOf(8, 9))
        try {
            helper.createDatabase(database.name, 24).use { db ->
                db.execSQL(
                    "INSERT INTO sessions (clientId, name, enabled, status, protocolServerIds, protocolClientIds, " +
                        "isLocallyAuthored, createdAt) VALUES ('session', 'Local session', 0, 'draft', '[]', '[]', 1, 1)"
                )
                for ((id, filename) in listOf("photo" to photo.name, "audio" to missing)) {
                    db.execSQL(
                        "INSERT INTO step_annotations (clientId, sessionClientId, stepClientId, annotationText, annotationType, " +
                            "pendingFileName, scratched, `order`, createdAt) VALUES (?, 'session', 'step', '', 'file', ?, 0, 0, 1)",
                        arrayOf(id, filename)
                    )
                }
                db.execSQL(
                    "INSERT INTO outbox (id, operationType, relatedClientId, status, retryCount, createdAt, sequence) " +
                        "VALUES ('operation', 'CREATE_JOB', 'job', 'pending', 0, 1, 1)"
                )
            }
            val staged = CupcakeDatabaseProvider(context).stageRecoveryCopy(instanceId)
            val archive = NotebookRecoveryArchive.compress(staged, context.cacheDir)
            val destination = File.createTempFile("saved-notebook-", ".zip", context.cacheDir)
            try {
                assertFalse(staged.exists())
                NotebookRecoveryArchive.writeTo(archive, Uri.fromFile(destination), context.contentResolver)
                ZipFile(destination).use { zip ->
                    val manifest = manifest(zip)
                    assertEquals("Original", manifest.getString("activeStoreDirectory"))
                    val source = manifest.getJSONArray("stores").getJSONObject(0)
                    assertEquals(24, source.getInt("schemaVersion"))
                    assertTrue(source.getBoolean("pendingAttachmentsIdentified"))
                    assertEquals(missing, source.getJSONArray("missingPendingAttachments").getString(0))
                    assertArrayEquals(photoBytes, contents(zip, "Original/PendingAnnotationFiles/${photo.name}"))
                    assertFalse(zip.entries().asSequence().any { it.name.endsWith(unrelated.name) })

                    val copied = File.createTempFile("recovered-database-", ".db", context.cacheDir)
                    try {
                        copied.writeBytes(contents(zip, "Original/${database.name}"))
                        SQLiteDatabase.openDatabase(copied.path, null, SQLiteDatabase.OPEN_READONLY).use { reopened ->
                            reopened.rawQuery("SELECT status FROM outbox WHERE id = 'operation'", null).use { row ->
                                assertTrue(row.moveToFirst())
                                assertEquals("pending", row.getString(0))
                            }
                        }
                    } finally {
                        SQLiteDatabase.deleteDatabase(copied)
                    }
                }
            } finally {
                destination.delete()
                archive.delete()
            }
        } finally {
            photo.delete()
            unrelated.delete()
        }
    }

    @Test
    fun unreadableGenerationExportsOriginalFilesAndRetainedAttachments() = withNotebook { context, instanceId, database ->
        val original = ByteArray(4096) { 0x5a }
        val broken = ByteArray(4096) { 0x2b }
        database.writeBytes(original)
        val generations = database.resolveSibling("${database.name}.generations")
        val selected = generations.resolve("26").apply { mkdirs() }.resolve(database.name)
        selected.writeBytes(broken)
        val wal = byteArrayOf(2, 4, 6)
        selected.resolveSibling("${selected.name}-wal").writeBytes(wal)
        val retained = generations.resolve("recovery-24").apply { mkdirs() }.resolve("photo.jpg")
        retained.writeBytes(byteArrayOf(9))
        generations.resolve("staging-${UUID.randomUUID()}").apply { mkdirs() }.resolve(database.name).writeBytes(byteArrayOf(6))

        val staged = CupcakeDatabaseProvider(context).stageRecoveryCopy(instanceId)
        val archive = NotebookRecoveryArchive.compress(staged, context.cacheDir)
        try {
            ZipFile(archive).use { zip ->
                val manifest = manifest(zip)
                assertEquals("Generations/26", manifest.getString("activeStoreDirectory"))
                val stores = manifest.getJSONArray("stores")
                assertEquals(2, stores.length())
                assertFalse(stores.getJSONObject(1).getBoolean("pendingAttachmentsIdentified"))
                assertArrayEquals(original, contents(zip, "Original/${database.name}"))
                assertArrayEquals(broken, contents(zip, "Generations/26/${database.name}"))
                assertArrayEquals(wal, contents(zip, "Generations/26/${database.name}-wal"))
                assertArrayEquals(byteArrayOf(9), contents(zip, "RetainedAttachments/recovery-24/photo.jpg"))
                assertFalse(zip.entries().asSequence().any { it.name.contains("staging-") })
            }
            assertArrayEquals(broken, selected.readBytes())
            assertArrayEquals(wal, selected.resolveSibling("${selected.name}-wal").readBytes())
        } finally {
            archive.delete()
        }
    }

    @Test
    fun openingADamagedNotebookFailsWithoutRecreatingIt() = withNotebook { context, instanceId, database ->
        val bytes = ByteArray(4096) { 0x5a }
        val wal = database.resolveSibling("${database.name}-wal")
        database.writeBytes(bytes)
        wal.writeBytes(byteArrayOf(4, 2))
        val provider = CupcakeDatabaseProvider(context)
        val room = provider.databaseFor(instanceId)
        assertThrows(SQLiteException::class.java) { room.openHelper.writableDatabase }
        assertArrayEquals(bytes, database.readBytes())
        assertArrayEquals(byteArrayOf(4, 2), wal.readBytes())
        val staged = provider.stageRecoveryCopy(instanceId)
        try {
            assertArrayEquals(bytes, staged.resolve("Original/${database.name}").readBytes())
        } finally {
            staged.deleteRecursively()
        }
    }

    private fun manifest(zip: ZipFile): JSONObject = JSONObject(contents(zip, "manifest.json").decodeToString())

    private fun contents(zip: ZipFile, name: String): ByteArray =
        zip.getInputStream(checkNotNull(zip.getEntry(name)) { "Missing $name" }).use { it.readBytes() }

    private fun withNotebook(test: (Context, String, File) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val instanceId = "recovery-${UUID.randomUUID()}"
        val database = context.getDatabasePath("cupcake-$instanceId.db")
        database.parentFile?.mkdirs()
        try {
            test(context, instanceId, database)
        } finally {
            context.deleteDatabase(database.name)
            database.resolveSibling("${database.name}.generations").deleteRecursively()
        }
    }
}
