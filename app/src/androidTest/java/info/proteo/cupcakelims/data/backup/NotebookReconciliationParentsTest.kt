package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.project.data.ProjectEntity
import info.proteo.cupcakelims.data.db.InstanceMetadataEntity
import info.proteo.cupcakelims.metadata.data.FavouriteMetadataOptionEntity
import info.proteo.cupcakelims.instrument.data.BookingEntity
import info.proteo.cupcakelims.instrument.data.InstrumentEntity
import info.proteo.cupcakelims.storage.data.ReagentActionEntity
import info.proteo.cupcakelims.storage.data.StoredReagentEntity
import info.proteo.cupcakelims.storage.data.StorageLocationEntity
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.bench.data.BenchChecklistStore
import info.proteo.cupcakelims.protocol.data.ProtocolStepEntity
import info.proteo.cupcakelims.protocol.data.ProtocolSectionEntity
import info.proteo.cupcakelims.protocol.data.ProtocolEntity
import info.proteo.cupcakelims.protocol.data.StepReagentEntity
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import info.proteo.cupcakelims.data.db.CupcakeDatabase
import info.proteo.cupcakelims.data.sync.OutboxOperationType
import info.proteo.cupcakelims.session.data.SessionEntity
import info.proteo.cupcakelims.session.data.StepAnnotationEntity
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotebookReconciliationParentsTest {
    private lateinit var db: CupcakeDatabase

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, CupcakeDatabase::class.java).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun findsTheServerRecordsEachChangeBelongsTo() = runBlocking {
        val shared = SessionEntity(clientId = UUID.randomUUID().toString(), serverId = 501, name = "Shared", createdAt = 0)
        val created = SessionEntity(clientId = UUID.randomUUID().toString(), name = "New", protocolServerIds = listOf(77L, 78L), createdAt = 0)
        val local = SessionEntity(clientId = UUID.randomUUID().toString(), name = "Local", createdAt = 0)
        listOf(shared, created, local).forEach { db.sessionDao().upsert(it) }
        val note = StepAnnotationEntity(
            clientId = UUID.randomUUID().toString(),
            sessionClientId = shared.clientId,
            stepClientId = UUID.randomUUID().toString(),
            annotationText = "note",
            createdAt = 0
        )
        val localNote = note.copy(clientId = UUID.randomUUID().toString(), sessionClientId = local.clientId)
        db.stepAnnotationDao().upsert(note)
        db.stepAnnotationDao().upsert(localNote)

        fun row(id: String, type: OutboxOperationType, related: String) =
            ReconciliationCandidateRow(id, type.wireValue, "local", related, "pending", ReconciliationDisposition.Ready, "")
        val parents = NotebookReconciliation.serverParents(
            db,
            listOf(
                row("note", OutboxOperationType.CREATE_TEXT_ANNOTATION, note.clientId),
                row("session", OutboxOperationType.CREATE_SESSION, created.clientId),
                row("local", OutboxOperationType.CREATE_TEXT_ANNOTATION, localNote.clientId)
            )
        )

        assertEquals(listOf(NotebookReconciliation.ServerParent("session", 501, needsChange = true)), parents["note"])
        assertEquals(
            listOf(
                NotebookReconciliation.ServerParent("protocol", 77, needsChange = false),
                NotebookReconciliation.ServerParent("protocol", 78, needsChange = false)
            ),
            parents["session"]
        )
        assertNull(parents["local"])
    }

    @Test
    fun aRefusedChangeMovedBackCanBeRelinkedAndAppliedAgain() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val restoredName = "cupcake-move-back-test-${UUID.randomUUID()}.db"
        val restoredFile = context.getDatabasePath(restoredName)
        val restoredDb = Room.databaseBuilder(context, CupcakeDatabase::class.java, restoredFile.absolutePath).build()
        val protocolId = UUID.randomUUID().toString()
        val sectionId = UUID.randomUUID().toString()
        val stepId = UUID.randomUUID().toString()
        val goneSession = UUID.randomUUID().toString()
        val sameProtocolSession = UUID.randomUUID().toString()
        val noteId = UUID.randomUUID().toString()
        try {
            for (database in listOf(restoredDb, db)) {
                database.protocolDao().upsert(ProtocolEntity(clientId = protocolId, serverId = 9, protocolTitle = "Lysis", createdAt = 0, updatedAt = 0))
                database.protocolSectionDao().upsert(ProtocolSectionEntity(clientId = sectionId, serverId = 19, protocolClientId = protocolId))
                database.protocolStepDao().upsert(ProtocolStepEntity(clientId = stepId, serverId = 29, sectionClientId = sectionId, stepDescription = "Spin"))
            }
            restoredDb.sessionDao().upsert(SessionEntity(clientId = goneSession, serverId = 501, name = "Gone", protocolServerIds = listOf(9L), createdAt = 0))
            restoredDb.stepAnnotationDao().upsert(
                StepAnnotationEntity(clientId = noteId, sessionClientId = goneSession, stepClientId = stepId, annotationText = "Pellet looked small", createdAt = 0)
            )
            db.sessionDao().upsert(SessionEntity(clientId = goneSession, serverId = 501, name = "Gone", protocolServerIds = listOf(9L), createdAt = 0))
            db.sessionDao().upsert(SessionEntity(clientId = sameProtocolSession, serverId = 600, name = "Run 2", protocolServerIds = listOf(9L), createdAt = 0))
            db.sessionDao().upsert(SessionEntity(clientId = UUID.randomUUID().toString(), serverId = 700, name = "Unrelated", protocolServerIds = listOf(3L), createdAt = 0))

            val noteOp = PortablePendingOperationV1(
                id = UUID.randomUUID().toString(),
                sourcePlatform = NotebookBackupPayload.Platform.Android,
                operation = OutboxOperationType.CREATE_TEXT_ANNOTATION.wireValue,
                targetKind = PortablePendingOperationV1.TargetKind.Local,
                relatedId = noteId,
                sourceState = PortablePendingOperationV1.SourceState.Pending,
                dispatch = PortablePendingOperationV1.Dispatch.Paused,
                retryCount = 0,
                createdAtUnixMs = 0,
                sequence = "1"
            )
            val metadata = RestoredNotebookMetadata(
                id = UUID.randomUUID().toString(),
                label = "Restored",
                databaseFileName = restoredName,
                restoredAtEpochMillis = 0,
                sourcePlatform = NotebookBackupPayload.Platform.Android,
                sourceAppVersion = "1.0.0",
                sourceSchemaVersion = "25",
                sourceBaseUrl = "https://lab.example.org",
                sourceUsername = "jane.doe",
                pausedPendingOperations = listOf(noteOp)
            )
            metadata.save(restoredFile)
            val target = KnownInstance(id = UUID.randomUUID().toString(), label = "Lab", baseUrl = "https://lab.example.org", lastUsername = "jane.doe")
            val gone = NotebookReconciliation.ServerParent("session", 501, needsChange = true)

            val first = NotebookReconciliation.apply(context, metadata, restoredFile, restoredDb, target, db, approvedOperationIds = setOf(noteOp.id))
            assertEquals(listOf(noteOp.id), first.enqueuedOperationIds)
            assertEquals(0, RestoredNotebookMetadata.load(restoredFile)!!.pausedPendingOperations.size)
            db.outboxDao().delete(noteOp.id)

            val movedBack = NotebookReconciliation.moveBack(listOf(noteOp), metadata, restoredFile)
            assertEquals(listOf(noteOp.id), movedBack.pausedPendingOperations.map { it.id })
            assertEquals(1, movedBack.recordCounts["pending_operations"])
            assertEquals(listOf(noteOp.id), RestoredNotebookMetadata.load(restoredFile)!!.pausedPendingOperations.map { it.id })
            assertEquals(1, NotebookReconciliation.moveBack(listOf(noteOp), metadata, restoredFile).pausedPendingOperations.size)

            val blocked = NotebookReconciliation.evaluate(context, movedBack, restoredDb, target, db, parentBlockReasons = mapOf(noteOp.id to "gone"))
            val options = NotebookReconciliation.relinkOptions(blocked.candidates.single(), gone, restoredDb, db)
            assertEquals(listOf(600L), options.map { it.parent.id })
            val relink = NotebookReconciliation.Relink(sameProtocolSession, options.single().parent, "Run 2", gone)
            val second = NotebookReconciliation.apply(
                context, movedBack, restoredFile, restoredDb, target, db,
                approvedOperationIds = setOf(noteOp.id),
                relinks = mapOf(noteOp.id to relink)
            )
            assertEquals(listOf(noteOp.id), second.enqueuedOperationIds)
            assertEquals(0, RestoredNotebookMetadata.load(restoredFile)!!.pausedPendingOperations.size)
            val notes = db.stepAnnotationDao().all().filter { it.clientId == noteId }
            assertEquals(1, notes.size)
            assertEquals(sameProtocolSession, notes.single().sessionClientId)
            assertEquals(listOf(noteOp.id), db.outboxDao().fetchAll().map { it.id })
        } finally {
            restoredDb.close()
            context.deleteDatabase(restoredName)
        }
    }

    @Test
    fun relinksANoteFromAGoneSessionToAnotherSessionOfTheSameProtocol() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val restoredName = "cupcake-relink-test-${UUID.randomUUID()}.db"
        val restoredFile = context.getDatabasePath(restoredName)
        val restoredDb = Room.databaseBuilder(context, CupcakeDatabase::class.java, restoredFile.absolutePath).build()
        val protocolId = UUID.randomUUID().toString()
        val sectionId = UUID.randomUUID().toString()
        val stepId = UUID.randomUUID().toString()
        val goneSession = UUID.randomUUID().toString()
        val sameProtocolSession = UUID.randomUUID().toString()
        val noteId = UUID.randomUUID().toString()
        try {
            for (database in listOf(restoredDb, db)) {
                database.protocolDao().upsert(ProtocolEntity(clientId = protocolId, serverId = 9, protocolTitle = "Lysis", createdAt = 0, updatedAt = 0))
                database.protocolSectionDao().upsert(ProtocolSectionEntity(clientId = sectionId, serverId = 19, protocolClientId = protocolId))
                database.protocolStepDao().upsert(ProtocolStepEntity(clientId = stepId, serverId = 29, sectionClientId = sectionId, stepDescription = "Spin"))
            }
            restoredDb.sessionDao().upsert(SessionEntity(clientId = goneSession, serverId = 501, name = "Gone", protocolServerIds = listOf(9L), createdAt = 0))
            restoredDb.stepAnnotationDao().upsert(
                StepAnnotationEntity(clientId = noteId, sessionClientId = goneSession, stepClientId = stepId, annotationText = "Pellet looked small", createdAt = 0)
            )
            db.sessionDao().upsert(SessionEntity(clientId = sameProtocolSession, serverId = 600, name = "Run 2", protocolServerIds = listOf(9L), createdAt = 0))
            db.sessionDao().upsert(SessionEntity(clientId = UUID.randomUUID().toString(), serverId = 700, name = "Unrelated", protocolServerIds = listOf(3L), createdAt = 0))

            val noteOp = PortablePendingOperationV1(
                id = UUID.randomUUID().toString(),
                sourcePlatform = NotebookBackupPayload.Platform.Android,
                operation = OutboxOperationType.CREATE_TEXT_ANNOTATION.wireValue,
                targetKind = PortablePendingOperationV1.TargetKind.Local,
                relatedId = noteId,
                sourceState = PortablePendingOperationV1.SourceState.Pending,
                dispatch = PortablePendingOperationV1.Dispatch.Paused,
                retryCount = 0,
                createdAtUnixMs = 0,
                sequence = "1"
            )
            val metadata = RestoredNotebookMetadata(
                id = UUID.randomUUID().toString(),
                label = "Restored",
                databaseFileName = restoredName,
                restoredAtEpochMillis = 0,
                sourcePlatform = NotebookBackupPayload.Platform.Android,
                sourceAppVersion = "1.0.0",
                sourceSchemaVersion = "25",
                sourceBaseUrl = "https://lab.example.org",
                sourceUsername = "jane.doe",
                pausedPendingOperations = listOf(noteOp)
            )
            metadata.save(restoredFile)
            val target = KnownInstance(id = UUID.randomUUID().toString(), label = "Lab", baseUrl = "https://lab.example.org", lastUsername = "jane.doe")
            val gone = NotebookReconciliation.ServerParent("session", 501, needsChange = true)

            val blocked = NotebookReconciliation.evaluate(context, metadata, restoredDb, target, db, parentBlockReasons = mapOf(noteOp.id to "gone"))
            assertEquals(ReconciliationDisposition.BlockedParentUnavailable, blocked.candidates.single().disposition)

            val options = NotebookReconciliation.relinkOptions(blocked.candidates.single(), gone, restoredDb, db)
            assertEquals(listOf(600L), options.map { it.parent.id })
            assertEquals(
                emptyList<NotebookReconciliation.RelinkOption>(),
                NotebookReconciliation.confirmedRelinkOptions(options, listOf(ResourceAvailabilityDto("session", 600, "available", canChange = false)))
            )

            val relink = NotebookReconciliation.Relink(sameProtocolSession, options.single().parent, "Run 2", gone)
            val relinked = NotebookReconciliation.evaluate(context, metadata, restoredDb, target, db, relinks = mapOf(noteOp.id to relink))
            assertEquals(ReconciliationDisposition.Ready, relinked.candidates.single().disposition)
            assertEquals("Moves to Run 2.", relinked.candidates.single().reason)

            val result = NotebookReconciliation.apply(
                context, metadata, restoredFile, restoredDb, target, db,
                approvedOperationIds = setOf(noteOp.id),
                relinks = mapOf(noteOp.id to relink)
            )
            assertEquals(1, result.enqueuedOperationCount)
            assertEquals(1, result.relinkedOperationCount)
            val note = db.stepAnnotationDao().all().single { it.clientId == noteId }
            assertEquals(sameProtocolSession, note.sessionClientId)
            assertEquals(stepId, note.stepClientId)
        } finally {
            restoredDb.close()
            context.deleteDatabase(restoredName)
        }
    }

    @Test
    fun recreatesADeletedSessionOwnedByTheBackupAccountForItsNotes() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val restoredName = "cupcake-recreate-test-${UUID.randomUUID()}.db"
        val restoredFile = context.getDatabasePath(restoredName)
        val restoredDb = Room.databaseBuilder(context, CupcakeDatabase::class.java, restoredFile.absolutePath).build()
        val protocolId = UUID.randomUUID().toString()
        val sectionId = UUID.randomUUID().toString()
        val stepId = UUID.randomUUID().toString()
        val goneSession = UUID.randomUUID().toString()
        val noteId = UUID.randomUUID().toString()
        try {
            for (database in listOf(restoredDb, db)) {
                database.protocolDao().upsert(ProtocolEntity(clientId = protocolId, serverId = 9, protocolTitle = "Lysis", createdAt = 0, updatedAt = 0))
                database.protocolSectionDao().upsert(ProtocolSectionEntity(clientId = sectionId, serverId = 19, protocolClientId = protocolId))
                database.protocolStepDao().upsert(ProtocolStepEntity(clientId = stepId, serverId = 29, sectionClientId = sectionId, stepDescription = "Spin"))
            }
            restoredDb.instanceMetadataDao().upsert(InstanceMetadataEntity(currentUserId = 42, username = "jane.doe"))
            restoredDb.sessionDao().upsert(
                SessionEntity(
                    clientId = goneSession, serverId = 501, name = "Digest", enabled = true, status = "active",
                    protocolServerIds = listOf(9L), protocolClientIds = listOf(protocolId), createdAt = 0, projectIds = listOf(77L, 88L)
                )
            )
            restoredDb.stepAnnotationDao().upsert(
                StepAnnotationEntity(clientId = noteId, sessionClientId = goneSession, stepClientId = stepId, annotationText = "Pellet looked small", createdAt = 0)
            )
            db.projectDao().upsert(ProjectEntity(clientId = UUID.randomUUID().toString(), serverId = 77, projectName = "Kinase screen", createdAt = 0))

            val noteOp = PortablePendingOperationV1(
                id = UUID.randomUUID().toString(),
                sourcePlatform = NotebookBackupPayload.Platform.Android,
                operation = OutboxOperationType.CREATE_TEXT_ANNOTATION.wireValue,
                targetKind = PortablePendingOperationV1.TargetKind.Local,
                relatedId = noteId,
                sourceState = PortablePendingOperationV1.SourceState.Pending,
                dispatch = PortablePendingOperationV1.Dispatch.Paused,
                retryCount = 0,
                createdAtUnixMs = 0,
                sequence = "1"
            )
            val metadata = RestoredNotebookMetadata(
                id = UUID.randomUUID().toString(),
                label = "Restored",
                databaseFileName = restoredName,
                restoredAtEpochMillis = 0,
                sourcePlatform = NotebookBackupPayload.Platform.Android,
                sourceAppVersion = "1.0.0",
                sourceSchemaVersion = "25",
                sourceBaseUrl = "https://lab.example.org",
                sourceUsername = "jane.doe",
                pausedPendingOperations = listOf(noteOp)
            )
            metadata.save(restoredFile)
            val target = KnownInstance(id = UUID.randomUUID().toString(), label = "Lab", baseUrl = "https://lab.example.org", lastUsername = "jane.doe")
            val gone = NotebookReconciliation.ServerParent("session", 501, needsChange = true)
            val blocked = NotebookReconciliation.evaluate(context, metadata, restoredDb, target, db, parentBlockReasons = mapOf(noteOp.id to "gone"))

            val options = NotebookReconciliation.relinkOptions(blocked.candidates.single(), gone, restoredDb, db, restoredKey = "restored-1")
            val recreate = options.single()
            assertEquals("New Session: Digest (Recovered from backup)", recreate.label)
            assertEquals(listOf(NotebookReconciliation.ServerParent("protocol", 9, false)), recreate.checkedParents)
            val liveProtocol = ResourceAvailabilityDto("protocol", 9, "available")
            assertEquals(options, NotebookReconciliation.confirmedRelinkOptions(options, listOf(liveProtocol, ResourceAvailabilityDto("session", 501, "deleted", ownerId = 42))))
            assertEquals(emptyList<NotebookReconciliation.RelinkOption>(), NotebookReconciliation.confirmedRelinkOptions(options, listOf(liveProtocol, ResourceAvailabilityDto("session", 501, "deleted", ownerId = 7))))
            assertEquals(emptyList<NotebookReconciliation.RelinkOption>(), NotebookReconciliation.confirmedRelinkOptions(options, listOf(liveProtocol)))
            assertEquals(options, NotebookReconciliation.confirmedRelinkOptions(options, listOf(liveProtocol), ownerMustBeConfirmed = false))
            assertEquals(
                recreate.recreation,
                NotebookReconciliation.relinkOptions(blocked.candidates.single(), gone, restoredDb, db, restoredKey = "restored-1").single().recreation
            )

            val recreation = recreate.recreation!!
            val relink = NotebookReconciliation.Relink(recreate.parentClientId, recreate.parent, recreate.label, gone, recreation)
            val plan = NotebookReconciliation.evaluate(context, metadata, restoredDb, target, db, relinks = mapOf(noteOp.id to relink))
            assertEquals(listOf(recreation.operationId, noteOp.id), plan.candidates.map { it.id })
            assertEquals(listOf(ReconciliationDisposition.Ready, ReconciliationDisposition.Ready), plan.candidates.map { it.disposition })

            val otherAccount = target.copy(lastUsername = "john.doe")
            val pending = NotebookReconciliation.evaluate(context, metadata, restoredDb, otherAccount, db, relinks = mapOf(noteOp.id to relink))
            assertEquals(setOf(recreation.operationId, noteOp.id), NotebookReconciliation.operationsNeedingAccountApproval(pending).map { it.id }.toSet())
            val onlyNote = NotebookReconciliation.evaluate(
                context, metadata, restoredDb, otherAccount, db, accountApprovedOperationIds = setOf(noteOp.id), relinks = mapOf(noteOp.id to relink)
            )
            assertEquals(
                listOf(ReconciliationDisposition.BlockedAccountApproval, ReconciliationDisposition.BlockedParentUnavailable),
                onlyNote.candidates.map { it.disposition }
            )

            val withoutSession = NotebookReconciliation.apply(
                context, metadata, restoredFile, restoredDb, target, db,
                approvedOperationIds = setOf(noteOp.id),
                relinks = mapOf(noteOp.id to relink)
            )
            assertEquals(0, withoutSession.enqueuedOperationCount)
            assertEquals(1, withoutSession.remainingPausedCount)

            val result = NotebookReconciliation.apply(
                context, metadata, restoredFile, restoredDb, target, db,
                approvedOperationIds = setOf(recreation.operationId, noteOp.id),
                relinks = mapOf(noteOp.id to relink)
            )
            assertEquals(1, result.recreatedSessionCount)
            assertEquals(listOf(recreation.operationId, noteOp.id), result.enqueuedOperationIds)
            assertEquals(1, result.relinkedOperationCount)
            assertEquals(2, result.enqueuedOperationCount)
            val session = db.sessionDao().all().single { it.clientId == recreation.newSessionClientId }
            assertEquals(null, session.serverId)
            assertEquals("Digest (Recovered from backup)", session.name)
            assertEquals(listOf(protocolId), session.protocolClientIds)
            assertEquals(listOf(77L), session.projectIds)
            assertEquals(recreation.newSessionClientId, db.stepAnnotationDao().all().single { it.clientId == noteId }.sessionClientId)
            val outbox = db.outboxDao().fetchAll().sortedBy { it.sequence }
            assertEquals(listOf(OutboxOperationType.CREATE_SESSION.wireValue, OutboxOperationType.CREATE_TEXT_ANNOTATION.wireValue), outbox.map { it.operationType })
            assertEquals(listOf(recreation.newSessionClientId, noteId), outbox.map { it.relatedClientId })
        } finally {
            restoredDb.close()
            context.deleteDatabase(restoredName)
        }
    }

    @Test
    fun copiesReagentRecordsAndBlocksABookingWhoseInstrumentIsNotInTheTarget() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val restoredName = "cupcake-reagent-copy-test-${UUID.randomUUID()}.db"
        val restoredFile = context.getDatabasePath(restoredName)
        val restoredDb = Room.databaseBuilder(context, CupcakeDatabase::class.java, restoredFile.absolutePath).build()
        val storedId = UUID.randomUUID().toString()
        val actionId = UUID.randomUUID().toString()
        val bookingId = UUID.randomUUID().toString()
        val favouriteId = UUID.randomUUID().toString()
        try {
            for (database in listOf(restoredDb, db)) {
                database.storageLocationDao().upsert(StorageLocationEntity(serverId = 5, name = "Freezer A"))
            }
            restoredDb.instrumentDao().upsert(InstrumentEntity(serverId = 8, name = "Orbitrap"))
            restoredDb.storedReagentDao().upsert(
                StoredReagentEntity(clientId = storedId, storageLocationServerId = 5, reagentServerId = 3, reagentName = "Tris", reagentUnit = "mM", quantity = 50.0, createdAt = 0)
            )
            restoredDb.reagentActionDao().upsert(ReagentActionEntity(clientId = actionId, storedReagentClientId = storedId, actionType = "reserve", quantity = 5.0, createdAt = 0))
            restoredDb.bookingDao().upsert(BookingEntity(clientId = bookingId, instrumentServerId = 8, timeStarted = 0, description = "Run", createdAt = 0))
            restoredDb.favouriteMetadataOptionDao().upsert(FavouriteMetadataOptionEntity(clientId = favouriteId, name = "organism", type = "characteristics", value = "human"))

            fun op(type: OutboxOperationType, related: String, sequence: Int) = PortablePendingOperationV1(
                id = UUID.randomUUID().toString(),
                sourcePlatform = NotebookBackupPayload.Platform.Android,
                operation = type.wireValue,
                targetKind = PortablePendingOperationV1.TargetKind.Local,
                relatedId = related,
                sourceState = PortablePendingOperationV1.SourceState.Pending,
                dispatch = PortablePendingOperationV1.Dispatch.Paused,
                retryCount = 0,
                createdAtUnixMs = 0,
                sequence = sequence.toString()
            )
            val ops = listOf(
                op(OutboxOperationType.CREATE_STORED_REAGENT, storedId, 1),
                op(OutboxOperationType.CREATE_REAGENT_ACTION, actionId, 2),
                op(OutboxOperationType.CREATE_BOOKING, bookingId, 3),
                op(OutboxOperationType.CREATE_FAVOURITE_METADATA_OPTION, favouriteId, 4)
            )
            val metadata = RestoredNotebookMetadata(
                id = UUID.randomUUID().toString(),
                label = "Restored",
                databaseFileName = restoredName,
                restoredAtEpochMillis = 0,
                sourcePlatform = NotebookBackupPayload.Platform.Android,
                sourceAppVersion = "1.0.0",
                sourceSchemaVersion = "25",
                sourceBaseUrl = "https://lab.example.org",
                sourceUsername = "jane.doe",
                pausedPendingOperations = ops
            )
            metadata.save(restoredFile)
            val target = KnownInstance(id = UUID.randomUUID().toString(), label = "Lab", baseUrl = "https://lab.example.org", lastUsername = "jane.doe")

            val plan = NotebookReconciliation.evaluate(context, metadata, restoredDb, target, db)
            assertEquals(
                listOf(
                    ReconciliationDisposition.Ready,
                    ReconciliationDisposition.Ready,
                    ReconciliationDisposition.BlockedUnlinkedRecord,
                    ReconciliationDisposition.Ready
                ),
                plan.candidates.map { it.disposition }
            )

            val result = NotebookReconciliation.apply(
                context, metadata, restoredFile, restoredDb, target, db,
                approvedOperationIds = plan.candidates.filter { it.isEligibleForReplay }.map { it.id }.toSet()
            )
            assertEquals(3, result.enqueuedOperationCount)
            assertEquals(listOf(storedId), db.storedReagentDao().getAll().map { it.clientId })
            assertEquals(listOf(actionId), db.reagentActionDao().all().map { it.clientId })
            assertEquals(emptyList<String>(), db.bookingDao().all().map { it.clientId })
            assertEquals(listOf(favouriteId), db.favouriteMetadataOptionDao().getAll().map { it.clientId })
        } finally {
            restoredDb.close()
            context.deleteDatabase(restoredName)
        }
    }

    @Test
    fun reconciliationRemapsChecklistProgressForRecreatedSessionAndRenumberedRecords() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val checklistStore = BenchChecklistStore(context)
        val restoredId = UUID.randomUUID().toString()
        val restoredName = "cupcake-reconcile-checklist-$restoredId.db"
        val restoredFile = context.getDatabasePath(restoredName)
        val restoredDb = Room.databaseBuilder(context, CupcakeDatabase::class.java, restoredFile.absolutePath).build()
        val protocolId = UUID.randomUUID().toString()
        val restoredSectionId = UUID.randomUUID().toString()
        val targetSectionId = UUID.randomUUID().toString()
        val restoredStepId = UUID.randomUUID().toString()
        val targetStepId = UUID.randomUUID().toString()
        val unmappedStepId = UUID.randomUUID().toString()
        val restoredStepReagentId = UUID.randomUUID().toString()
        val targetStepReagentId = UUID.randomUUID().toString()
        val originalSessionId = UUID.randomUUID().toString()
        val noteId = UUID.randomUUID().toString()

        val metadata = RestoredNotebookMetadata(
            id = restoredId,
            label = "Restored",
            databaseFileName = restoredName,
            restoredAtEpochMillis = 0,
            sourcePlatform = NotebookBackupPayload.Platform.Android,
            sourceAppVersion = "1.3.0",
            sourceSchemaVersion = "25",
            sourceBaseUrl = "https://lab.example.org",
            sourceUsername = "jane.doe",
            pausedPendingOperations = emptyList()
        )
        val restoredContextKey = PendingAnnotationFileStorage.contextKey(metadata.summary.storageKey)
        val target = KnownInstance(id = UUID.randomUUID().toString(), label = "Lab", baseUrl = "https://lab.example.org", lastUsername = "jane.doe")
        val targetContextKey = PendingAnnotationFileStorage.contextKey(target.id)

        try {
            restoredDb.instanceMetadataDao().upsert(InstanceMetadataEntity(id = 0, currentUserId = 42L, baseUrlString = "https://lab.example.org", username = "jane.doe"))
            restoredDb.protocolDao().upsert(ProtocolEntity(clientId = protocolId, serverId = 9, protocolTitle = "Lysis", createdAt = 0, updatedAt = 0))
            restoredDb.protocolSectionDao().upsert(ProtocolSectionEntity(clientId = restoredSectionId, serverId = 19, protocolClientId = protocolId))
            restoredDb.protocolStepDao().upsert(ProtocolStepEntity(clientId = restoredStepId, serverId = 29, sectionClientId = restoredSectionId, stepDescription = "Spin"))
            restoredDb.protocolStepDao().upsert(ProtocolStepEntity(clientId = unmappedStepId, serverId = 30, sectionClientId = restoredSectionId, stepDescription = "Removed"))
            restoredDb.stepReagentDao().upsert(StepReagentEntity(clientId = restoredStepReagentId, serverId = 50, stepClientId = restoredStepId, reagentServerId = 40, reagentName = "Buffer", reagentUnit = "mL", quantity = 5.0))
            restoredDb.sessionDao().upsert(SessionEntity(clientId = originalSessionId, serverId = 501, name = "Original", protocolServerIds = listOf(9L), protocolClientIds = listOf(protocolId), createdAt = 0))
            restoredDb.stepAnnotationDao().upsert(StepAnnotationEntity(clientId = noteId, sessionClientId = originalSessionId, stepClientId = restoredStepId, annotationText = "Done", createdAt = 0))

            db.protocolDao().upsert(ProtocolEntity(clientId = protocolId, serverId = 9, protocolTitle = "Lysis", createdAt = 0, updatedAt = 0))
            db.protocolSectionDao().upsert(ProtocolSectionEntity(clientId = targetSectionId, serverId = 19, protocolClientId = protocolId))
            db.protocolStepDao().upsert(ProtocolStepEntity(clientId = targetStepId, serverId = 29, sectionClientId = targetSectionId, stepDescription = "Spin"))
            db.stepReagentDao().upsert(StepReagentEntity(clientId = targetStepReagentId, serverId = 50, stepClientId = targetStepId, reagentServerId = 40, reagentName = "Buffer", reagentUnit = "mL", quantity = 5.0))

            checklistStore.setStepCompleted(restoredContextKey, originalSessionId, restoredStepId, true)
            checklistStore.setStepCompleted(restoredContextKey, originalSessionId, unmappedStepId, true)
            checklistStore.setReagentCompleted(restoredContextKey, originalSessionId, restoredStepReagentId, true)

            val noteOp = PortablePendingOperationV1(
                id = UUID.randomUUID().toString(),
                sourcePlatform = NotebookBackupPayload.Platform.Android,
                operation = OutboxOperationType.CREATE_TEXT_ANNOTATION.wireValue,
                targetKind = PortablePendingOperationV1.TargetKind.Local,
                relatedId = noteId,
                sourceState = PortablePendingOperationV1.SourceState.Pending,
                dispatch = PortablePendingOperationV1.Dispatch.Paused,
                retryCount = 0,
                createdAtUnixMs = 0,
                sequence = "1"
            )
            val updatedMeta = metadata.copy(pausedPendingOperations = listOf(noteOp))
            updatedMeta.save(restoredFile)

            val recreation = NotebookReconciliation.recreation(metadata.summary.storageKey, originalSessionId, "Original")
            val gone = NotebookReconciliation.ServerParent("session", 501, needsChange = true)
            val relink = NotebookReconciliation.Relink(
                parentClientId = recreation.newSessionClientId,
                parent = NotebookReconciliation.ServerParent("session", 501, needsChange = false),
                label = "New Session: ${recreation.name}",
                replacedParent = gone,
                recreation = recreation
            )

            val result = NotebookReconciliation.apply(
                context = context,
                restoredMetadata = updatedMeta,
                restoredDbFile = restoredFile,
                restoredDb = restoredDb,
                targetInstance = target,
                targetDb = db,
                approvedOperationIds = setOf(noteOp.id, recreation.operationId),
                relinks = mapOf(noteOp.id to relink),
                checklistStore = checklistStore
            )
            assertEquals(1, result.recreatedSessionCount)

            val mapped = checklistStore.currentForSession(targetContextKey, recreation.newSessionClientId)
            assertEquals(setOf(targetStepId.lowercase()), mapped.completedStepIds)
            assertEquals(setOf(targetStepReagentId.lowercase()), mapped.completedReagentIds)
        } finally {
            checklistStore.clearContext(restoredContextKey)
            checklistStore.clearContext(targetContextKey)
            restoredDb.close()
            context.deleteDatabase(restoredName)
        }
    }
}
