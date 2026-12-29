package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.data.db.RecordAuthorKind
import info.proteo.cupcakelims.data.db.authorKind
import info.proteo.cupcakelims.data.db.authorsByServerId
import android.content.Context
import androidx.room.withTransaction
import info.proteo.cupcakelims.bench.data.BenchChecklistStore
import info.proteo.cupcakelims.bench.data.BenchSessionChecklistProgress
import info.proteo.cupcakelims.data.db.CupcakeDatabase
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import info.proteo.cupcakelims.transcription.data.TranscriptionTermScope
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal object NotebookBackupSnapshot {
    suspend fun writeSupportedPayload(
        context: Context,
        database: CupcakeDatabase,
        destination: File,
        appVersion: String,
        attachmentContextKey: String? = null,
        allowLegacyAttachmentFallback: Boolean = true,
        downloadedServerAttachments: Map<String, File> = emptyMap(),
        checklistStore: BenchChecklistStore = BenchChecklistStore(context)
    ) =
        withContext(Dispatchers.IO) {
            val staging = NotebookBackupFiles.createStagingDirectory(destination)
            val checkCancelled: () -> Unit = { ensureActive() }
            val resolvedContextKey = attachmentContextKey ?: database.openHelper.databaseName?.let {
                PendingAnnotationFileStorage.contextKeyForDatabaseFile(File(it))
            }
            val checklistBySession = resolvedContextKey?.let { checklistStore.currentForContext(it) }.orEmpty()
            try {
                val contents = database.withTransaction {
                    collect(
                        context,
                        database,
                        staging,
                        resolvedContextKey,
                        allowLegacyAttachmentFallback,
                        downloadedServerAttachments,
                        checklistBySession,
                        checkCancelled
                    )
                }
                val sources = listOfNotNull(
                    records("notebook_provenance", contents.provenance, staging, checkCancelled) { it.id },
                    records("projects", contents.projects, staging, checkCancelled) { it.id },
                    records("lab_groups", contents.labGroups, staging, checkCancelled) { it.id },
                    records("storage_objects", contents.storageObjects, staging, checkCancelled) { it.id },
                    records("stored_reagents", contents.storedReagents, staging, checkCancelled) { it.id },
                    records("reagent_actions", contents.reagentActions, staging, checkCancelled) { it.id },
                    records("instruments", contents.instruments, staging, checkCancelled) { it.id },
                    records("instrument_usages", contents.instrumentUsages, staging, checkCancelled) { it.id },
                    records("instrument_jobs", contents.instrumentJobs, staging, checkCancelled) { it.id },
                    records("instrument_job_notes", contents.instrumentJobNotes, staging, checkCancelled) { it.id },
                    records("instrument_job_annotations", contents.instrumentJobAnnotations, staging, checkCancelled) { it.id },
                    records("metadata_tables", contents.metadataTables, staging, checkCancelled) { it.id },
                    records("favourite_metadata_options", contents.favouriteMetadataOptions, staging, checkCancelled) { it.id },
                    records("sessions", contents.sessions, staging, checkCancelled) { it.id },
                    records("protocols", contents.protocols, staging, checkCancelled) { it.id },
                    records("protocol_ratings", contents.protocolRatings, staging, checkCancelled) { it.id },
                    records("step_variations", contents.stepVariations, staging, checkCancelled) { it.id },
                    records("reagents", contents.reagents, staging, checkCancelled) { it.id },
                    records("step_reagents", contents.stepReagents, staging, checkCancelled) { it.id },
                    records("annotations", contents.annotations, staging, checkCancelled) { it.id },
                    records("time_keepers", contents.timeKeepers, staging, checkCancelled) { it.id },
                    records("pending_operations", contents.pendingOperations, staging, checkCancelled) {
                        it.sequence.padStart(19, '0') + it.id
                    },
                    records("transcription_terms", contents.transcriptionTerms, staging, checkCancelled) { it.id }
                ) + contents.attachments
                val metadata = NotebookBackupPayload.Metadata(
                    NotebookBackupPayload.Platform.Android, appVersion, contents.schemaVersion, contents.excluded.sorted()
                )
                NotebookBackupPayload.write(metadata, sources, destination, checkCancelled)
            } finally {
                staging.deleteRecursively()
            }
        }

    private suspend fun collect(
        context: Context,
        database: CupcakeDatabase,
        staging: File,
        attachmentContextKey: String?,
        allowLegacyAttachmentFallback: Boolean,
        downloadedServerAttachments: Map<String, File>,
        checklistBySession: Map<String, BenchSessionChecklistProgress>,
        checkCancelled: () -> Unit
    ): Contents {
        val provenance = listOfNotNull(database.instanceMetadataDao().get()?.let(PortableNotebookProvenanceRecordV1::from))
        uniqueIds(provenance.map { it.id })

        val projectEntities = database.projectDao().all()
        val projects = projectEntities.map(PortableProjectRecordV1::from)
        uniqueIds(projects.map { it.id })
        val projectIdsByServerId = mutableMapOf<Long, String>()
        for (project in projectEntities) {
            val serverId = project.serverId ?: continue
            check(projectIdsByServerId.put(serverId, PortableRecordValuesV1.canonicalId(project.clientId)) == null) {
                "Duplicate project source ID"
            }
        }

        val labGroupEntities = database.labGroupDao().all()
        val labGroupIdsByServerId = mutableMapOf<Long, String>()
        for (group in labGroupEntities) {
            val localId = PortableLabGroupRecordV1.localId(group.serverId)
            check(labGroupIdsByServerId.put(group.serverId, localId) == null) { "Duplicate lab group source ID" }
        }
        val labGroups = labGroupEntities.map { group ->
            PortableLabGroupRecordV1.from(group, group.parentGroupId?.let(labGroupIdsByServerId::get))
        }
        val labGroupIds = uniqueIds(labGroups.map { it.id })
        check(labGroups.all { it.parentGroupId == null || it.parentGroupId in labGroupIds }) {
            "Lab group links to a missing parent"
        }

        val authors = database.recordAuthorDao()
        val protocolAuthors = authors.authorsByServerId(RecordAuthorKind.Protocol)
        val graphs = database.protocolDao().allWithSectionsAndSteps()
        val protocols = graphs.map { graph ->
            PortableProtocolRecordV1.from(graph).withOwner(graph.protocol.serverId?.let(protocolAuthors::get))
        }
        val protocolIds = uniqueIds(protocols.map { it.id })
        val stepIds = uniqueIds(protocols.flatMap { protocol -> protocol.sections.flatMap { section -> section.steps.map { it.id } } })
        val protocolsByServerId = mutableMapOf<Long, String>()
        for (graph in graphs) {
            val id = graph.protocol.serverId ?: continue
            check(protocolsByServerId.put(id, graph.protocol.clientId) == null) { "Duplicate protocol source ID" }
        }

        val reagentExports = database.stepReagentDao().all().map(PortableStepReagentRecordV1::from)
        val reagents = reagentExports.map { it.reagent }
        val links = reagentExports.map { it.stepReagent }
        val reagentIds = uniqueIds(reagents.map { it.id })
        val stepReagentIds = uniqueIds(links.map { it.id })
        check(links.all { it.stepId in stepIds && it.reagentId in reagentIds }) { "Step reagent links to a missing record" }

        val sessionAuthors = authors.authorsByServerId(RecordAuthorKind.Session)
        val sessions = database.sessionDao().all().map { session ->
            val sessionKey = PortableRecordValuesV1.canonicalId(session.clientId)
            val progress = checklistBySession[sessionKey]
            val completedSteps = progress?.completedStepIds?.filter { it in stepIds }.orEmpty()
            val completedReagents = progress?.completedReagentIds?.filter { it in stepReagentIds }.orEmpty()
            PortableSessionRecordV1.from(
                session = session,
                resolvedProtocols = session.protocolServerIds.mapNotNull(protocolsByServerId::get),
                completedStepIds = completedSteps,
                completedStepReagentIds = completedReagents
            ).withOwner(session.serverId?.let(sessionAuthors::get))
        }
        val sessionIds = uniqueIds(sessions.map { it.id })
        check(sessions.all { it.protocolIds.all(protocolIds::contains) }) { "Session links to a missing protocol" }

        val annotationAuthors = mapOf(
            RecordAuthorKind.StepAnnotation to authors.authorsByServerId(RecordAuthorKind.StepAnnotation),
            RecordAuthorKind.SessionAnnotation to authors.authorsByServerId(RecordAuthorKind.SessionAnnotation)
        )
        val annotationPairs = database.stepAnnotationDao().all().map {
            val author = it.serverId?.let { serverId -> annotationAuthors[it.authorKind]?.get(serverId) }
            PortableAnnotationRecordV1.from(it).withAuthor(author) to it.pendingFileName
        }
        val annotations = annotationPairs.map { it.first }
        uniqueIds(annotations.map { it.id })
        check(annotations.all { it.sessionId in sessionIds && (it.stepId == null || it.stepId in stepIds) }) { "Annotation links to a missing record" }

        val storageEntities = database.storageLocationDao().getAll()
        val storageIdsByServerId = mutableMapOf<Long, String>()
        for (location in storageEntities) {
            val localId = PortableStorageObjectRecordV1.localId(location.serverId)
            check(storageIdsByServerId.put(location.serverId, localId) == null) { "Duplicate storage object source ID" }
        }
        val storageObjects = storageEntities.map { location ->
            PortableStorageObjectRecordV1.from(location, location.parentId?.let(storageIdsByServerId::get))
        }
        val storageObjectIds = uniqueIds(storageObjects.map { it.id })
        check(storageObjects.all { it.parentStorageObjectId == null || it.parentStorageObjectId in storageObjectIds }) {
            "Storage object links to a missing parent"
        }

        val storedReagents = database.storedReagentDao().getAll().map { item ->
            PortableStoredReagentRecordV1.from(item, storageIdsByServerId[item.storageLocationServerId])
        }
        val storedReagentIds = uniqueIds(storedReagents.map { it.id })
        check(storedReagents.all { it.storageObjectId == null || it.storageObjectId in storageObjectIds }) {
            "Stored reagent links to a missing storage object"
        }

        val reagentActionAuthors = authors.authorsByServerId(RecordAuthorKind.ReagentAction)
        val reagentActions = database.reagentActionDao().all().map {
            PortableReagentActionRecordV1.from(it).withAuthor(it.serverId?.let(reagentActionAuthors::get))
        }
        uniqueIds(reagentActions.map { it.id })
        check(reagentActions.all { it.storedReagentId in storedReagentIds }) {
            "Reagent action links to a missing stored reagent"
        }

        val instrumentEntities = database.instrumentDao().all()
        val instrumentIdsByServerId = mutableMapOf<Long, String>()
        for (instrument in instrumentEntities) {
            val localId = PortableInstrumentRecordV1.localId(instrument.serverId)
            check(instrumentIdsByServerId.put(instrument.serverId, localId) == null) {
                "Duplicate instrument source ID"
            }
        }
        val instruments = instrumentEntities.map(PortableInstrumentRecordV1::from)
        uniqueIds(instruments.map { it.id })

        val instrumentUsages = database.bookingDao().all().map { booking ->
            PortableInstrumentUsageRecordV1.from(booking, instrumentIdsByServerId[booking.instrumentServerId])
        }
        uniqueIds(instrumentUsages.map { it.id })

        val exportedProjectIds = projects.map { it.id }.toSet()
        val instrumentJobs = database.jobDao().all().map { job ->
            PortableInstrumentJobRecordV1.from(
                entity = job,
                resolvedProjectId = job.projectClientId?.let(PortableRecordValuesV1::canonicalId)?.takeIf { it in exportedProjectIds }
                    ?: job.projectId?.let(projectIdsByServerId::get),
                resolvedLabGroupId = job.labGroupId?.let(labGroupIdsByServerId::get),
                resolvedInstrumentId = job.instrumentServerId?.let(instrumentIdsByServerId::get)
            )
        }
        uniqueIds(instrumentJobs.map { it.id })
        val exportedJobIds = instrumentJobs.map { it.id }.toSet()
        val usageIdsByServerId = instrumentUsages.mapNotNull { usage -> usage.sourceServerId?.let { it to usage.id } }.toMap()
        val instrumentJobAnnotations = database.jobBookingDao().all()
            .filter { PortableRecordValuesV1.canonicalId(it.jobClientId) in exportedJobIds }
            .map { booking ->
                PortableInstrumentJobAnnotationRecordV1.from(booking, booking.instrumentUsageServerId?.toString()?.let(usageIdsByServerId::get))
            }
        uniqueIds(instrumentJobAnnotations.map { it.id })
        val jobNotePairs = database.jobNoteDao().all()
            .filter { PortableRecordValuesV1.canonicalId(it.jobClientId) in exportedJobIds }
            .map { PortableInstrumentJobNoteRecordV1.from(it) to it.pendingFileName }
        val instrumentJobNotes = jobNotePairs.map { it.first }
        uniqueIds(instrumentJobNotes.map { it.id })

        val metadataTables = database.cachedMetadataTableDao().getAll().map(PortableMetadataTableRecordV1::from)
        uniqueIds(metadataTables.map { it.id })
        val sessionNoteIds = annotations.filter { it.stepId == null }.map { it.id }.toSet()
        check(metadataTables.all { it.sessionAnnotationId == null || it.sessionAnnotationId in sessionNoteIds }) {
            "Metadata table links to a missing session note"
        }

        val favouriteMetadataOptions = database.favouriteMetadataOptionDao().getAll().map { option ->
            PortableFavouriteMetadataOptionRecordV1.from(
                entity = option,
                resolvedLabGroupId = option.labGroupId?.let(labGroupIdsByServerId::get)
            )
        }
        uniqueIds(favouriteMetadataOptions.map { it.id })

        val transcriptionTerms = database.transcriptionTermDao().all().mapNotNull { term ->
            val projectId = term.projectClientId?.let(PortableRecordValuesV1::canonicalId)?.takeIf(exportedProjectIds::contains)
                ?: term.projectServerId?.let(projectIdsByServerId::get)
            val protocolId = term.protocolClientId?.let(PortableRecordValuesV1::canonicalId)?.takeIf(protocolIds::contains)
                ?: term.protocolServerId?.let(protocolsByServerId::get)?.let(PortableRecordValuesV1::canonicalId)
            when {
                term.termScope == TranscriptionTermScope.PROJECT && projectId == null && term.projectServerId == null -> null
                term.termScope == TranscriptionTermScope.PROTOCOL && protocolId == null && term.protocolServerId == null -> null
                else -> PortableTranscriptionTermRecordV1.from(term, projectId, protocolId)
            }
        }
        uniqueIds(transcriptionTerms.map { it.id })

        val protocolRatings = database.protocolRatingDao().all().map { rating ->
            PortableProtocolRatingRecordV1.from(
                entity = rating,
                resolvedProtocolId = protocolsByServerId[rating.protocolServerId]?.let(PortableRecordValuesV1::canonicalId)
            )
        }
        uniqueIds(protocolRatings.map { it.id })

        val stepIdsByServerId = graphs.flatMap { graph -> graph.sections.flatMap { it.steps } }
            .mapNotNull { step -> step.serverId?.let { it to PortableRecordValuesV1.canonicalId(step.clientId) } }
            .toMap()
        val sessionIdsByServerId = database.sessionDao().all()
            .mapNotNull { session -> session.serverId?.let { it to PortableRecordValuesV1.canonicalId(session.clientId) } }
            .toMap()
        val stepVariations = database.stepVariationDao().all().map { variation ->
            PortableStepVariationRecordV1.from(
                entity = variation,
                resolvedStepId = stepIdsByServerId[variation.stepServerId],
                resolvedSessionId = variation.sessionServerId?.let(sessionIdsByServerId::get)
            )
        }
        uniqueIds(stepVariations.map { it.id })

        val timeKeeperAuthors = authors.authorsByServerId(RecordAuthorKind.TimeKeeper)
        val timeKeepers = database.timeKeeperDao().all().map {
            PortableTimeKeeperRecordV1.from(it).withAuthor(it.serverId?.let(timeKeeperAuthors::get))
        }
        uniqueIds(timeKeepers.map { it.id })
        check(timeKeepers.all { it.sessionId in sessionIds && (it.stepId == null || it.stepId in stepIds) }) {
            "Time keeper links to a missing session or step"
        }

        val excluded = mutableSetOf<String>()
        val attachments = PendingAnnotationFileStorage.withStableFiles {
            val pending = staging.resolve("pending")
            if (!pending.mkdir()) throw IOException("Could not stage notebook attachments")
            buildList {
                val attachmentPairs = annotationPairs.map { it.first.attachment to it.second } +
                    jobNotePairs.map { it.first.attachment to it.second }
                for ((recordAttachment, fileName) in attachmentPairs) {
                    val attachment = recordAttachment ?: continue
                    val source = if (fileName != null) {
                        PendingAnnotationFileStorage.resolveExistingFile(
                            context = context,
                            fileName = fileName,
                            contextKey = attachmentContextKey,
                            allowLegacyFallback = allowLegacyAttachmentFallback
                        ) ?: throw IOException("Missing or invalid pending annotation file")
                    } else {
                        val downloaded = downloadedServerAttachments[attachment.id]
                        if (downloaded != null && downloaded.isFile) {
                            downloaded
                        } else {
                            excluded.add(attachment.id)
                            continue
                        }
                    }
                    val staged = pending.resolve(attachment.id)
                    source.inputStream().use { input ->
                        staged.outputStream().use { output ->
                            val buffer = ByteArray(128 * 1024)
                            while (true) {
                                checkCancelled()
                                val count = input.read(buffer)
                                if (count < 0) break
                                output.write(buffer, 0, count)
                            }
                        }
                    }
                    add(NotebookBackupPayload.Source(NotebookBackupPayload.EntryKind.Attachment, attachment.id, staged))
                }
            }
        }
        val included = attachments.mapTo(mutableSetOf()) { it.identifier }
        for (annotation in annotations) annotation.validateAttachmentCoverage(included, excluded)
        check(annotations.none { annotation -> instrumentJobNotes.any { it.id == annotation.id } }) { "Job note reuses an annotation ID" }
        for (note in instrumentJobNotes) note.validateAttachmentCoverage(included, excluded)
        val pendingOperations = database.outboxDao().fetchAll().map(PortablePendingOperationV1::from)
        uniqueIds(pendingOperations.map { it.id })
        for (operation in pendingOperations) operation.requireAttachments(included)
        return Contents(
            database.openHelper.readableDatabase.version.toString(), provenance, projects, labGroups,
            storageObjects, storedReagents, reagentActions,
            instruments, instrumentUsages, instrumentJobs, instrumentJobNotes, instrumentJobAnnotations,
            metadataTables, favouriteMetadataOptions, transcriptionTerms,
            protocols, protocolRatings, stepVariations, sessions, reagents, links,
            annotations, timeKeepers, pendingOperations, attachments.sortedBy { it.identifier }, excluded
        )
    }

    private inline fun <reified T> records(
        identifier: String, values: List<T>, directory: File, checkCancelled: () -> Unit, crossinline id: (T) -> String
    ): NotebookBackupPayload.Source? {
        if (values.isEmpty()) return null
        val file = directory.resolve(identifier)
        file.bufferedWriter(Charsets.UTF_8).use { writer ->
            for (record in values.sortedBy { id(it) }) {
                checkCancelled()
                writer.write(Json.encodeToString(record))
                writer.write("\n")
            }
        }
        return NotebookBackupPayload.Source(NotebookBackupPayload.EntryKind.Records, identifier, file)
    }

    private fun uniqueIds(ids: List<String>): Set<String> = ids.toSet().also {
        check(it.size == ids.size) { "Duplicate notebook record ID" }
    }

    private data class Contents(
        val schemaVersion: String,
        val provenance: List<PortableNotebookProvenanceRecordV1>,
        val projects: List<PortableProjectRecordV1>,
        val labGroups: List<PortableLabGroupRecordV1>,
        val storageObjects: List<PortableStorageObjectRecordV1>,
        val storedReagents: List<PortableStoredReagentRecordV1>,
        val reagentActions: List<PortableReagentActionRecordV1>,
        val instruments: List<PortableInstrumentRecordV1>,
        val instrumentUsages: List<PortableInstrumentUsageRecordV1>,
        val instrumentJobs: List<PortableInstrumentJobRecordV1>,
        val instrumentJobNotes: List<PortableInstrumentJobNoteRecordV1>,
        val instrumentJobAnnotations: List<PortableInstrumentJobAnnotationRecordV1>,
        val metadataTables: List<PortableMetadataTableRecordV1>,
        val favouriteMetadataOptions: List<PortableFavouriteMetadataOptionRecordV1>,
        val transcriptionTerms: List<PortableTranscriptionTermRecordV1>,
        val protocols: List<PortableProtocolRecordV1>,
        val protocolRatings: List<PortableProtocolRatingRecordV1>,
        val stepVariations: List<PortableStepVariationRecordV1>,
        val sessions: List<PortableSessionRecordV1>,
        val reagents: List<PortableReagentRecordV1>,
        val stepReagents: List<PortableStepReagentRecordV1>,
        val annotations: List<PortableAnnotationRecordV1>,
        val timeKeepers: List<PortableTimeKeeperRecordV1>,
        val pendingOperations: List<PortablePendingOperationV1>,
        val attachments: List<NotebookBackupPayload.Source>,
        val excluded: Set<String>
    )
}
