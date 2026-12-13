package info.proteo.cupcakelims.data.backup

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import info.proteo.cupcakelims.data.db.CupcakeDatabase
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.sync.OutboxEntity
import info.proteo.cupcakelims.data.sync.OutboxOperationType
import info.proteo.cupcakelims.protocol.data.ProtocolEntity
import info.proteo.cupcakelims.protocol.data.ProtocolSectionEntity
import info.proteo.cupcakelims.protocol.data.ProtocolStepEntity
import info.proteo.cupcakelims.protocol.data.StepReagentEntity
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import info.proteo.cupcakelims.session.data.SessionEntity
import info.proteo.cupcakelims.session.data.StepAnnotationEntity
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotebookBackupSnapshotTest {
    @Test
    fun encryptsPersistedRowsAndTheOriginalPendingPhoto() = withNotebook { context, db, root ->
        val (protocolId, sessionId, stepId) = seed(db)
        val photoId = UUID.randomUUID().toString()
        val syncedId = UUID.randomUUID().toString()
        val photo = byteArrayOf(1, 2, 3, 4)
        val storage = PendingAnnotationFileStorage(context)
        val filename = storage.persist(photo, photoId, "jpg")
        try {
            db.stepAnnotationDao().upsert(
                StepAnnotationEntity(
                    clientId = photoId, sessionClientId = sessionId, stepClientId = stepId,
                    annotationText = "Original photo", annotationType = "image", pendingFileName = filename, createdAt = 0
                )
            )
            db.stepAnnotationDao().upsert(
                StepAnnotationEntity(
                    clientId = syncedId, serverId = 15, sessionClientId = sessionId, stepClientId = stepId,
                    annotationText = "", annotationType = "image", fileUrl = "https://example.org/photo", createdAt = 1
                )
            )

            db.outboxDao().insert(OutboxEntity(
                id = UUID.randomUUID().toString(), operationType = OutboxOperationType.CREATE_FILE_ANNOTATION.wireValue,
                relatedClientId = photoId, createdAt = 2, sequence = 2
            ))
            val deletePayload = Long.MAX_VALUE.toString()
            db.outboxDao().insert(OutboxEntity(
                id = UUID.randomUUID().toString(), operationType = OutboxOperationType.DELETE_STORED_REAGENT.wireValue,
                relatedClientId = UUID.randomUUID().toString(), payloadJson = deletePayload, createdAt = 3,
                sequence = 10, status = "failed", retryCount = 2, lastError = "A diagnostic that stays on the source device"
            ))

            val payload = root.resolve("payload")
            val encrypted = root.resolve("notebook.cupcakebackup")
            val decoded = root.resolve("decoded")
            val extracted = root.resolve("restored")
            NotebookBackupSnapshot.writeSupportedPayload(context, db, payload, "test")
            NotebookBackupEnvelope.encrypt(payload, encrypted, "test passphrase")
            NotebookBackupEnvelope.decrypt(encrypted, decoded, "test passphrase", 32_768)
            val manifest = NotebookBackupPayload.extract(decoded, extracted, 16_384)
            assertEquals(listOf(syncedId), manifest.metadata.excludedAttachments)
            assertEquals("25", manifest.metadata.schemaVersion)

            val session = PortableSessionRecordV1.decode(extracted.resolve("records/sessions.ndjson").readText())
            assertEquals(listOf(protocolId), session.protocolIds)
            assertTrue(db.sessionDao().getByClientId(sessionId)?.protocolClientIds?.isEmpty() == true)
            val protocol = PortableProtocolRecordV1.decode(extracted.resolve("records/protocols.ndjson").readText())
            assertEquals(stepId, protocol.sections.single().steps.single().id)
            val definition = PortableReagentRecordV1.decode(extracted.resolve("records/reagents.ndjson").readText())
            val link = PortableStepReagentRecordV1.decode(extracted.resolve("records/step_reagents.ndjson").readText())
            assertEquals(definition.id, link.reagentId)
            assertEquals(stepId, link.stepId)
            val annotation = extracted.resolve("records/annotations.ndjson").readLines()
                .map(PortableAnnotationRecordV1::decode).first { it.id == photoId }
            assertEquals(stepId, annotation.stepId)
            assertArrayEquals(photo, extracted.resolve("attachments/$photoId.bin").readBytes())
            assertArrayEquals(photo, storage.file(filename).readBytes())
            val pending = extracted.resolve("records/pending_operations.ndjson").readText()
            val operations = pending.lineSequence().filter { it.isNotEmpty() }.map(PortablePendingOperationV1::decode).toList()
            assertEquals(listOf("2", "10"), operations.map { it.sequence })
            assertEquals(List(2) { PortablePendingOperationV1.Dispatch.Paused }, operations.map { it.dispatch })
            assertNull(operations[0].payloadBase64)
            assertEquals(PortablePendingOperationV1.SourceState.Failed, operations[1].sourceState)
            assertEquals(deletePayload, kotlin.io.encoding.Base64.decode(checkNotNull(operations[1].payloadBase64)).decodeToString())
            assertFalse(pending.contains("diagnostic"))
            assertEquals(2, db.outboxDao().fetchPending().size)
        } finally {
            storage.remove(filename)
        }
    }

    @Test
    fun missingPendingPhotoPreventsPublication() = withNotebook { context, db, root ->
        val (_, sessionId, stepId) = seed(db)
        val photoId = UUID.randomUUID().toString()
        db.stepAnnotationDao().upsert(
            StepAnnotationEntity(
                clientId = photoId, sessionClientId = sessionId, stepClientId = stepId,
                annotationText = "", annotationType = "image", pendingFileName = "$photoId.jpg", createdAt = 0
            )
        )
        val payload = root.resolve("payload")
        val error = runCatching {
            NotebookBackupSnapshot.writeSupportedPayload(context, db, payload, "test")
        }.exceptionOrNull()
        assertTrue(error is IOException)
        assertFalse(payload.exists())
        assertTrue(root.listFiles().orEmpty().isEmpty())
        assertEquals(photoId, db.stepAnnotationDao().getByClientId(photoId)?.clientId)
    }

    @Test
    fun anUploadWithoutAnyAttachmentBlocksExport() = withNotebook { context, db, root ->
        db.outboxDao().insert(OutboxEntity(
            id = UUID.randomUUID().toString(), operationType = OutboxOperationType.CREATE_FILE_ANNOTATION.wireValue,
            relatedClientId = UUID.randomUUID().toString(), createdAt = 0, sequence = 1
        ))
        val payload = root.resolve("payload")
        val error = runCatching {
            NotebookBackupSnapshot.writeSupportedPayload(context, db, payload, "test")
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertFalse(payload.exists())
        assertEquals(1, db.outboxDao().fetchPending().size)
    }

    private suspend fun seed(db: CupcakeDatabase): Triple<String, String, String> {
        val protocolId = UUID.randomUUID().toString()
        val sectionId = UUID.randomUUID().toString()
        val stepId = UUID.randomUUID().toString()
        val sessionId = UUID.randomUUID().toString()
        db.protocolDao().upsert(ProtocolEntity(protocolId, serverId = 12, protocolTitle = "Example", createdAt = 0, updatedAt = 0))
        db.protocolSectionDao().upsert(ProtocolSectionEntity(sectionId, protocolClientId = protocolId))
        db.protocolStepDao().upsert(ProtocolStepEntity(stepId, sectionClientId = sectionId, stepDescription = "Record result"))
        db.sessionDao().upsert(SessionEntity(sessionId, name = "Offline session", protocolServerIds = listOf(12), createdAt = 0))
        db.stepReagentDao().upsert(
            StepReagentEntity(
                clientId = UUID.randomUUID().toString(), stepClientId = stepId, reagentName = "Buffer", reagentUnit = "µL", quantity = 1.0
            )
        )
        return Triple(protocolId, sessionId, stepId)
    }

    private fun withNotebook(action: suspend (Context, CupcakeDatabase, File) -> Unit) = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val instance = "snapshot-${UUID.randomUUID()}"
        val root = context.cacheDir.resolve(instance)
        assertTrue(root.mkdir())
        val database = CupcakeDatabaseProvider(context).databaseFor(instance)
        try {
            action(context, database, root)
        } finally {
            database.close()
            context.deleteDatabase("cupcake-$instance.db")
            root.deleteRecursively()
        }
    }
}
