package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.data.db.RecordAuthorKind
import info.proteo.cupcakelims.data.db.record
import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import info.proteo.cupcakelims.bench.data.BenchChecklistStore
import info.proteo.cupcakelims.bench.data.BenchSessionChecklistProgress
import info.proteo.cupcakelims.data.db.CupcakeDatabase
import info.proteo.cupcakelims.data.db.InstanceMetadataEntity
import info.proteo.cupcakelims.instrument.data.BookingEntity
import info.proteo.cupcakelims.instrument.data.InstrumentEntity
import info.proteo.cupcakelims.job.data.JobBookingEntity
import info.proteo.cupcakelims.job.data.JobEntity
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import info.proteo.cupcakelims.metadata.data.CachedMetadataTableEntity
import info.proteo.cupcakelims.metadata.data.FavouriteMetadataOptionEntity
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import info.proteo.cupcakelims.metadata.data.MetadataColumnModifierDto
import info.proteo.cupcakelims.metadata.data.MetadataTableCacheStore
import info.proteo.cupcakelims.metadata.data.MetadataTableDto
import info.proteo.cupcakelims.project.data.ProjectEntity
import info.proteo.cupcakelims.protocol.data.ProtocolEntity
import info.proteo.cupcakelims.protocol.data.ProtocolRatingEntity
import info.proteo.cupcakelims.protocol.data.ProtocolSectionEntity
import info.proteo.cupcakelims.protocol.data.ProtocolStepEntity
import info.proteo.cupcakelims.protocol.data.StepReagentEntity
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import info.proteo.cupcakelims.session.data.SessionEntity
import info.proteo.cupcakelims.session.data.StepAnnotationEntity
import info.proteo.cupcakelims.session.data.StepVariationEntity
import info.proteo.cupcakelims.session.data.TimeKeeperEntity
import info.proteo.cupcakelims.storage.data.ReagentActionEntity
import info.proteo.cupcakelims.storage.data.StorageLocationEntity
import info.proteo.cupcakelims.storage.data.StoredReagentEntity
import info.proteo.cupcakelims.transcription.data.TranscriptionTermEntity
import java.io.File
import java.io.IOException
import java.net.URI
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal object NotebookBackupRestore {
    enum class Failure {
        InvalidPassphrase,
        AuthenticationFailed,
        UnsupportedVersion,
        MalformedBackup,
        UnsupportedRecordType,
        DuplicateIdentifier,
        DanglingReference,
        MissingAttachment,
        InsufficientSpace
    }

    class RestoreException(
        val failure: Failure,
        val detail: String? = null,
        cause: Throwable? = null
    ) : IOException(detail ?: failure.name, cause)

    data class Result(
        val databaseFile: File,
        val metadata: RestoredNotebookMetadata
    )

    private val json = Json { ignoreUnknownKeys = true }

    private val supportedRecordIdentifiers = setOf(
        "notebook_provenance",
        "projects",
        "lab_groups",
        "storage_objects",
        "stored_reagents",
        "reagent_actions",
        "stored_reagent_annotations",
        "reagent_subscriptions",
        "instruments",
        "instrument_usages",
        "maintenance_logs",
        "instrument_jobs",
        "instrument_job_annotations",
        "metadata_tables",
        "metadata_table_templates",
        "favourite_metadata_options",
        "sample_pools",
        "sessions",
        "protocols",
        "protocol_ratings",
        "step_variations",
        "reagents",
        "step_reagents",
        "annotations",
        "annotation_folders",
        "folder_annotations",
        "time_keepers",
        "pending_operations",
        "transcription_terms",
        "instrument_job_notes"
    )

    suspend fun restore(
        context: Context,
        backupFile: File,
        passphrase: String,
        databaseDirectory: File = context.getDatabasePath("cupcake-standalone.db").parentFile
            ?: File(context.filesDir, "databases"),
        label: String? = null,
        maximumPlaintextBytes: Long = 4L * 1024 * 1024 * 1024,
        checklistStore: BenchChecklistStore = BenchChecklistStore(context)
    ): Result = withContext(Dispatchers.IO) {
        val checkCancelled: () -> Unit = { ensureActive() }
        if (!backupFile.isFile) {
            throw RestoreException(Failure.MalformedBackup, "Backup file does not exist")
        }
        val requiredBytes = backupFile.length() * 3L + 4_194_304L
        val probeDir = if (databaseDirectory.exists()) databaseDirectory else context.filesDir
        if (probeDir.usableSpace in 1 until requiredBytes) {
            throw RestoreException(Failure.InsufficientSpace, "Not enough free storage space")
        }

        databaseDirectory.mkdirs()
        val stagingRoot = NotebookBackupFiles.createStagingDirectory(File(context.cacheDir, "cupcake-restore"))
        val notebookId = UUID.randomUUID().toString().lowercase()
        val storageKey = "${RestoredNotebookSummary.RESTORED_KEY_PREFIX}$notebookId"
        val databaseFileName = "cupcake-$storageKey.db"
        val finalDatabaseFile = File(databaseDirectory, databaseFileName)
        val attachmentContextKey = PendingAnnotationFileStorage.contextKey(storageKey)
        val attachmentStorage = PendingAnnotationFileStorage(context)
        var published = false

        try {
            val decryptedPayload = File(stagingRoot, "payload.bin")
            try {
                NotebookBackupEnvelope.decrypt(
                    source = backupFile,
                    destination = decryptedPayload,
                    passphrase = passphrase,
                    maximumPlaintextBytes = maximumPlaintextBytes,
                    checkCancelled = checkCancelled
                )
            } catch (e: NotebookBackupEnvelope.EnvelopeException) {
                throw mapEnvelopeFailure(e)
            }

            val extractedDir = File(stagingRoot, "extracted")
            val manifest = try {
                NotebookBackupPayload.extract(
                    source = decryptedPayload,
                    destination = extractedDir,
                    maximumExtractedBytes = maximumPlaintextBytes,
                    checkCancelled = checkCancelled
                )
            } catch (e: NotebookBackupPayload.PayloadException) {
                throw mapPayloadFailure(e)
            }

            for (entry in manifest.entries) {
                if (entry.kind == NotebookBackupPayload.EntryKind.Records && entry.identifier !in supportedRecordIdentifiers) {
                    throw RestoreException(Failure.UnsupportedRecordType, entry.identifier)
                }
            }

            val decoded = decodeAndValidateRecords(extractedDir, manifest, checkCancelled)
            val pendingFileMap = stageAttachments(
                annotations = decoded.annotations,
                jobNotes = decoded.instrumentJobNotes,
                extractedDir = extractedDir,
                includedAttachmentIds = decoded.includedAttachmentIds,
                attachmentStorage = attachmentStorage,
                contextKey = attachmentContextKey,
                checkCancelled = checkCancelled
            )

            val stagedDbFile = File(stagingRoot, "staged.db")
            val stagedDb = Room.databaseBuilder(context, CupcakeDatabase::class.java, stagedDbFile.absolutePath)
                .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
                .build()
            try {
                stagedDb.withTransaction {
                    insertAll(decoded, pendingFileMap, stagedDb)
                }
                val restoredSessions = stagedDb.sessionDao().all().size
                val restoredProtocols = stagedDb.protocolDao().allWithSectionsAndSteps().size
                val liveOutbox = stagedDb.outboxDao().fetchAll().size
                if (restoredSessions != decoded.sessions.size ||
                    restoredProtocols != decoded.protocols.size ||
                    liveOutbox != 0
                ) {
                    throw RestoreException(Failure.MalformedBackup, "Restored database verification failed")
                }
            } finally {
                stagedDb.close()
            }

            deleteSQLiteCompanions(finalDatabaseFile)
            NotebookBackupFiles.publish(stagedDbFile, finalDatabaseFile)
            deleteSQLiteCompanions(finalDatabaseFile)

            val primaryProvenance = decoded.provenance.firstOrNull()
            val host = primaryProvenance?.baseUrl?.let { raw ->
                runCatching { URI(raw).host }.getOrNull()?.takeIf { it.isNotBlank() }
            }
            val defaultLabel = if (host != null) "Restored $host" else "Restored Notebook"
            val resolvedLabel = label?.trim()?.takeIf { it.isNotEmpty() } ?: defaultLabel

            val metadata = RestoredNotebookMetadata(
                id = notebookId,
                label = resolvedLabel,
                databaseFileName = databaseFileName,
                restoredAtEpochMillis = System.currentTimeMillis(),
                sourcePlatform = manifest.metadata.platform,
                sourceAppVersion = manifest.metadata.appVersion,
                sourceSchemaVersion = manifest.metadata.schemaVersion,
                sourceBaseUrl = primaryProvenance?.baseUrl,
                sourceUsername = primaryProvenance?.username,
                excludedAttachmentIds = manifest.metadata.excludedAttachments.sorted(),
                pausedPendingOperations = decoded.pendingOperations,
                recordCounts = decoded.counts
            )
            metadata.save(finalDatabaseFile)
            restoreChecklistProgress(decoded, attachmentContextKey, checklistStore)
            published = true
            Result(finalDatabaseFile, metadata)
        } finally {
            stagingRoot.deleteRecursively()
            if (!published) {
                attachmentStorage.removeContext(attachmentContextKey)
                checklistStore.clearContext(attachmentContextKey)
                finalDatabaseFile.delete()
                deleteSQLiteCompanions(finalDatabaseFile)
                RestoredNotebookMetadata.sidecarFile(finalDatabaseFile).delete()
            }
        }
    }

    private suspend fun restoreChecklistProgress(
        decoded: DecodedNotebook,
        contextKey: String,
        checklistStore: BenchChecklistStore
    ) {
        val validStepIds = decoded.protocols
            .flatMap { it.sections }
            .flatMap { it.steps }
            .mapTo(mutableSetOf()) { PortableRecordValuesV1.canonicalId(it.id) }
        val validReagentIds = decoded.stepReagents
            .mapTo(mutableSetOf()) { PortableRecordValuesV1.canonicalId(it.id) }
        for (session in decoded.sessions) {
            val steps = session.completedStepIds
                .orEmpty()
                .map(PortableRecordValuesV1::canonicalId)
                .filterTo(mutableSetOf()) { it in validStepIds }
            val reagents = session.completedStepReagentIds
                .orEmpty()
                .map(PortableRecordValuesV1::canonicalId)
                .filterTo(mutableSetOf()) { it in validReagentIds }
            if (steps.isNotEmpty() || reagents.isNotEmpty()) {
                checklistStore.setProgress(
                    contextKey = contextKey,
                    sessionClientId = session.id,
                    progress = BenchSessionChecklistProgress(
                        completedStepIds = steps,
                        completedReagentIds = reagents
                    )
                )
            }
        }
    }

    private data class DecodedNotebook(
        val provenance: List<PortableNotebookProvenanceRecordV1>,
        val projects: List<PortableProjectRecordV1>,
        val labGroups: List<PortableLabGroupRecordV1>,
        val storageObjects: List<PortableStorageObjectRecordV1>,
        val storedReagents: List<PortableStoredReagentRecordV1>,
        val reagentActions: List<PortableReagentActionRecordV1>,
        val storedReagentAnnotations: List<PortableStoredReagentAnnotationRecordV1>,
        val reagentSubscriptions: List<PortableReagentSubscriptionRecordV1>,
        val instruments: List<PortableInstrumentRecordV1>,
        val instrumentUsages: List<PortableInstrumentUsageRecordV1>,
        val maintenanceLogs: List<PortableMaintenanceLogRecordV1>,
        val instrumentJobs: List<PortableInstrumentJobRecordV1>,
        val instrumentJobAnnotations: List<PortableInstrumentJobAnnotationRecordV1>,
        val instrumentJobNotes: List<PortableInstrumentJobNoteRecordV1>,
        val metadataTables: List<PortableMetadataTableRecordV1>,
        val metadataTableTemplates: List<PortableMetadataTableTemplateRecordV1>,
        val favouriteMetadataOptions: List<PortableFavouriteMetadataOptionRecordV1>,
        val transcriptionTerms: List<PortableTranscriptionTermRecordV1>,
        val samplePools: List<PortableSamplePoolRecordV1>,
        val protocols: List<PortableProtocolRecordV1>,
        val protocolRatings: List<PortableProtocolRatingRecordV1>,
        val stepVariations: List<PortableStepVariationRecordV1>,
        val sessions: List<PortableSessionRecordV1>,
        val reagents: List<PortableReagentRecordV1>,
        val stepReagents: List<PortableStepReagentRecordV1>,
        val annotations: List<PortableAnnotationRecordV1>,
        val annotationFolders: List<PortableAnnotationFolderRecordV1>,
        val folderAnnotations: List<PortableFolderAnnotationRecordV1>,
        val timeKeepers: List<PortableTimeKeeperRecordV1>,
        val pendingOperations: List<PortablePendingOperationV1>,
        val includedAttachmentIds: Set<String>
    ) {
        val counts: Map<String, Int>
            get() = listOf(
                "notebook_provenance" to provenance.size,
                "projects" to projects.size,
                "lab_groups" to labGroups.size,
                "storage_objects" to storageObjects.size,
                "stored_reagents" to storedReagents.size,
                "reagent_actions" to reagentActions.size,
                "stored_reagent_annotations" to storedReagentAnnotations.size,
                "reagent_subscriptions" to reagentSubscriptions.size,
                "instruments" to instruments.size,
                "instrument_usages" to instrumentUsages.size,
                "maintenance_logs" to maintenanceLogs.size,
                "instrument_jobs" to instrumentJobs.size,
                "instrument_job_annotations" to instrumentJobAnnotations.size,
                "metadata_tables" to metadataTables.size,
                "metadata_table_templates" to metadataTableTemplates.size,
                "favourite_metadata_options" to favouriteMetadataOptions.size,
                "sample_pools" to samplePools.size,
                "protocols" to protocols.size,
                "protocol_ratings" to protocolRatings.size,
                "step_variations" to stepVariations.size,
                "sessions" to sessions.size,
                "reagents" to reagents.size,
                "step_reagents" to stepReagents.size,
                "annotations" to annotations.size,
                "annotation_folders" to annotationFolders.size,
                "folder_annotations" to folderAnnotations.size,
                "time_keepers" to timeKeepers.size,
                "pending_operations" to pendingOperations.size,
                "transcription_terms" to transcriptionTerms.size,
                "instrument_job_notes" to instrumentJobNotes.size
            ).filter { it.second > 0 }.toMap()
    }

    private fun decodeAndValidateRecords(
        extractedDir: File,
        manifest: NotebookBackupPayload.Manifest,
        checkCancelled: () -> Unit
    ): DecodedNotebook {
        val provenance = readNdjson("notebook_provenance", extractedDir, checkCancelled, PortableNotebookProvenanceRecordV1::decode)
        val projects = readNdjson("projects", extractedDir, checkCancelled, PortableProjectRecordV1::decode)
        val labGroups = readNdjson("lab_groups", extractedDir, checkCancelled, PortableLabGroupRecordV1::decode)
        val storageObjects = readNdjson("storage_objects", extractedDir, checkCancelled, PortableStorageObjectRecordV1::decode)
        val storedReagents = readNdjson("stored_reagents", extractedDir, checkCancelled, PortableStoredReagentRecordV1::decode)
        val reagentActions = readNdjson("reagent_actions", extractedDir, checkCancelled, PortableReagentActionRecordV1::decode)
        val storedReagentAnnotations = readNdjson("stored_reagent_annotations", extractedDir, checkCancelled, PortableStoredReagentAnnotationRecordV1::decode)
        val reagentSubscriptions = readNdjson("reagent_subscriptions", extractedDir, checkCancelled, PortableReagentSubscriptionRecordV1::decode)
        val instruments = readNdjson("instruments", extractedDir, checkCancelled, PortableInstrumentRecordV1::decode)
        val instrumentUsages = readNdjson("instrument_usages", extractedDir, checkCancelled, PortableInstrumentUsageRecordV1::decode)
        val maintenanceLogs = readNdjson("maintenance_logs", extractedDir, checkCancelled, PortableMaintenanceLogRecordV1::decode)
        val instrumentJobs = readNdjson("instrument_jobs", extractedDir, checkCancelled, PortableInstrumentJobRecordV1::decode)
        val instrumentJobAnnotations = readNdjson("instrument_job_annotations", extractedDir, checkCancelled, PortableInstrumentJobAnnotationRecordV1::decode)
        val metadataTables = readNdjson("metadata_tables", extractedDir, checkCancelled, PortableMetadataTableRecordV1::decode)
        val metadataTableTemplates = readNdjson("metadata_table_templates", extractedDir, checkCancelled, PortableMetadataTableTemplateRecordV1::decode)
        val favouriteMetadataOptions = readNdjson("favourite_metadata_options", extractedDir, checkCancelled, PortableFavouriteMetadataOptionRecordV1::decode)
        val samplePools = readNdjson("sample_pools", extractedDir, checkCancelled, PortableSamplePoolRecordV1::decode)
        val protocols = readNdjson("protocols", extractedDir, checkCancelled, PortableProtocolRecordV1::decode)
        val protocolRatings = readNdjson("protocol_ratings", extractedDir, checkCancelled, PortableProtocolRatingRecordV1::decode)
        val stepVariations = readNdjson("step_variations", extractedDir, checkCancelled, PortableStepVariationRecordV1::decode)
        val sessions = readNdjson("sessions", extractedDir, checkCancelled, PortableSessionRecordV1::decode)
        val reagents = readNdjson("reagents", extractedDir, checkCancelled, PortableReagentRecordV1::decode)
        val stepReagents = readNdjson("step_reagents", extractedDir, checkCancelled, PortableStepReagentRecordV1::decode)
        val annotations = readNdjson("annotations", extractedDir, checkCancelled, PortableAnnotationRecordV1::decode)
        val annotationFolders = readNdjson("annotation_folders", extractedDir, checkCancelled, PortableAnnotationFolderRecordV1::decode)
        val folderAnnotations = readNdjson("folder_annotations", extractedDir, checkCancelled, PortableFolderAnnotationRecordV1::decode)
        val timeKeepers = readNdjson("time_keepers", extractedDir, checkCancelled, PortableTimeKeeperRecordV1::decode)
        val pendingOperations = readNdjson("pending_operations", extractedDir, checkCancelled, PortablePendingOperationV1::decode)
        val transcriptionTerms = readNdjson("transcription_terms", extractedDir, checkCancelled, PortableTranscriptionTermRecordV1::decode)
        val instrumentJobNotes = readNdjson("instrument_job_notes", extractedDir, checkCancelled, PortableInstrumentJobNoteRecordV1::decode)

        val projectIds = uniqueIds(projects.map { it.id })
        val labGroupIds = uniqueIds(labGroups.map { it.id })
        val storageObjectIds = uniqueIds(storageObjects.map { it.id })
        val reagentIds = uniqueIds(reagents.map { it.id })
        val storedReagentIds = uniqueIds(storedReagents.map { it.id })
        uniqueIds(reagentActions.map { it.id })
        uniqueIds(storedReagentAnnotations.map { it.id })
        uniqueIds(reagentSubscriptions.map { it.id })
        uniqueIds(instruments.map { it.id })
        uniqueIds(instrumentUsages.map { it.id })
        uniqueIds(maintenanceLogs.map { it.id })
        val instrumentJobIds = uniqueIds(instrumentJobs.map { it.id })
        uniqueIds(instrumentJobAnnotations.map { it.id })
        uniqueIds(metadataTables.map { it.id })
        uniqueIds(metadataTableTemplates.map { it.id })
        uniqueIds(favouriteMetadataOptions.map { it.id })
        uniqueIds(samplePools.map { it.id })
        val protocolIds = uniqueIds(protocols.map { it.id })
        val stepIds = uniqueIds(protocols.flatMap { p -> p.sections.flatMap { s -> s.steps.map { it.id } } })
        uniqueIds(protocolRatings.map { it.id })
        uniqueIds(stepVariations.map { it.id })
        val sessionIds = uniqueIds(sessions.map { it.id })
        uniqueIds(stepReagents.map { it.id })
        uniqueIds(annotations.map { it.id })
        uniqueIds(annotationFolders.map { it.id })
        uniqueIds(folderAnnotations.map { it.id })
        uniqueIds(timeKeepers.map { it.id })
        uniqueIds(pendingOperations.map { it.id })
        uniqueIds(provenance.map { it.id })
        uniqueIds(transcriptionTerms.map { it.id })
        val jobNoteIds = uniqueIds(instrumentJobNotes.map { it.id })
        if (annotations.any { it.id in jobNoteIds }) {
            throw RestoreException(Failure.MalformedBackup, "Job note reuses an annotation ID")
        }

        val linksValid =
            labGroups.all { it.parentGroupId == null || it.parentGroupId in labGroupIds } &&
                storageObjects.all { it.parentStorageObjectId == null || it.parentStorageObjectId in storageObjectIds } &&
                sessions.all { it.protocolIds.all(protocolIds::contains) } &&
                stepReagents.all { it.stepId in stepIds && it.reagentId in reagentIds } &&
                annotations.all { it.sessionId in sessionIds && (it.stepId == null || it.stepId in stepIds) } &&
                timeKeepers.all { it.sessionId in sessionIds && (it.stepId == null || it.stepId in stepIds) } &&
                storedReagents.all {
                    (it.reagentId == null || it.reagentId in reagentIds) &&
                        (it.storageObjectId == null || it.storageObjectId in storageObjectIds)
                } &&
                reagentActions.all { it.storedReagentId in storedReagentIds } &&
                instrumentJobs.all { it.projectId == null || it.projectId in projectIds } &&
                instrumentJobAnnotations.all { it.instrumentJobId in instrumentJobIds } &&
                instrumentJobNotes.all { it.instrumentJobId in instrumentJobIds } &&
                metadataTables.all { it.instrumentJobId == null || it.instrumentJobId in instrumentJobIds } &&
                metadataTables.all { table ->
                    table.sessionAnnotationId == null ||
                        annotations.any { it.id == table.sessionAnnotationId && it.stepId == null }
                } &&
                transcriptionTerms.all {
                    (it.projectId == null || it.projectId in projectIds) && (it.protocolId == null || it.protocolId in protocolIds)
                }
        if (!linksValid) {
            throw RestoreException(Failure.DanglingReference, "Backup contains dangling cross-record references")
        }

        val includedAttachmentIds = manifest.entries
            .filter { it.kind == NotebookBackupPayload.EntryKind.Attachment }
            .map { it.identifier }
            .toSet()
        val excludedAttachmentIds = manifest.metadata.excludedAttachments.toSet()

        for (annotation in annotations) {
            try {
                annotation.validateAttachmentCoverage(includedAttachmentIds, excludedAttachmentIds)
            } catch (e: IllegalArgumentException) {
                throw RestoreException(Failure.MissingAttachment, e.message, e)
            }
        }
        for (note in instrumentJobNotes) {
            try {
                note.validateAttachmentCoverage(includedAttachmentIds, excludedAttachmentIds)
            } catch (e: IllegalArgumentException) {
                throw RestoreException(Failure.MissingAttachment, e.message, e)
            }
        }
        for (operation in pendingOperations) {
            try {
                operation.requireAttachments(includedAttachmentIds)
            } catch (e: IllegalArgumentException) {
                throw RestoreException(Failure.MissingAttachment, e.message, e)
            }
        }

        return DecodedNotebook(
            provenance = provenance,
            projects = projects,
            labGroups = labGroups,
            storageObjects = storageObjects,
            storedReagents = storedReagents,
            reagentActions = reagentActions,
            storedReagentAnnotations = storedReagentAnnotations,
            reagentSubscriptions = reagentSubscriptions,
            instruments = instruments,
            instrumentUsages = instrumentUsages,
            maintenanceLogs = maintenanceLogs,
            instrumentJobs = instrumentJobs,
            instrumentJobAnnotations = instrumentJobAnnotations,
            instrumentJobNotes = instrumentJobNotes,
            metadataTables = metadataTables,
            metadataTableTemplates = metadataTableTemplates,
            favouriteMetadataOptions = favouriteMetadataOptions,
            transcriptionTerms = transcriptionTerms,
            samplePools = samplePools,
            protocols = protocols,
            protocolRatings = protocolRatings,
            stepVariations = stepVariations,
            sessions = sessions,
            reagents = reagents,
            stepReagents = stepReagents,
            annotations = annotations,
            annotationFolders = annotationFolders,
            folderAnnotations = folderAnnotations,
            timeKeepers = timeKeepers,
            pendingOperations = pendingOperations,
            includedAttachmentIds = includedAttachmentIds
        )
    }

    private fun stageAttachments(
        annotations: List<PortableAnnotationRecordV1>,
        jobNotes: List<PortableInstrumentJobNoteRecordV1>,
        extractedDir: File,
        includedAttachmentIds: Set<String>,
        attachmentStorage: PendingAnnotationFileStorage,
        contextKey: String,
        checkCancelled: () -> Unit
    ): Map<String, String> {
        val extensionsById = annotations.mapNotNull { ann ->
            val att = ann.attachment ?: return@mapNotNull null
            att.id to (att.fileExtension ?: defaultExtension(ann.annotationType))
        }.toMap() + jobNotes.mapNotNull { note ->
            val att = note.attachment ?: return@mapNotNull null
            att.id to (att.fileExtension ?: defaultExtension(note.annotationType))
        }.toMap()
        val result = mutableMapOf<String, String>()
        for (attachmentId in includedAttachmentIds.sorted()) {
            checkCancelled()
            val sourceFile = File(extractedDir, "attachments/$attachmentId.bin")
            if (!sourceFile.isFile) {
                throw RestoreException(Failure.MissingAttachment, "Missing attachment bytes for $attachmentId")
            }
            val ext = extensionsById[attachmentId] ?: "bin"
            val persistedName = attachmentStorage.persist(
                bytes = sourceFile.readBytes(),
                clientId = attachmentId,
                fileExtension = ext,
                contextKey = contextKey
            )
            result[attachmentId] = persistedName
        }
        return result
    }

    private suspend fun insertAll(
        decoded: DecodedNotebook,
        pendingFileMap: Map<String, String>,
        db: CupcakeDatabase
    ) {
        decoded.provenance.firstOrNull()?.let { prov ->
            db.instanceMetadataDao().upsert(
                InstanceMetadataEntity(
                    id = 0,
                    currentUserId = prov.currentUserServerId?.toLongOrNull(),
                    isStaff = prov.isStaff,
                    baseUrlString = prov.baseUrl,
                    username = prov.username,
                    email = prov.email,
                    firstName = prov.firstName,
                    lastName = prov.lastName,
                    isForceOffline = true
                )
            )
        }

        for (project in decoded.projects) {
            db.projectDao().upsert(
                ProjectEntity(
                    clientId = project.id,
                    serverId = project.sourceServerId?.toLongOrNull(),
                    projectName = project.name,
                    projectDescription = project.description,
                    createdAt = project.createdAtUnixMs
                )
            )
        }

        for (group in decoded.labGroups) {
            val serverId = group.sourceServerId.toLongOrNull()
                ?: throw RestoreException(Failure.MalformedBackup, "Invalid lab group server ID")
            db.labGroupDao().upsert(
                LabGroupEntity(
                    serverId = serverId,
                    name = group.name,
                    description = group.description,
                    parentGroupId = group.parentGroupServerId?.toLongOrNull(),
                    parentGroupName = group.parentGroupName,
                    isActive = group.isActive,
                    allowMemberInvites = group.allowMemberInvites,
                    allowProcessJobs = group.allowProcessJobs,
                    memberCount = group.memberCount,
                    subGroupsCount = group.subGroupsCount,
                    isCreator = group.isCreator,
                    isMember = group.isMember,
                    canInvite = group.canInvite,
                    canManage = group.canManage,
                    canProcessJobs = group.canProcessJobs
                )
            )
        }

        val storageServerIds = mutableSetOf<Long>()
        for (storage in decoded.storageObjects) {
            val serverId = storage.sourceServerId.toLongOrNull()
                ?: throw RestoreException(Failure.MalformedBackup, "Invalid storage object server ID")
            storageServerIds.add(serverId)
            db.storageLocationDao().upsert(
                StorageLocationEntity(
                    serverId = serverId,
                    name = storage.name,
                    objectType = storage.objectType,
                    description = storage.description,
                    parentId = storage.parentStorageObjectServerId?.toLongOrNull(),
                    parentName = storage.parentStorageObjectName,
                    canDelete = storage.canDelete ?: false,
                    userUsername = storage.ownerUsername,
                    accessLabGroupsCsv = storage.accessLabGroupServerIds.joinToString(","),
                    pngBase64 = storage.pngBase64
                )
            )
        }

        val reagentsById = decoded.reagents.associateBy { it.id }

        var nextSyntheticStorageId = -1L
        val insertedStoredReagentIds = mutableSetOf<String>()
        for (stored in decoded.storedReagents) {
            val resolvedStorageId = stored.storageObjectServerId?.toLongOrNull()
                ?: run {
                    val synthetic = nextSyntheticStorageId--
                    if (storageServerIds.add(synthetic)) {
                        db.storageLocationDao().upsert(
                            StorageLocationEntity(
                                serverId = synthetic,
                                name = stored.storageObjectName ?: "Restored Storage",
                                objectType = "shelf"
                            )
                        )
                    }
                    synthetic
                }
            if (resolvedStorageId !in storageServerIds) {
                storageServerIds.add(resolvedStorageId)
                db.storageLocationDao().upsert(
                    StorageLocationEntity(
                        serverId = resolvedStorageId,
                        name = stored.storageObjectName ?: "Storage #$resolvedStorageId",
                        objectType = "shelf"
                    )
                )
            }
            val reagentDef = stored.reagentId?.let(reagentsById::get)
            db.storedReagentDao().upsert(
                StoredReagentEntity(
                    clientId = stored.id,
                    serverId = stored.sourceServerId?.toLongOrNull(),
                    storageLocationServerId = resolvedStorageId,
                    reagentServerId = stored.reagentServerId?.toLongOrNull(),
                    reagentName = stored.reagentName ?: reagentDef?.name ?: "",
                    reagentUnit = stored.reagentUnit ?: reagentDef?.unit ?: "",
                    quantity = stored.quantity,
                    currentQuantity = stored.currentQuantity,
                    molecularWeight = stored.molecularWeight,
                    notes = stored.notes,
                    barcode = stored.barcode,
                    shareable = stored.shareable,
                    accessAll = stored.accessAll,
                    accessUsersCsv = stored.accessUserServerIds.joinToString(","),
                    accessLabGroupsCsv = stored.accessLabGroupServerIds.joinToString(","),
                    pngBase64 = stored.pngBase64,
                    expirationDate = stored.expirationDate,
                    lowStockThreshold = stored.lowStockThreshold,
                    notifyOnLowStock = stored.notifyOnLowStock,
                    metadataTableId = stored.metadataTableServerId?.toLongOrNull(),
                    createdAt = stored.createdAtUnixMs
                )
            )
            insertedStoredReagentIds.add(stored.id)
        }

        val authors = db.recordAuthorDao()
        for (action in decoded.reagentActions) {
            if (action.storedReagentId !in insertedStoredReagentIds) continue
            authors.record(RecordAuthorKind.ReagentAction, action.sourceServerId?.toLongOrNull(), action.createdByServerId?.toLongOrNull(), action.createdByUsername)
            db.reagentActionDao().upsert(
                ReagentActionEntity(
                    clientId = action.id,
                    serverId = action.sourceServerId?.toLongOrNull(),
                    storedReagentClientId = action.storedReagentId,
                    actionType = action.actionType,
                    quantity = action.quantity,
                    notes = action.notes,
                    sessionServerId = action.sessionServerId?.toLongOrNull(),
                    stepServerId = action.stepServerId?.toLongOrNull(),
                    stepReagentServerId = action.stepReagentServerId?.toLongOrNull(),
                    createdAt = action.createdAtUnixMs
                )
            )
        }

        val instrumentServerIds = mutableSetOf<Long>()
        for (instrument in decoded.instruments) {
            val serverId = instrument.sourceServerId.toLongOrNull()
                ?: throw RestoreException(Failure.MalformedBackup, "Invalid instrument server ID")
            instrumentServerIds.add(serverId)
            db.instrumentDao().upsert(
                InstrumentEntity(
                    serverId = serverId,
                    name = instrument.name,
                    description = instrument.description,
                    enabled = instrument.enabled,
                    acceptsBookings = instrument.acceptsBookings,
                    allowOverlappingBookings = instrument.allowOverlappingBookings,
                    maintenanceOverdue = instrument.maintenanceOverdue,
                    ownerUsername = instrument.ownerUsername,
                    metadataTableId = instrument.metadataTableServerId?.toLongOrNull()
                )
            )
        }

        for (usage in decoded.instrumentUsages) {
            val instrumentServerId = usage.instrumentServerId.toLongOrNull()
                ?: throw RestoreException(Failure.MalformedBackup, "Invalid booking instrument ID")
            if (instrumentServerId !in instrumentServerIds) {
                instrumentServerIds.add(instrumentServerId)
                db.instrumentDao().upsert(
                    InstrumentEntity(
                        serverId = instrumentServerId,
                        name = usage.instrumentName ?: "Instrument #$instrumentServerId"
                    )
                )
            }
            val startedMs = usage.timeStartedUnixMs
                ?: usage.timeStartedIso?.let(::parseIsoMillis)
                ?: usage.createdAtUnixMs
                ?: 0L
            val endedMs = usage.timeEndedUnixMs ?: usage.timeEndedIso?.let(::parseIsoMillis)
            db.bookingDao().upsert(
                BookingEntity(
                    clientId = usage.id,
                    serverId = usage.sourceServerId?.toLongOrNull(),
                    instrumentServerId = instrumentServerId,
                    timeStarted = startedMs,
                    timeEnded = endedMs,
                    description = usage.description,
                    maintenance = usage.maintenance,
                    approved = usage.approved,
                    createdAt = usage.createdAtUnixMs ?: startedMs
                )
            )
        }

        for (job in decoded.instrumentJobs) {
            db.jobDao().upsert(
                JobEntity(
                    clientId = job.id,
                    serverId = job.sourceServerId?.toLongOrNull(),
                    jobName = job.jobName,
                    jobType = job.jobType,
                    status = job.status,
                    submittedAt = job.submittedAt,
                    completedAt = job.completedAt,
                    funder = job.funder,
                    costCenter = job.costCenter,
                    labGroupId = job.labGroupServerId?.toLongOrNull(),
                    labGroupName = job.labGroupName,
                    staffUsernames = job.staffUsernames,
                    metadataTableId = job.metadataTableServerId?.toLongOrNull(),
                    metadataTableName = job.metadataTableName,
                    canEditStaffOnlyColumns = job.canEditStaffOnlyColumns,
                    isLocallyAuthored = job.isLocallyAuthored ?: (job.sourceServerId == null),
                    createdAt = job.createdAtUnixMs,
                    updatedAt = job.updatedAtUnixMs,
                    projectId = job.projectServerId?.toLongOrNull(),
                    projectClientId = job.projectId,
                    ownerUsername = job.ownerUsername,
                    instrumentServerId = job.instrumentServerId?.toLongOrNull()
                )
            )
        }

        for (annotation in decoded.instrumentJobAnnotations) {
            if (annotation.type != "booking") continue
            db.jobBookingDao().upsert(
                JobBookingEntity(
                    clientId = annotation.id,
                    serverId = annotation.sourceServerId.toLong(),
                    jobClientId = annotation.instrumentJobId,
                    annotationText = annotation.text.orEmpty(),
                    order = annotation.order,
                    instrumentUsageServerId = annotation.instrumentUsageServerId?.toLongOrNull()
                )
            )
        }

        for (note in decoded.instrumentJobNotes) {
            db.jobNoteDao().upsert(note.toEntity(note.instrumentJobId, note.attachment?.let { pendingFileMap[it.id] }))
        }

        var nextSyntheticTableId = -1L
        var nextSyntheticColumnId = -10_000L
        for (table in decoded.metadataTables) {
            val tableId = table.sourceServerId?.toLongOrNull() ?: nextSyntheticTableId--
            val cacheKey = table.sessionAnnotationId?.let(MetadataTableCacheStore::sessionAnnotationKey)
                ?: table.cacheKey
                ?: MetadataTableCacheStore.tableKey(tableId)
            val cols = table.columns.map { col ->
                val colId = col.sourceServerId?.toLongOrNull()
                    ?: col.localTempColumnId?.toLongOrNull()
                    ?: nextSyntheticColumnId--
                MetadataColumnDto(
                    id = colId,
                    name = col.name,
                    displayName = col.displayName,
                    type = col.type,
                    columnPosition = col.columnPosition,
                    value = col.value,
                    notApplicable = col.notApplicable,
                    notAvailable = col.notAvailable,
                    mandatory = col.mandatory,
                    hidden = col.hidden,
                    readonly = col.readonly,
                    staffOnly = col.staffOnly,
                    ontologyType = col.ontologyType,
                    modifiers = col.modifiers.map { MetadataColumnModifierDto(samples = it.samples, value = it.value) }
                )
            }
            val dto = MetadataTableDto(
                id = tableId,
                name = table.name,
                sampleCount = table.sampleCount,
                columns = cols,
                canEdit = table.canEdit,
                shareToken = null
            )
            db.cachedMetadataTableDao().upsert(
                CachedMetadataTableEntity(
                    cacheKey = cacheKey,
                    tableId = tableId,
                    payloadJson = json.encodeToString(dto)
                )
            )
        }

        for (term in decoded.transcriptionTerms) {
            db.transcriptionTermDao().upsert(
                TranscriptionTermEntity(
                    clientId = term.id,
                    serverId = term.sourceServerId?.toLongOrNull(),
                    text = term.text,
                    spokenForm = term.spokenForm,
                    scope = term.scope,
                    projectClientId = term.projectId,
                    projectServerId = term.projectServerId?.toLongOrNull(),
                    protocolClientId = term.protocolId,
                    protocolServerId = term.protocolServerId?.toLongOrNull(),
                    canEdit = term.canEdit,
                    pendingDeletion = term.pendingDeletion,
                    pendingUpdate = term.pendingUpdate,
                    createdAt = term.createdAtUnixMs
                )
            )
        }

        for (fav in decoded.favouriteMetadataOptions) {
            db.favouriteMetadataOptionDao().upsert(
                FavouriteMetadataOptionEntity(
                    clientId = fav.id,
                    serverId = fav.sourceServerId?.toLongOrNull(),
                    name = fav.name,
                    type = fav.type,
                    value = fav.value,
                    displayValue = fav.displayValue,
                    userId = fav.userServerId?.toLongOrNull(),
                    userUsername = fav.userUsername,
                    labGroupId = fav.labGroupServerId?.toLongOrNull(),
                    labGroupName = fav.labGroupName,
                    isGlobal = fav.isGlobal,
                    pendingDeletion = fav.pendingDeletion
                )
            )
        }

        for (proto in decoded.protocols) {
            authors.record(RecordAuthorKind.Protocol, proto.source.serverId?.toLongOrNull(), proto.source.ownerServerId?.toLongOrNull(), proto.source.ownerUsername)
            db.protocolDao().upsert(
                ProtocolEntity(
                    clientId = proto.id,
                    serverId = proto.source.serverId?.toLongOrNull(),
                    protocolTitle = proto.title,
                    protocolDescription = proto.description,
                    enabled = proto.enabled,
                    isLocallyAuthored = proto.isLocallyAuthored,
                    createdAt = proto.createdAtUnixMs,
                    updatedAt = proto.updatedAtUnixMs
                )
            )
            for (section in proto.sections) {
                db.protocolSectionDao().upsert(
                    ProtocolSectionEntity(
                        clientId = section.id,
                        serverId = section.sourceServerId?.toLongOrNull(),
                        protocolClientId = proto.id,
                        sectionDescription = section.description,
                        order = section.order,
                        sectionDuration = section.durationSeconds
                    )
                )
                for (step in section.steps) {
                    db.protocolStepDao().upsert(
                        ProtocolStepEntity(
                            clientId = step.id,
                            serverId = step.sourceServerId?.toLongOrNull(),
                            sectionClientId = section.id,
                            stepDescription = step.description,
                            order = step.order,
                            stepDuration = step.durationSeconds
                        )
                    )
                }
            }
        }

        for (rating in decoded.protocolRatings) {
            val serverId = rating.sourceServerId.toLongOrNull()
                ?: throw RestoreException(Failure.MalformedBackup, "Invalid rating server ID")
            val protocolServerId = rating.protocolServerId.toLongOrNull()
                ?: throw RestoreException(Failure.MalformedBackup, "Invalid rating protocol server ID")
            db.protocolRatingDao().upsert(
                ProtocolRatingEntity(
                    protocolServerId = protocolServerId,
                    serverId = serverId,
                    complexityRating = rating.complexityRating,
                    durationRating = rating.durationRating
                )
            )
        }

        for (variation in decoded.stepVariations) {
            val serverId = variation.sourceServerId.toLongOrNull()
                ?: throw RestoreException(Failure.MalformedBackup, "Invalid step variation server ID")
            val stepServerId = variation.stepServerId.toLongOrNull()
                ?: throw RestoreException(Failure.MalformedBackup, "Invalid step variation step server ID")
            db.stepVariationDao().upsert(
                StepVariationEntity(
                    serverId = serverId,
                    stepServerId = stepServerId,
                    sessionServerId = variation.sessionServerId?.toLongOrNull(),
                    variationDescription = variation.description,
                    variationDuration = variation.durationSeconds
                )
            )
        }

        for (link in decoded.stepReagents) {
            val reagent = reagentsById[link.reagentId]
                ?: throw RestoreException(Failure.DanglingReference, "Missing reagent for step reagent")
            db.stepReagentDao().upsert(
                StepReagentEntity(
                    clientId = link.id,
                    serverId = link.sourceServerId?.toLongOrNull(),
                    stepClientId = link.stepId,
                    reagentServerId = reagent.sourceServerId?.toLongOrNull(),
                    reagentName = reagent.name,
                    reagentUnit = reagent.unit,
                    quantity = link.quantity,
                    scalable = link.scalable,
                    scalableFactor = link.scalableFactor
                )
            )
        }

        for (session in decoded.sessions) {
            authors.record(RecordAuthorKind.Session, session.source.serverId?.toLongOrNull(), session.source.ownerServerId?.toLongOrNull(), session.source.ownerUsername)
            db.sessionDao().upsert(
                SessionEntity(
                    clientId = session.id,
                    serverId = session.source.serverId?.toLongOrNull(),
                    name = session.name,
                    enabled = session.enabled,
                    status = session.status,
                    protocolServerIds = session.source.protocolServerIds.mapNotNull(String::toLongOrNull),
                    protocolClientIds = session.protocolIds,
                    isLocallyAuthored = session.isLocallyAuthored ?: (session.source.serverId == null),
                    createdAt = session.createdAtUnixMs,
                    projectIds = session.source.projectServerIds.orEmpty().mapNotNull(String::toLongOrNull)
                )
            )
        }

        for (annotation in decoded.annotations) {
            authors.record(
                if (annotation.stepId == null) RecordAuthorKind.SessionAnnotation else RecordAuthorKind.StepAnnotation,
                annotation.sourceServerId?.toLongOrNull(),
                annotation.createdByServerId?.toLongOrNull(),
                annotation.createdByUsername
            )
            val pendingFileName = annotation.attachment?.let { pendingFileMap[it.id] }
            db.stepAnnotationDao().upsert(
                StepAnnotationEntity(
                    clientId = annotation.id,
                    serverId = annotation.sourceServerId?.toLongOrNull(),
                    sessionClientId = annotation.sessionId,
                    stepClientId = annotation.stepId.orEmpty(),
                    annotationText = annotation.text,
                    annotationType = annotation.annotationType,
                    pendingFileName = pendingFileName,
                    fileUrl = null,
                    transcription = annotation.transcription,
                    transcriptionLanguage = annotation.language,
                    translation = annotation.translation,
                    scratched = annotation.scratched,
                    order = annotation.order,
                    createdAt = annotation.createdAtUnixMs,
                    instrumentUsageServerId = annotation.sourceInstrumentUsageId?.toLongOrNull()
                )
            )
        }

        for (timer in decoded.timeKeepers) {
            authors.record(RecordAuthorKind.TimeKeeper, timer.sourceServerId?.toLongOrNull(), timer.createdByServerId?.toLongOrNull(), timer.createdByUsername)
            db.timeKeeperDao().upsert(
                TimeKeeperEntity(
                    clientId = timer.id,
                    serverId = timer.sourceServerId?.toLongOrNull(),
                    sessionClientId = timer.sessionId,
                    stepClientId = timer.stepId,
                    started = timer.started,
                    startTime = timer.startTimeIso,
                    currentDuration = timer.currentDurationSeconds,
                    originalDuration = timer.originalDurationSeconds
                )
            )
        }
    }

    private fun <T> readNdjson(
        identifier: String,
        extractedDir: File,
        checkCancelled: () -> Unit,
        decode: (String) -> T
    ): List<T> {
        val file = File(extractedDir, "records/$identifier.ndjson")
        if (!file.isFile) return emptyList()
        val result = mutableListOf<T>()
        file.bufferedReader(Charsets.UTF_8).useLines { lines ->
            for (line in lines) {
                checkCancelled()
                if (line.isEmpty()) continue
                try {
                    result.add(decode(line))
                } catch (e: Exception) {
                    throw RestoreException(Failure.MalformedBackup, "Invalid $identifier record: ${e.message}", e)
                }
            }
        }
        return result
    }

    private fun uniqueIds(ids: List<String>): Set<String> {
        val set = LinkedHashSet<String>(ids.size)
        for (id in ids) {
            if (!set.add(id)) {
                throw RestoreException(Failure.DuplicateIdentifier, "Duplicate ID: $id")
            }
        }
        return set
    }

    private fun defaultExtension(annotationType: String): String = when (annotationType) {
        "image" -> "jpg"
        "audio" -> "m4a"
        "video" -> "mp4"
        "sketch" -> "json"
        else -> "bin"
    }

    private fun parseIsoMillis(raw: String): Long? =
        runCatching { Instant.parse(raw).toEpochMilli() }.getOrNull()

    private fun deleteSQLiteCompanions(dbFile: File) {
        File(dbFile.path + "-wal").delete()
        File(dbFile.path + "-shm").delete()
        File(dbFile.path + "-journal").delete()
    }

    private fun mapEnvelopeFailure(error: NotebookBackupEnvelope.EnvelopeException): RestoreException {
        val mapped = when (error.failure) {
            NotebookBackupEnvelope.Failure.InvalidPassphrase -> Failure.InvalidPassphrase
            NotebookBackupEnvelope.Failure.AuthenticationFailed -> Failure.AuthenticationFailed
            NotebookBackupEnvelope.Failure.UnsupportedFormat -> Failure.UnsupportedVersion
            NotebookBackupEnvelope.Failure.SizeLimitExceeded -> Failure.InsufficientSpace
            NotebookBackupEnvelope.Failure.MalformedFile -> Failure.MalformedBackup
        }
        return RestoreException(mapped, error.message, error)
    }

    private fun mapPayloadFailure(error: NotebookBackupPayload.PayloadException): RestoreException {
        val mapped = when (error.failure) {
            NotebookBackupPayload.Failure.UnsupportedRecordSchema -> Failure.UnsupportedVersion
            NotebookBackupPayload.Failure.SizeLimitExceeded -> Failure.InsufficientSpace
            NotebookBackupPayload.Failure.InvalidManifest,
            NotebookBackupPayload.Failure.InvalidContents -> Failure.MalformedBackup
        }
        return RestoreException(mapped, error.message, error)
    }
}
