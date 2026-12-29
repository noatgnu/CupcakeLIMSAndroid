package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.data.db.RecordAuthorKind
import info.proteo.cupcakelims.data.db.record
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import info.proteo.cupcakelims.bench.data.BenchChecklistStore
import info.proteo.cupcakelims.data.db.CupcakeDatabase
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.db.InstanceMetadataEntity
import info.proteo.cupcakelims.data.db.NotebookRecoveryArchive
import info.proteo.cupcakelims.data.db.NotebookRecoveryImport
import info.proteo.cupcakelims.data.sync.OutboxEntity
import info.proteo.cupcakelims.data.sync.OutboxOperationType
import info.proteo.cupcakelims.instrument.data.BookingEntity
import info.proteo.cupcakelims.instrument.data.InstrumentEntity
import info.proteo.cupcakelims.job.data.JobBookingEntity
import info.proteo.cupcakelims.job.data.JobEntity
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import info.proteo.cupcakelims.metadata.data.BulkSampleValueEntry
import info.proteo.cupcakelims.metadata.data.CachedMetadataTableEntity
import info.proteo.cupcakelims.metadata.data.FavouriteMetadataOptionEntity
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import info.proteo.cupcakelims.metadata.data.MetadataColumnModifierDto
import info.proteo.cupcakelims.metadata.data.MetadataTableCacheStore
import info.proteo.cupcakelims.metadata.data.MetadataTableDto
import info.proteo.cupcakelims.metadata.data.QueuedBulkMetadataColumnValuesPayload
import info.proteo.cupcakelims.project.data.ProjectEntity
import info.proteo.cupcakelims.protocol.data.ProtocolEntity
import info.proteo.cupcakelims.protocol.data.ProtocolRatingEntity
import info.proteo.cupcakelims.session.data.StepVariationEntity
import info.proteo.cupcakelims.protocol.data.ProtocolSectionEntity
import info.proteo.cupcakelims.protocol.data.ProtocolStepEntity
import info.proteo.cupcakelims.protocol.data.StepReagentEntity
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import info.proteo.cupcakelims.session.data.SessionEntity
import info.proteo.cupcakelims.session.data.StepAnnotationEntity
import info.proteo.cupcakelims.session.data.TimeKeeperEntity
import info.proteo.cupcakelims.storage.data.ReagentActionEntity
import info.proteo.cupcakelims.storage.data.StorageLocationEntity
import info.proteo.cupcakelims.storage.data.StoredReagentEntity
import info.proteo.cupcakelims.transcription.data.TranscriptionTermEntity
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotebookBackupRestoreTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun exportsAndRestoresCompleteNotebookOfflineWithIsolatedAttachmentsAndZeroLiveOutbox() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val sourceInstanceId = "restore-src-${UUID.randomUUID()}"
        val provider = CupcakeDatabaseProvider(context)
        val sourceDb = provider.databaseFor(sourceInstanceId)
        val sourceContextKey = PendingAnnotationFileStorage.contextKey(sourceInstanceId)
        val storage = PendingAnnotationFileStorage(context)
        val restoreDbDir = File(context.cacheDir, "restore-e2e-${UUID.randomUUID()}").apply { mkdirs() }

        val photoId = UUID.randomUUID().toString()
        val excludedId = UUID.randomUUID().toString()
        val photoBytes = byteArrayOf(0xff.toByte(), 0xd8.toByte(), 1, 2, 3, 0xff.toByte(), 0xd9.toByte())
        val photoFileName = storage.persist(photoBytes, photoId, "jpg", sourceContextKey)

        var stagedExport: NotebookBackupExport.StagedExport? = null
        var restoredContextKey: String? = null
        try {
            sourceDb.instanceMetadataDao().upsert(
                InstanceMetadataEntity(
                    id = 0,
                    currentUserId = 42L,
                    isStaff = true,
                    baseUrlString = "https://lab.example.org",
                    username = "researcher",
                    email = "researcher@example.org",
                    isForceOffline = false
                )
            )

            val projectId = UUID.randomUUID().toString()
            sourceDb.projectDao().upsert(ProjectEntity(projectId, 7L, "Cohort Alpha", "Benchmark", 1, 1_700_000_000_000L))
            sourceDb.labGroupDao().upsert(LabGroupEntity(10L, "Core Lab"))
            sourceDb.labGroupDao().upsert(LabGroupEntity(11L, "Analytical Unit", parentGroupId = 10L))
            sourceDb.storageLocationDao().upsert(StorageLocationEntity(100L, "Freezer -80C", "freezer"))
            sourceDb.storageLocationDao().upsert(StorageLocationEntity(101L, "Shelf B", "shelf", parentId = 100L))

            val protocolId = UUID.randomUUID().toString()
            val sectionId = UUID.randomUUID().toString()
            val stepId = UUID.randomUUID().toString()
            sourceDb.protocolDao().upsert(ProtocolEntity(protocolId, 12L, "Sample Prep", "Standard prep", true, false, 1_700_000_000_000L, 1_700_000_000_000L))
            sourceDb.protocolSectionDao().upsert(ProtocolSectionEntity(sectionId, 21L, protocolId, "Lysis", 0, 300))
            sourceDb.protocolStepDao().upsert(ProtocolStepEntity(stepId, 31L, sectionId, "Add lysis buffer", 0, 180))
            sourceDb.protocolRatingDao().upsert(ProtocolRatingEntity(12L, 40L, 3, 4))
            sourceDb.stepVariationDao().upsert(StepVariationEntity(60L, 31L, 50L, "Lysed for 1h 30m instead of 3m", 5_400))

            val stepReagentId = UUID.randomUUID().toString()
            sourceDb.stepReagentDao().upsert(StepReagentEntity(stepReagentId, 22L, stepId, 20L, "Lysis Buffer", "mL", 2.5, true, 1.5))

            val storedReagentId = UUID.randomUUID().toString()
            sourceDb.storedReagentDao().upsert(
                StoredReagentEntity(
                    clientId = storedReagentId,
                    serverId = 200L,
                    storageLocationServerId = 101L,
                    reagentServerId = 20L,
                    reagentName = "Lysis Buffer",
                    reagentUnit = "mL",
                    quantity = 50.0,
                    currentQuantity = 47.5,
                    barcode = "BUF-001",
                    createdAt = 1_700_000_000_000L
                )
            )
            sourceDb.reagentActionDao().upsert(
                ReagentActionEntity(
                    clientId = UUID.randomUUID().toString(),
                    serverId = 201L,
                    storedReagentClientId = storedReagentId,
                    actionType = "reserve",
                    quantity = 2.5,
                    notes = "Bench reservation",
                    createdAt = 1_700_000_001_000L
                )
            )

            sourceDb.instrumentDao().upsert(InstrumentEntity(300L, "Analytical Balance A", "0.1 mg", true, true))
            sourceDb.bookingDao().upsert(
                BookingEntity(UUID.randomUUID().toString(), 301L, 300L, 1_700_000_000_000L, 1_700_003_600_000L, "Weighing", false, true, 1_700_000_000_000L)
            )
            val jobId = UUID.randomUUID().toString()
            sourceDb.jobDao().upsert(
                JobEntity(jobId, 303L, "Run 1", "analysis", "submitted", labGroupId = 11L, metadataTableId = 400L, createdAt = 1_700_000_000_000L, updatedAt = 1_700_000_000_000L, projectId = 7L, instrumentServerId = 300L)
            )
            sourceDb.jobBookingDao().upsert(JobBookingEntity(UUID.randomUUID().toString(), 330L, jobId, "Instrument booking for Analytical Balance A", 0, 301L))

            val metadataDto = MetadataTableDto(
                id = 400L,
                name = "Sample Sheet",
                sampleCount = 3,
                columns = listOf(
                    MetadataColumnDto(401L, "characteristics[organism]", "Organism", "characteristics", 0, "Homo sapiens"),
                    MetadataColumnDto(-1L, "comment[note]", "Note", "comment", 1, "Offline draft")
                ),
                canEdit = true,
                shareToken = "secret-must-not-export"
            )
            sourceDb.cachedMetadataTableDao().upsert(
                CachedMetadataTableEntity("table:400", 400L, json.encodeToString(metadataDto))
            )
            sourceDb.favouriteMetadataOptionDao().upsert(
                FavouriteMetadataOptionEntity(UUID.randomUUID().toString(), 403L, "Organism", "characteristics", "Homo sapiens", "Human")
            )

            val sessionId = UUID.randomUUID().toString()
            sourceDb.sessionDao().upsert(
                SessionEntity(sessionId, 50L, "Bench Session 1", true, "active", listOf(12L), listOf(protocolId), false, 1_700_000_000_000L, listOf(7L))
            )
            sourceDb.stepAnnotationDao().upsert(
                StepAnnotationEntity(photoId, null, sessionId, stepId, "Gel band photo", "image", photoFileName, null, null, false, 0, 1_700_000_002_000L)
            )
            sourceDb.stepAnnotationDao().upsert(
                StepAnnotationEntity(excludedId, 500L, sessionId, stepId, "Server image", "image", null, "https://lab.example.org/img.jpg", null, false, 1, 1_700_000_003_000L)
            )
            sourceDb.timeKeeperDao().upsert(
                TimeKeeperEntity(UUID.randomUUID().toString(), 700L, sessionId, stepId, true, "2026-12-13T10:05:00Z", 120, 180)
            )
            sourceDb.recordAuthorDao().record(RecordAuthorKind.Session, 50L, 3L, "jane.doe")
            sourceDb.recordAuthorDao().record(RecordAuthorKind.StepAnnotation, 500L, 4L, "john.doe")
            sourceDb.recordAuthorDao().record(RecordAuthorKind.TimeKeeper, 700L, 3L, "jane.doe")
            sourceDb.outboxDao().insert(
                OutboxEntity(UUID.randomUUID().toString(), OutboxOperationType.CREATE_FILE_ANNOTATION.wireValue, photoId, null, "pending", 0, null, 1_700_000_004_000L, 1L)
            )
            sourceDb.outboxDao().insert(
                OutboxEntity(UUID.randomUUID().toString(), OutboxOperationType.DELETE_STORED_REAGENT.wireValue, storedReagentId, "200", "failed", 2, "Local diagnostic", 1_700_000_005_000L, 2L)
            )

            val observedStages = mutableListOf<NotebookBackupExport.Stage>()
            stagedExport = NotebookBackupExport.prepareVerified(
                context = context,
                database = sourceDb,
                attachmentContextKey = sourceContextKey,
                allowLegacyAttachmentFallback = false,
                passphrase = "correct horse battery staple",
                appVersion = "1.0.0",
                onStage = { observedStages.add(it) }
            )
            assertEquals(
                listOf(
                    NotebookBackupExport.Stage.Snapshotting,
                    NotebookBackupExport.Stage.Encrypting,
                    NotebookBackupExport.Stage.Verifying
                ),
                observedStages
            )

            val restored = NotebookBackupRestore.restore(
                context = context,
                backupFile = stagedExport.archiveFile,
                passphrase = "correct horse battery staple",
                databaseDirectory = restoreDbDir
            )
            restoredContextKey = PendingAnnotationFileStorage.contextKey(restored.metadata.summary.storageKey)

            assertEquals("Restored lab.example.org", restored.metadata.label)
            assertEquals(NotebookBackupPayload.Platform.Android, restored.metadata.sourcePlatform)
            assertEquals("https://lab.example.org", restored.metadata.sourceBaseUrl)
            assertEquals("researcher", restored.metadata.sourceUsername)
            assertEquals(listOf(excludedId), restored.metadata.excludedAttachmentIds)
            assertEquals(2, restored.metadata.pausedPendingOperations.size)
            assertTrue(restored.metadata.pausedPendingOperations.all { it.dispatch == PortablePendingOperationV1.Dispatch.Paused })
            assertEquals(restored.metadata, RestoredNotebookMetadata.load(restored.databaseFile))

            storage.removeContext(sourceContextKey)

            val restoredDb = Room.databaseBuilder(context, CupcakeDatabase::class.java, restored.databaseFile.absolutePath).build()
            try {
                assertTrue(restoredDb.outboxDao().fetchPending().isEmpty())
                val meta = restoredDb.instanceMetadataDao().get()!!
                assertTrue(meta.isForceOffline)
                assertEquals("https://lab.example.org", meta.baseUrlString)
                assertEquals(1, restoredDb.projectDao().all().size)
                assertEquals(2, restoredDb.labGroupDao().all().size)
                assertEquals(2, restoredDb.storageLocationDao().getAll().size)
                assertEquals(1, restoredDb.storedReagentDao().getAll().size)
                assertEquals(1, restoredDb.reagentActionDao().all().size)
                assertEquals(1, restoredDb.instrumentDao().all().size)
                assertEquals(1, restoredDb.bookingDao().all().size)
                assertEquals(1, restoredDb.jobDao().all().size)
                assertEquals(300L, restoredDb.jobDao().all().single().instrumentServerId)
                val restoredBooking = restoredDb.jobBookingDao().all().single()
                assertEquals(330L, restoredBooking.serverId)
                assertEquals(301L, restoredBooking.instrumentUsageServerId)
                assertEquals(jobId, restoredBooking.jobClientId)
                assertEquals(1, restoredDb.protocolDao().allWithSectionsAndSteps().size)
                assertEquals(1, restoredDb.protocolRatingDao().all().size)
                assertEquals(
                    listOf(StepVariationEntity(60L, 31L, 50L, "Lysed for 1h 30m instead of 3m", 5_400)),
                    restoredDb.stepVariationDao().all()
                )
                assertEquals(1, restoredDb.stepReagentDao().all().size)
                assertEquals(1, restoredDb.sessionDao().all().size)
                assertEquals(2, restoredDb.stepAnnotationDao().all().size)
                assertEquals(1, restoredDb.timeKeeperDao().all().size)
                assertEquals(1, restoredDb.favouriteMetadataOptionDao().getAll().size)
                val restoredAuthors = restoredDb.recordAuthorDao()
                assertEquals("jane.doe", restoredAuthors.get(RecordAuthorKind.Session.raw, 50L)?.authorUsername)
                assertEquals(3L, restoredAuthors.get(RecordAuthorKind.Session.raw, 50L)?.authorServerId)
                assertEquals("john.doe", restoredAuthors.get(RecordAuthorKind.StepAnnotation.raw, 500L)?.authorUsername)
                assertEquals(4L, restoredAuthors.get(RecordAuthorKind.StepAnnotation.raw, 500L)?.authorServerId)
                assertEquals("jane.doe", restoredAuthors.get(RecordAuthorKind.TimeKeeper.raw, 700L)?.authorUsername)
                assertEquals(null, restoredAuthors.get(RecordAuthorKind.Protocol.raw, 12L))
                assertEquals(3, restoredAuthors.allOfKind(RecordAuthorKind.Session.raw).size +
                    restoredAuthors.allOfKind(RecordAuthorKind.StepAnnotation.raw).size +
                    restoredAuthors.allOfKind(RecordAuthorKind.TimeKeeper.raw).size)

                val restoredTable = restoredDb.cachedMetadataTableDao().getAll().single()
                val restoredDto = json.decodeFromString<MetadataTableDto>(restoredTable.payloadJson)
                assertEquals(null, restoredDto.shareToken)
                assertTrue(restoredDto.columns.any { it.id == -1L && it.value == "Offline draft" })

                val restoredPhotoAnn = restoredDb.stepAnnotationDao().getByClientId(photoId)!!
                val restoredPhotoFile = storage.file(
                    restoredPhotoAnn.pendingFileName!!,
                    restoredContextKey,
                    allowLegacyFallback = false
                )
                assertTrue(restoredPhotoFile.isFile)
                assertArrayEquals(photoBytes, restoredPhotoFile.readBytes())
            } finally {
                restoredDb.close()
            }
        } finally {
            stagedExport?.discard()
            storage.removeContext(sourceContextKey)
            restoredContextKey?.let(storage::removeContext)
            sourceDb.close()
            context.deleteDatabase("cupcake-$sourceInstanceId.db")
            restoreDbDir.deleteRecursively()
        }
    }

    @Test
    fun benchValuesTableStaysLinkedToItsSessionNoteThroughBackupAndRestore() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val sourceInstanceId = "restore-notes-${UUID.randomUUID()}"
        val provider = CupcakeDatabaseProvider(context)
        val sourceDb = provider.databaseFor(sourceInstanceId)
        val restoreDbDir = File(context.cacheDir, "restore-notes-${UUID.randomUUID()}").apply { mkdirs() }
        var stagedExport: NotebookBackupExport.StagedExport? = null
        try {
            sourceDb.instanceMetadataDao().upsert(
                InstanceMetadataEntity(
                    id = 0,
                    currentUserId = 42L,
                    isStaff = false,
                    baseUrlString = "https://lab.example.org",
                    username = "jane.doe",
                    email = "jane.doe@example.org",
                    isForceOffline = true
                )
            )
            val sessionId = UUID.randomUUID().toString()
            val noteId = UUID.randomUUID().toString()
            sourceDb.sessionDao().upsert(
                SessionEntity(sessionId, 50L, "Bench Session", true, "active", emptyList(), emptyList(), false, 1_700_000_000_000L, emptyList())
            )
            sourceDb.stepAnnotationDao().upsert(
                StepAnnotationEntity(noteId, null, sessionId, "", "Bench values", "text", null, null, null, false, 0, 1_700_000_001_000L)
            )
            val bookingId = UUID.randomUUID().toString()
            sourceDb.stepAnnotationDao().upsert(
                StepAnnotationEntity(
                    clientId = bookingId,
                    serverId = 61L,
                    sessionClientId = sessionId,
                    stepClientId = "",
                    annotationText = "Instrument booking: Exploris 480",
                    annotationType = "booking",
                    createdAt = 1_700_000_001_500L,
                    instrumentUsageServerId = 70L
                )
            )
            val table = MetadataTableDto(
                id = -1L,
                name = "Bench values",
                columns = listOf(MetadataColumnDto(-1L, "pH", "pH", "characteristics", 0, "7.4")),
                canEdit = true
            )
            sourceDb.cachedMetadataTableDao().upsert(
                CachedMetadataTableEntity(MetadataTableCacheStore.sessionAnnotationKey(noteId), -1L, json.encodeToString(table))
            )
            sourceDb.outboxDao().insert(
                OutboxEntity(
                    UUID.randomUUID().toString(),
                    OutboxOperationType.SET_SESSION_ANNOTATION_METADATA_VALUE.wireValue,
                    noteId,
                    "{\"columnName\":\"pH\",\"value\":\"7.4\"}",
                    "pending", 0, null, 1_700_000_002_000L, 1L
                )
            )

            stagedExport = NotebookBackupExport.prepareVerified(
                context = context,
                database = sourceDb,
                attachmentContextKey = PendingAnnotationFileStorage.contextKey(sourceInstanceId),
                allowLegacyAttachmentFallback = false,
                passphrase = "correct horse battery staple",
                appVersion = "1.0.0",
                onStage = {}
            )
            val restored = NotebookBackupRestore.restore(
                context = context,
                backupFile = stagedExport.archiveFile,
                passphrase = "correct horse battery staple",
                databaseDirectory = restoreDbDir
            )
            val pausedOp = restored.metadata.pausedPendingOperations.single()
            assertEquals("setSessionAnnotationMetadataValue", pausedOp.operation)
            assertEquals(noteId, pausedOp.relatedId)

            val restoredDb = Room.databaseBuilder(context, CupcakeDatabase::class.java, restored.databaseFile.absolutePath).build()
            try {
                val note = restoredDb.stepAnnotationDao().getByClientId(noteId)!!
                assertEquals("", note.stepClientId)
                assertEquals(70L, restoredDb.stepAnnotationDao().getByClientId(bookingId)!!.instrumentUsageServerId)
                val restoredTable = restoredDb.cachedMetadataTableDao().getByKey(MetadataTableCacheStore.sessionAnnotationKey(noteId))!!
                val dto = json.decodeFromString<MetadataTableDto>(restoredTable.payloadJson)
                assertTrue(dto.id < 0)
                assertEquals(listOf("pH" to "7.4"), dto.columns.map { it.name to it.value })
            } finally {
                restoredDb.close()
            }
        } finally {
            stagedExport?.discard()
            sourceDb.close()
            context.deleteDatabase("cupcake-$sourceInstanceId.db")
            restoreDbDir.deleteRecursively()
        }
    }

    @Test
    fun dictationTermsSurviveBackupAndRestoreWithTheirParentsAndQueuedChanges() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val sourceInstanceId = "restore-terms-${UUID.randomUUID()}"
        val provider = CupcakeDatabaseProvider(context)
        val sourceDb = provider.databaseFor(sourceInstanceId)
        val restoreDbDir = File(context.cacheDir, "restore-terms-${UUID.randomUUID()}").apply { mkdirs() }
        var stagedExport: NotebookBackupExport.StagedExport? = null
        try {
            val projectId = UUID.randomUUID().toString()
            val protocolId = UUID.randomUUID().toString()
            val localTermId = UUID.randomUUID().toString()
            sourceDb.projectDao().upsert(ProjectEntity(clientId = projectId, serverId = 101L, projectName = "LRRK2 study", createdAt = 1_700_000_000_000L))
            sourceDb.protocolDao().upsert(ProtocolEntity(protocolId, null, "Rab10 blot", null, true, true, 1_700_000_000_000L, 1_700_000_000_000L))
            val terms = sourceDb.transcriptionTermDao()
            terms.upsert(TranscriptionTermEntity(serverId = 701L, text = "RAB8A", spokenForm = "rab eight a", scope = "global", createdAt = 1L))
            terms.upsert(
                TranscriptionTermEntity(
                    serverId = 702L, text = "LRRK2", spokenForm = "lark two", scope = "project",
                    projectServerId = 101L, canEdit = false, pendingUpdate = true, createdAt = 2L
                )
            )
            terms.upsert(TranscriptionTermEntity(clientId = localTermId, text = "Superdex 75", scope = "protocol", protocolClientId = protocolId, createdAt = 3L))
            terms.upsert(TranscriptionTermEntity(text = "Orphan", scope = "project", projectClientId = UUID.randomUUID().toString(), createdAt = 4L))
            sourceDb.outboxDao().insert(
                OutboxEntity(
                    UUID.randomUUID().toString(),
                    OutboxOperationType.CREATE_TRANSCRIPTION_TERM.wireValue,
                    localTermId,
                    null,
                    "pending", 0, null, 1_700_000_002_000L, 1L
                )
            )

            stagedExport = NotebookBackupExport.prepareVerified(
                context = context,
                database = sourceDb,
                attachmentContextKey = PendingAnnotationFileStorage.contextKey(sourceInstanceId),
                allowLegacyAttachmentFallback = false,
                passphrase = "dictation terms passphrase",
                appVersion = "1.0.0",
                onStage = {}
            )
            val restored = NotebookBackupRestore.restore(
                context = context,
                backupFile = stagedExport.archiveFile,
                passphrase = "dictation terms passphrase",
                databaseDirectory = restoreDbDir
            )
            val pausedOp = restored.metadata.pausedPendingOperations.single()
            assertEquals("createTranscriptionTerm", pausedOp.operation)
            assertEquals(localTermId, pausedOp.relatedId)

            val restoredDb = Room.databaseBuilder(context, CupcakeDatabase::class.java, restored.databaseFile.absolutePath).build()
            try {
                val byText = restoredDb.transcriptionTermDao().all().associateBy { it.text }
                assertEquals(setOf("RAB8A", "LRRK2", "Superdex 75"), byText.keys)
                assertEquals("rab eight a", byText.getValue("RAB8A").spokenForm)
                assertEquals(701L, byText.getValue("RAB8A").serverId)
                assertEquals(projectId, byText.getValue("LRRK2").projectClientId)
                assertEquals(101L, byText.getValue("LRRK2").projectServerId)
                assertEquals(false, byText.getValue("LRRK2").canEdit)
                assertEquals(true, byText.getValue("LRRK2").pendingUpdate)
                assertEquals(localTermId, byText.getValue("Superdex 75").clientId)
                assertEquals(protocolId, byText.getValue("Superdex 75").protocolClientId)
                assertEquals(null, byText.getValue("Superdex 75").serverId)
            } finally {
                restoredDb.close()
            }
        } finally {
            stagedExport?.discard()
            sourceDb.close()
            context.deleteDatabase("cupcake-$sourceInstanceId.db")
            restoreDbDir.deleteRecursively()
        }
    }

    @Test
    fun restoresAppleExportedCrossPlatformBackupAndRejectsInvalidInputs() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val tempRoot = File(context.cacheDir, "restore-xplat-${UUID.randomUUID()}").apply { mkdirs() }
        val restoreDbDir = File(tempRoot, "databases").apply { mkdirs() }
        var restoredContextKey: String? = null
        try {
            val protoId = UUID.randomUUID().toString()
            val secId = UUID.randomUUID().toString()
            val stepId = UUID.randomUUID().toString()
            val sessId = UUID.randomUUID().toString()
            val photoId = UUID.randomUUID().toString()
            val sessionNoteId = UUID.randomUUID().toString()
            val instId = PortableInstrumentRecordV1.localId(300L)
            val usageId = UUID.randomUUID().toString()
            val photoBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 1, 2, 3)
            val jobId = UUID.randomUUID().toString()
            val textNoteId = UUID.randomUUID().toString()
            val audioNoteId = UUID.randomUUID().toString()
            val audioBytes = byteArrayOf(0, 0, 0, 0x18, 0x66, 0x74, 0x79, 0x70, 7, 7)

            val provFile = File(tempRoot, "prov.ndjson").apply {
                writeText("""{"id":"${PortableNotebookProvenanceRecordV1.canonicalId}","baseUrl":"https://apple-lab.example.org","username":"appleuser","isStaff":false}""" + "\n")
            }
            val protoFile = File(tempRoot, "proto.ndjson").apply {
                writeText("""{"id":"$protoId","title":"Apple Protocol","enabled":true,"isLocallyAuthored":true,"createdAtUnixMs":1700000000000,"updatedAtUnixMs":1700000000000,"source":{},"sections":[{"id":"$secId","order":0,"steps":[{"id":"$stepId","description":"Mix gently","order":0,"durationSeconds":90}]}]}""" + "\n")
            }
            val sessFile = File(tempRoot, "sess.ndjson").apply {
                writeText("""{"id":"$sessId","name":"Apple Bench Run","enabled":true,"status":"active","createdAtUnixMs":1700000000000,"protocolIds":["$protoId"],"source":{"protocolServerIds":[]}}""" + "\n")
            }
            val annFile = File(tempRoot, "ann.ndjson").apply {
                writeText(
                    """{"id":"$photoId","sessionId":"$sessId","stepId":"$stepId","annotationType":"image","text":"Apple step photo","order":0,"scratched":false,"createdAtUnixMs":1700000001000,"attachment":{"id":"$photoId","origin":"pendingLocal","fileExtension":"png"}}""" + "\n" +
                        """{"id":"$sessionNoteId","sessionId":"$sessId","annotationType":"text","text":"Apple session-level note","order":1,"scratched":false,"createdAtUnixMs":1700000002000}""" + "\n"
                )
            }
            val instFile = File(tempRoot, "inst.ndjson").apply {
                writeText("""{"id":"$instId","sourceServerId":"300","name":"Bench pH Meter","enabled":true,"acceptsBookings":true,"allowOverlappingBookings":false,"maintenanceOverdue":false}""" + "\n")
            }
            val usageFile = File(tempRoot, "usage.ndjson").apply {
                writeText("""{"id":"$usageId","instrumentId":"$instId","instrumentServerId":"300","instrumentName":"Bench pH Meter","timeStartedIso":"2026-12-13T10:00:00Z","description":"Calibration","approved":true,"maintenance":false}""" + "\n")
            }
            val maintFile = File(tempRoot, "maint.ndjson").apply {
                writeText("""{"id":"${UUID.randomUUID()}","sourceServerId":"901","instrumentId":"$instId","instrumentServerId":"300","instrumentName":"Bench pH Meter","maintenanceType":"calibration","status":"completed","isTemplate":false}""" + "\n")
            }
            val jobFile = File(tempRoot, "job.ndjson").apply {
                writeText("""{"id":"$jobId","sourceServerId":"406","jobName":"Apple run","jobType":"analysis","status":"draft","staffServerIds":[],"staffUsernames":["appleuser"],"canEditStaffOnlyColumns":false,"isLocallyAuthored":false,"ownerUsername":"appleuser","createdAtUnixMs":1700000000000,"updatedAtUnixMs":1700000000000}""" + "\n")
            }
            val jobNoteFile = File(tempRoot, "job-notes.ndjson").apply {
                writeText(
                    """{"id":"$textNoteId","sourceServerId":"81","sourceAnnotationServerId":"901","instrumentJobId":"$jobId","annotationType":"text","text":"Rack B","role":"user","order":0,"scratched":false,"transcribed":false,"canEdit":false,"canDelete":false,"createdAtUnixMs":1700000003000,"createdByUsername":"requester"}""" + "\n" +
                        """{"id":"$audioNoteId","instrumentJobId":"$jobId","annotationType":"audio","text":"","role":"staff","order":1,"scratched":false,"transcribed":true,"transcription":"WEBVTT","language":"fr","canEdit":true,"canDelete":true,"attachment":{"id":"$audioNoteId","origin":"pendingLocal","fileExtension":"m4a"},"createdAtUnixMs":1700000004000,"createdByUsername":"appleuser"}""" + "\n"
                )
            }
            val audioFile = File(tempRoot, "$audioNoteId.bin").apply { writeBytes(audioBytes) }
            val pendingFile = File(tempRoot, "pending.ndjson").apply {
                writeText(
                    """{"id":"${UUID.randomUUID()}","sourcePlatform":"apple","operation":"createStepImageAnnotation","targetKind":"local","relatedId":"$photoId","sourceState":"pending","dispatch":"paused","retryCount":0,"createdAtUnixMs":1700000001000,"sequence":"1"}""" + "\n" +
                        """{"id":"${UUID.randomUUID()}","sourcePlatform":"apple","operation":"createInstrumentJobFileNote","targetKind":"local","relatedId":"$audioNoteId","sourceState":"pending","dispatch":"paused","retryCount":0,"createdAtUnixMs":1700000004000,"sequence":"2"}""" + "\n"
                )
            }
            val photoFile = File(tempRoot, "$photoId.bin").apply { writeBytes(photoBytes) }

            val payload = File(tempRoot, "apple.payload")
            val backup = File(tempRoot, "apple.cupcakebackup")
            NotebookBackupPayload.write(
                NotebookBackupPayload.Metadata(NotebookBackupPayload.Platform.Apple, "1.0.0", "1.0.0", emptyList()),
                listOf(
                    NotebookBackupPayload.Source(NotebookBackupPayload.EntryKind.Records, "notebook_provenance", provFile),
                    NotebookBackupPayload.Source(NotebookBackupPayload.EntryKind.Records, "protocols", protoFile),
                    NotebookBackupPayload.Source(NotebookBackupPayload.EntryKind.Records, "sessions", sessFile),
                    NotebookBackupPayload.Source(NotebookBackupPayload.EntryKind.Records, "annotations", annFile),
                    NotebookBackupPayload.Source(NotebookBackupPayload.EntryKind.Records, "instruments", instFile),
                    NotebookBackupPayload.Source(NotebookBackupPayload.EntryKind.Records, "instrument_usages", usageFile),
                    NotebookBackupPayload.Source(NotebookBackupPayload.EntryKind.Records, "maintenance_logs", maintFile),
                    NotebookBackupPayload.Source(NotebookBackupPayload.EntryKind.Records, "instrument_jobs", jobFile),
                    NotebookBackupPayload.Source(NotebookBackupPayload.EntryKind.Records, "instrument_job_notes", jobNoteFile),
                    NotebookBackupPayload.Source(NotebookBackupPayload.EntryKind.Records, "pending_operations", pendingFile),
                    NotebookBackupPayload.Source(NotebookBackupPayload.EntryKind.Attachment, photoId, photoFile),
                    NotebookBackupPayload.Source(NotebookBackupPayload.EntryKind.Attachment, audioNoteId, audioFile)
                ),
                payload
            )
            NotebookBackupEnvelope.encrypt(payload, backup, "apple-to-android-pass")

            val restored = NotebookBackupRestore.restore(context, backup, "apple-to-android-pass", restoreDbDir)
            restoredContextKey = PendingAnnotationFileStorage.contextKey(restored.metadata.summary.storageKey)
            assertEquals(NotebookBackupPayload.Platform.Apple, restored.metadata.sourcePlatform)
            assertEquals("Restored apple-lab.example.org", restored.metadata.label)
            assertEquals(2, restored.metadata.pausedPendingOperations.size)
            assertEquals(2, restored.metadata.recordCounts["instrument_job_notes"])

            val db = Room.databaseBuilder(context, CupcakeDatabase::class.java, restored.databaseFile.absolutePath).build()
            try {
                assertTrue(db.outboxDao().fetchPending().isEmpty())
                assertEquals(1, db.sessionDao().all().size)
                assertEquals(2, db.stepAnnotationDao().all().size)
                val restoredBooking = db.bookingDao().all().single()
                assertTrue(restoredBooking.timeStarted > 0L)
                val restoredPhoto = db.stepAnnotationDao().getByClientId(photoId)!!
                val photoOnDisk = PendingAnnotationFileStorage(context).file(
                    restoredPhoto.pendingFileName!!,
                    restoredContextKey,
                    allowLegacyFallback = false
                )
                assertArrayEquals(photoBytes, photoOnDisk.readBytes())
                assertEquals("appleuser", db.jobDao().getByClientId(jobId)?.ownerUsername)
                val notes = db.jobNoteDao().forJob(jobId).sortedBy { it.order }
                assertEquals(listOf("user", "staff"), notes.map { it.role })
                assertEquals(81L, notes[0].serverId)
                assertEquals(901L, notes[0].annotationServerId)
                assertEquals("requester", notes[0].authorUsername)
                assertEquals(false, notes[0].canEdit)
                assertNull(notes[1].serverId)
                assertEquals("WEBVTT", notes[1].transcription)
                assertEquals("fr", notes[1].transcriptionLanguage)
                val audioOnDisk = PendingAnnotationFileStorage(context).file(notes[1].pendingFileName!!, restoredContextKey, allowLegacyFallback = false)
                assertArrayEquals(audioBytes, audioOnDisk.readBytes())
            } finally {
                db.close()
            }

            val emptyDir = File(tempRoot, "empty-reject-dir").apply { mkdirs() }
            val wrongPassError = runCatching {
                NotebookBackupRestore.restore(context, backup, "wrong-pass", emptyDir)
            }.exceptionOrNull()
            assertEquals(
                NotebookBackupRestore.Failure.AuthenticationFailed,
                (wrongPassError as? NotebookBackupRestore.RestoreException)?.failure
            )
            assertTrue(emptyDir.listFiles().orEmpty().isEmpty())

            val futureManifest = """{"entries":[],"metadata":{"appVersion":"2.0","excludedAttachments":[],"platform":"apple","schemaVersion":"2.0.0"},"recordSchemaVersion":2,"version":1}"""
                .encodeToByteArray()
            val futurePayload = File(tempRoot, "future.payload").apply {
                writeBytes(
                    "CUPPAY01".encodeToByteArray() +
                        ByteBuffer.allocate(4).putInt(futureManifest.size).array() +
                        futureManifest
                )
            }
            val futureBackup = File(tempRoot, "future.cupcakebackup")
            NotebookBackupEnvelope.encrypt(futurePayload, futureBackup, "pass")
            val versionError = runCatching {
                NotebookBackupRestore.restore(context, futureBackup, "pass", emptyDir)
            }.exceptionOrNull()
            assertEquals(
                NotebookBackupRestore.Failure.UnsupportedVersion,
                (versionError as? NotebookBackupRestore.RestoreException)?.failure
            )
            assertTrue(emptyDir.listFiles().orEmpty().isEmpty())
        } finally {
            restoredContextKey?.let { PendingAnnotationFileStorage(context).removeContext(it) }
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun bundlesPreDownloadedSyncedServerAttachmentsAndFallsBackToExcludedOnFailure() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val sourceInstanceId = "synced-dl-src-${UUID.randomUUID()}"
        val provider = CupcakeDatabaseProvider(context)
        val sourceDb = provider.databaseFor(sourceInstanceId)
        val sourceContextKey = PendingAnnotationFileStorage.contextKey(sourceInstanceId)
        val restoreDbDir = File(context.cacheDir, "restore-dl-${UUID.randomUUID()}").apply { mkdirs() }

        val protoId = UUID.randomUUID().toString()
        val secId = UUID.randomUUID().toString()
        val stepId = UUID.randomUUID().toString()
        val sessId = UUID.randomUUID().toString()
        val downloadableId = UUID.randomUUID().toString()
        val unavailableId = UUID.randomUUID().toString()
        val serverPhotoBytes = byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xaa.toByte(), 0xbb.toByte(), 0xff.toByte(), 0xd9.toByte())

        var stagedExport: NotebookBackupExport.StagedExport? = null
        var restoredContextKey: String? = null
        try {
            sourceDb.protocolDao().upsert(ProtocolEntity(protoId, 12L, "Prep", null, true, false, 1_700_000_000_000L, 1_700_000_000_000L))
            sourceDb.protocolSectionDao().upsert(ProtocolSectionEntity(secId, 21L, protoId, "S1", 0, null))
            sourceDb.protocolStepDao().upsert(ProtocolStepEntity(stepId, 31L, secId, "Step 1", 0, null))
            sourceDb.sessionDao().upsert(SessionEntity(sessId, 50L, "Synced Run", true, "active", listOf(12L), listOf(protoId), false, 1_700_000_000_000L))
            sourceDb.stepAnnotationDao().upsert(
                StepAnnotationEntity(downloadableId, 501L, sessId, stepId, "Downloaded photo", "image", null, "https://lab.example.org/501.jpg", null, false, 0, 1_700_000_001_000L)
            )
            sourceDb.stepAnnotationDao().upsert(
                StepAnnotationEntity(unavailableId, 502L, sessId, stepId, "Unavailable photo", "image", null, "https://lab.example.org/502.jpg", null, false, 1, 1_700_000_002_000L)
            )

            val candidates = NotebookBackupExport.syncedServerAttachments(sourceDb)
            assertEquals(2, candidates.size)

            var sawDownloadStage = false
            stagedExport = NotebookBackupExport.prepareVerified(
                context = context,
                database = sourceDb,
                attachmentContextKey = sourceContextKey,
                allowLegacyAttachmentFallback = false,
                passphrase = "synced-android-passphrase",
                appVersion = "1.0.0",
                serverAttachmentsToDownload = candidates,
                downloadServerAttachment = { candidate, target ->
                    if (candidate.clientId == downloadableId) {
                        target.writeBytes(serverPhotoBytes)
                    } else {
                        throw java.io.IOException("Simulated 404")
                    }
                },
                onStage = { stage ->
                    if (stage is NotebookBackupExport.Stage.DownloadingAttachments) {
                        sawDownloadStage = true
                    }
                }
            )
            assertTrue(sawDownloadStage)
            assertEquals(1, stagedExport.summary.downloadedServerAttachmentCount)
            assertEquals(1, stagedExport.summary.failedServerAttachmentCount)
            assertEquals(1, stagedExport.summary.attachmentEntryCount)
            assertEquals(1, stagedExport.summary.excludedAttachmentCount)

            val restored = NotebookBackupRestore.restore(context, stagedExport.archiveFile, "synced-android-passphrase", restoreDbDir)
            restoredContextKey = PendingAnnotationFileStorage.contextKey(restored.metadata.summary.storageKey)
            assertEquals(listOf(unavailableId), restored.metadata.excludedAttachmentIds)

            val restoredDb = Room.databaseBuilder(context, CupcakeDatabase::class.java, restored.databaseFile.absolutePath).build()
            try {
                val downloadedAnn = restoredDb.stepAnnotationDao().getByClientId(downloadableId)!!
                val unavailableAnn = restoredDb.stepAnnotationDao().getByClientId(unavailableId)!!
                val restoredFile = PendingAnnotationFileStorage(context).file(
                    downloadedAnn.pendingFileName!!,
                    restoredContextKey,
                    allowLegacyFallback = false
                )
                assertArrayEquals(serverPhotoBytes, restoredFile.readBytes())
                assertEquals(null, unavailableAnn.pendingFileName)
            } finally {
                restoredDb.close()
            }
        } finally {
            stagedExport?.discard()
            restoredContextKey?.let { PendingAnnotationFileStorage(context).removeContext(it) }
            sourceDb.close()
            context.deleteDatabase("cupcake-$sourceInstanceId.db")
            restoreDbDir.deleteRecursively()
        }
    }

    @Test
    fun recoversNotebookFromRecoveryZipWithAttachmentsAndPausedOutbox() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val sourceInstanceId = "zip-recover-src-${UUID.randomUUID()}"
        val provider = CupcakeDatabaseProvider(context)
        val sourceDb = provider.databaseFor(sourceInstanceId)
        val sourceContextKey = PendingAnnotationFileStorage.contextKey(sourceInstanceId)
        val storage = PendingAnnotationFileStorage(context)
        val restoreDbDir = File(context.cacheDir, "zip-recover-out-${UUID.randomUUID()}").apply { mkdirs() }

        val protoId = UUID.randomUUID().toString()
        val secId = UUID.randomUUID().toString()
        val stepId = UUID.randomUUID().toString()
        val sessId = UUID.randomUUID().toString()
        val photoId = UUID.randomUUID().toString()
        val photoBytes = byteArrayOf(0xff.toByte(), 0xd8.toByte(), 7, 8, 9, 0xff.toByte(), 0xd9.toByte())
        val photoFileName = storage.persist(photoBytes, photoId, "jpg", sourceContextKey)

        var zipFile: File? = null
        var restoredContextKey: String? = null
        try {
            sourceDb.instanceMetadataDao().upsert(
                InstanceMetadataEntity(id = 0, baseUrlString = "https://recover.example.org", username = "labuser", isForceOffline = false)
            )
            sourceDb.protocolDao().upsert(ProtocolEntity(protoId, 12L, "Recovery Proto", null, true, false, 1_700_000_000_000L, 1_700_000_000_000L))
            sourceDb.protocolSectionDao().upsert(ProtocolSectionEntity(secId, 21L, protoId, "S1", 0, null))
            sourceDb.protocolStepDao().upsert(ProtocolStepEntity(stepId, 31L, secId, "Step 1", 0, null))
            sourceDb.sessionDao().upsert(SessionEntity(sessId, 50L, "Recovery Session", true, "active", listOf(12L), listOf(protoId), false, 1_700_000_000_000L))
            sourceDb.stepAnnotationDao().upsert(
                StepAnnotationEntity(photoId, null, sessId, stepId, "Recovered photo", "image", photoFileName, null, null, false, 0, 1_700_000_001_000L)
            )
            sourceDb.outboxDao().insert(
                OutboxEntity(UUID.randomUUID().toString(), OutboxOperationType.CREATE_FILE_ANNOTATION.wireValue, photoId, null, "pending", 0, null, 1_700_000_002_000L, 1L)
            )
            sourceDb.close()

            val staged = NotebookRecoveryArchive.stage(context, context.getDatabasePath("cupcake-$sourceInstanceId.db"))
            zipFile = NotebookRecoveryArchive.compress(staged, context.cacheDir)

            val recovered = NotebookRecoveryImport.recover(context, zipFile, restoreDbDir)
            restoredContextKey = PendingAnnotationFileStorage.contextKey(recovered.metadata.summary.storageKey)

            assertEquals("Recovered recover.example.org", recovered.metadata.label)
            assertEquals("https://recover.example.org", recovered.metadata.sourceBaseUrl)
            assertEquals(1, recovered.metadata.pausedPendingOperations.size)

            storage.removeContext(sourceContextKey)

            val recoveredDb = Room.databaseBuilder(context, CupcakeDatabase::class.java, recovered.databaseFile.absolutePath).build()
            try {
                assertTrue(recoveredDb.outboxDao().fetchPending().isEmpty())
                assertEquals(1, recoveredDb.sessionDao().all().size)
                assertEquals(1, recoveredDb.protocolDao().allWithSectionsAndSteps().size)
                assertTrue(recoveredDb.instanceMetadataDao().get()!!.isForceOffline)
                val ann = recoveredDb.stepAnnotationDao().getByClientId(photoId)!!
                val recoveredPhoto = storage.file(ann.pendingFileName!!, restoredContextKey, allowLegacyFallback = false)
                assertArrayEquals(photoBytes, recoveredPhoto.readBytes())
            } finally {
                recoveredDb.close()
            }
        } finally {
            zipFile?.delete()
            storage.removeContext(sourceContextKey)
            restoredContextKey?.let(storage::removeContext)
            context.deleteDatabase("cupcake-$sourceInstanceId.db")
            restoreDbDir.deleteRecursively()
        }
    }

    @Test
    fun restoresBundledTutorialSeedV1() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val storage = PendingAnnotationFileStorage(context)
        val restoreDbDir = File(context.cacheDir, "tutorial-seed-test-${UUID.randomUUID()}").apply { mkdirs() }
        val seedFile = File(restoreDbDir, "tutorial-seed-v1.cupcakebackup")
        var restoredContextKey: String? = null
        try {
            context.assets.open("tutorial/tutorial-seed-v1.cupcakebackup").use { input ->
                seedFile.outputStream().use { output -> input.copyTo(output) }
            }
            val restored = NotebookBackupRestore.restore(
                context = context,
                backupFile = seedFile,
                passphrase = "cupcake-tutorial-seed-v1",
                databaseDirectory = restoreDbDir,
                label = "Tutorial Seed"
            )
            restoredContextKey = PendingAnnotationFileStorage.contextKey(restored.metadata.summary.storageKey)

            assertTrue(restored.metadata.pausedPendingOperations.isEmpty())
            assertTrue(restored.metadata.excludedAttachmentIds.isEmpty())

            val db = Room.databaseBuilder(context, CupcakeDatabase::class.java, restored.databaseFile.absolutePath).build()
            try {
                val protocols = db.protocolDao().allWithSectionsAndSteps()
                assertEquals(1, protocols.size)
                assertEquals("11111111-0000-4000-8000-000000000001", protocols.first().protocol.clientId)
                assertEquals(null, protocols.first().protocol.serverId)
                assertEquals(10, protocols.first().sections.size)
                assertEquals(70, protocols.first().sections.sumOf { it.steps.size })

                assertEquals(3, db.storageLocationDao().getAll().size)
                assertEquals(5, db.instrumentDao().all().size)
                assertEquals(14, db.storedReagentDao().getAll().size)
                assertTrue(db.storedReagentDao().getAll().all { it.serverId == null })
                assertEquals(1, db.reagentActionDao().all().size)
                assertEquals(24, db.stepReagentDao().all().size)
                assertTrue(db.stepReagentDao().all().any { it.scalable })
                assertEquals(1, db.sessionDao().all().size)
                assertEquals(null, db.sessionDao().all().first().serverId)
                val annotations = db.stepAnnotationDao().all()
                assertEquals(3, annotations.size)
                assertEquals(1, db.timeKeeperDao().all().size)
                assertEquals(1, db.projectDao().all().size)
                assertEquals(null, db.projectDao().all().first().serverId)
                assertEquals(1, db.jobDao().all().size)
                assertEquals(null, db.jobDao().all().first().serverId)
                assertEquals("44444444-0000-4000-8000-000000000001", db.jobDao().all().first().projectClientId)

                val imageAnn = annotations.first { it.annotationType == "image" }
                val audioAnn = annotations.first { it.annotationType == "audio" }
                val imageFile = storage.file(imageAnn.pendingFileName!!, restoredContextKey!!, allowLegacyFallback = false)
                val audioFile = storage.file(audioAnn.pendingFileName!!, restoredContextKey!!, allowLegacyFallback = false)
                assertTrue(imageFile.exists() && imageFile.length() > 0L)
                assertTrue(audioFile.exists() && audioFile.length() > 0L)
            } finally {
                db.close()
            }
        } finally {
            restoredContextKey?.let(storage::removeContext)
            restoreDbDir.deleteRecursively()
        }
    }

    @Test
    fun exportsAndRestoresBenchChecklistProgressAndDropsUnknownIdentifiers() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val sourceInstanceId = "checklist-src-${UUID.randomUUID()}"
        val provider = CupcakeDatabaseProvider(context)
        val sourceDb = provider.databaseFor(sourceInstanceId)
        val sourceContextKey = PendingAnnotationFileStorage.contextKey(sourceInstanceId)
        val checklistStore = BenchChecklistStore(context)
        val storage = PendingAnnotationFileStorage(context)
        val restoreDbDir = File(context.cacheDir, "checklist-restore-${UUID.randomUUID()}").apply { mkdirs() }

        val protocolId = UUID.randomUUID().toString()
        val sectionId = UUID.randomUUID().toString()
        val stepId = UUID.randomUUID().toString()
        val strayStepId = UUID.randomUUID().toString()
        val stepReagentId = UUID.randomUUID().toString()
        val strayReagentId = UUID.randomUUID().toString()
        val sessionId = UUID.randomUUID().toString()

        var stagedExport: NotebookBackupExport.StagedExport? = null
        var restoredContextKey: String? = null
        try {
            sourceDb.protocolDao().upsert(ProtocolEntity(protocolId, null, "Prep", "Desc", true, true, 1_700_000_000_000L, 1_700_000_000_000L))
            sourceDb.protocolSectionDao().upsert(ProtocolSectionEntity(sectionId, null, protocolId, "Sec 1", 0, null))
            sourceDb.protocolStepDao().upsert(ProtocolStepEntity(stepId, null, sectionId, "Mix", 0, null))
            sourceDb.stepReagentDao().upsert(StepReagentEntity(stepReagentId, null, stepId, null, "Tris", "mL", 5.0, false, 1.0))
            sourceDb.sessionDao().upsert(SessionEntity(sessionId, null, "Run 1", true, "active", emptyList(), listOf(protocolId), true, 1_700_000_000_000L))

            checklistStore.setStepCompleted(sourceContextKey, sessionId, stepId, true)
            checklistStore.setStepCompleted(sourceContextKey, sessionId, strayStepId, true)
            checklistStore.setReagentCompleted(sourceContextKey, sessionId, stepReagentId, true)
            checklistStore.setReagentCompleted(sourceContextKey, sessionId, strayReagentId, true)

            stagedExport = NotebookBackupExport.prepareVerified(
                context = context,
                database = sourceDb,
                attachmentContextKey = sourceContextKey,
                allowLegacyAttachmentFallback = false,
                passphrase = "checklist-passphrase",
                appVersion = "1.3.0",
                onStage = {}
            )

            val restored = NotebookBackupRestore.restore(
                context = context,
                backupFile = stagedExport.archiveFile,
                passphrase = "checklist-passphrase",
                databaseDirectory = restoreDbDir,
                checklistStore = checklistStore
            )
            restoredContextKey = PendingAnnotationFileStorage.contextKey(restored.metadata.summary.storageKey)

            val restoredProgress = checklistStore.currentForSession(restoredContextKey, sessionId)
            assertTrue(restoredProgress.isStepCompleted(stepId))
            assertTrue(!restoredProgress.isStepCompleted(strayStepId))
            assertTrue(restoredProgress.isReagentCompleted(stepReagentId))
            assertTrue(!restoredProgress.isReagentCompleted(strayReagentId))
        } finally {
            stagedExport?.discard()
            checklistStore.clearContext(sourceContextKey)
            restoredContextKey?.let {
                checklistStore.clearContext(it)
                storage.removeContext(it)
            }
            provider.deleteNotebookFiles(sourceInstanceId)
            restoreDbDir.deleteRecursively()
        }
    }

    @Test
    fun exportsAndRestoresBulkMetadataEditAndPausedOperation() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val sourceInstanceId = "bulk-meta-src-${UUID.randomUUID()}"
        val provider = CupcakeDatabaseProvider(context)
        val sourceDb = provider.databaseFor(sourceInstanceId)
        val sourceContextKey = PendingAnnotationFileStorage.contextKey(sourceInstanceId)
        val restoreDbDir = File(context.cacheDir, "bulk-meta-restore-${UUID.randomUUID()}").apply { mkdirs() }
        val storage = PendingAnnotationFileStorage(context)

        val expectedTimestamp = "2026-12-26T10:00:00.000000Z"
        val updates = listOf(
            BulkSampleValueEntry(1, "Mus musculus"),
            BulkSampleValueEntry(2, "Mus musculus"),
            BulkSampleValueEntry(3, "Rattus norvegicus")
        )
        var stagedExport: NotebookBackupExport.StagedExport? = null
        var restoredContextKey: String? = null
        try {
            val tableDto = MetadataTableDto(
                id = 400L,
                name = "SDRF Table",
                sampleCount = 4,
                canEdit = true,
                columns = listOf(
                    MetadataColumnDto(
                        id = 401L,
                        name = "characteristics[organism]",
                        type = "characteristics",
                        columnPosition = 0,
                        value = "Homo sapiens",
                        modifiers = listOf(
                            MetadataColumnModifierDto("1-2", "Mus musculus"),
                            MetadataColumnModifierDto("3", "Rattus norvegicus")
                        ),
                        updatedAt = expectedTimestamp
                    )
                )
            )
            sourceDb.cachedMetadataTableDao().upsert(
                CachedMetadataTableEntity(MetadataTableCacheStore.tableKey(400L), 400L, json.encodeToString(tableDto))
            )
            val bulkPayload = QueuedBulkMetadataColumnValuesPayload(
                scope = MetadataTableCacheStore.SCOPE_TABLE,
                ownerServerId = 400L,
                columnId = 401L,
                updates = updates,
                expectedUpdatedAt = expectedTimestamp
            )
            sourceDb.outboxDao().insert(
                OutboxEntity(
                    id = UUID.randomUUID().toString(),
                    operationType = OutboxOperationType.BULK_UPDATE_METADATA_COLUMN_VALUES.wireValue,
                    relatedClientId = UUID.randomUUID().toString(),
                    payloadJson = json.encodeToString(bulkPayload),
                    status = "pending",
                    retryCount = 0,
                    lastError = null,
                    createdAt = 1_700_000_000_000L,
                    sequence = 1L
                )
            )

            stagedExport = NotebookBackupExport.prepareVerified(
                context = context,
                database = sourceDb,
                attachmentContextKey = sourceContextKey,
                allowLegacyAttachmentFallback = false,
                passphrase = "bulk-meta-passphrase",
                appVersion = "1.5.0",
                onStage = {}
            )

            val restored = NotebookBackupRestore.restore(
                context = context,
                backupFile = stagedExport.archiveFile,
                passphrase = "bulk-meta-passphrase",
                databaseDirectory = restoreDbDir
            )
            restoredContextKey = PendingAnnotationFileStorage.contextKey(restored.metadata.summary.storageKey)

            val pausedOp = restored.metadata.pausedPendingOperations.single {
                it.operation == "bulkUpdateMetadataColumnValues"
            }
            val decodedPayload = json.decodeFromString<QueuedBulkMetadataColumnValuesPayload>(
                kotlin.io.encoding.Base64.decode(pausedOp.payloadBase64!!).decodeToString()
            )
            assertEquals(401L, decodedPayload.columnId)
            assertEquals(400L, decodedPayload.ownerServerId)
            assertEquals(expectedTimestamp, decodedPayload.expectedUpdatedAt)
            assertEquals(updates, decodedPayload.updates)

            val restoredDb = Room.databaseBuilder(context, CupcakeDatabase::class.java, restored.databaseFile.absolutePath).build()
            try {
                val restoredTable = json.decodeFromString<MetadataTableDto>(
                    restoredDb.cachedMetadataTableDao().getAll().single().payloadJson
                )
                val restoredCol = restoredTable.columns.single()
                assertEquals(
                    listOf(
                        MetadataColumnModifierDto("1-2", "Mus musculus"),
                        MetadataColumnModifierDto("3", "Rattus norvegicus")
                    ),
                    restoredCol.modifiers
                )
            } finally {
                restoredDb.close()
            }
        } finally {
            stagedExport?.discard()
            restoredContextKey?.let(storage::removeContext)
            provider.deleteNotebookFiles(sourceInstanceId)
            restoreDbDir.deleteRecursively()
        }
    }
}
