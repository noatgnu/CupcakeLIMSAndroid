package info.proteo.cupcakelims.data.sync

import info.proteo.cupcakelims.data.backup.RestoredNotebookSummary
import info.proteo.cupcakelims.data.backup.TutorialNotebook
import info.proteo.cupcakelims.instrument.data.InstrumentRepository
import info.proteo.cupcakelims.job.data.JobNotesRepository
import info.proteo.cupcakelims.job.data.JobRepository
import info.proteo.cupcakelims.labgroup.data.LabGroupRepository
import info.proteo.cupcakelims.metadata.data.FavouriteMetadataOptionRepository
import info.proteo.cupcakelims.metadata.data.LocalSdrfAttachCoordinator
import info.proteo.cupcakelims.metadata.data.MetadataTableCacheStore
import info.proteo.cupcakelims.metadata.data.QueuedAddMetadataColumnPayload
import info.proteo.cupcakelims.metadata.data.QueuedBulkMetadataColumnValuesPayload
import info.proteo.cupcakelims.metadata.data.QueuedMetadataValueUpdatePayload
import info.proteo.cupcakelims.project.data.ProjectRepository
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import info.proteo.cupcakelims.session.data.SessionNotesRepository
import info.proteo.cupcakelims.session.data.SessionRepository
import info.proteo.cupcakelims.session.data.SetSessionAnnotationMetadataValuePayload
import info.proteo.cupcakelims.storage.data.ReagentRepository
import info.proteo.cupcakelims.storage.data.StorageLocationRepository
import info.proteo.cupcakelims.transcription.data.TranscriptionTermRepository
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SyncCoordinator @Inject constructor(
    private val outboxRepository: OutboxRepository,
    private val protocolRepository: ProtocolRepository,
    private val sessionRepository: SessionRepository,
    private val jobRepository: JobRepository,
    private val labGroupRepository: LabGroupRepository,
    private val instrumentRepository: InstrumentRepository,
    private val reagentRepository: ReagentRepository,
    private val storageLocationRepository: StorageLocationRepository,
    private val projectRepository: ProjectRepository,
    private val favouriteMetadataOptionRepository: FavouriteMetadataOptionRepository,
    private val sessionNotesRepository: SessionNotesRepository,
    private val jobNotesRepository: JobNotesRepository,
    private val transcriptionTermRepository: TranscriptionTermRepository,
    private val localSdrfAttachCoordinator: LocalSdrfAttachCoordinator
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun syncAll(instanceId: String?, pullAll: Boolean) {
        if (RestoredNotebookSummary.isRestoredKey(instanceId) || TutorialNotebook.isTutorialKey(instanceId)) return
        val remappedColumnIds = mutableMapOf<Long, Long>()
        outboxRepository.replayPending(
            instanceId = instanceId,
            onEntryFailedOrRejected = { entry ->
                if (entry.operationType == OutboxOperationType.ATTACH_LOCAL_SDRF_TO_JOB.wireValue) {
                    localSdrfAttachCoordinator.markDetachedForEntry(entry)
                }
            }
        ) { entry ->
            when (OutboxOperationType.fromWireValue(entry.operationType)) {
                OutboxOperationType.CREATE_PROJECT ->
                    projectRepository.syncLocallyCreatedProject(instanceId, entry.relatedClientId)
                OutboxOperationType.CREATE_PROTOCOL ->
                    protocolRepository.syncLocallyCreatedProtocol(instanceId, entry.relatedClientId)
                OutboxOperationType.CREATE_SECTION ->
                    protocolRepository.syncLocallyCreatedSection(instanceId, entry.relatedClientId)
                OutboxOperationType.CREATE_STEP ->
                    protocolRepository.syncLocallyCreatedStep(instanceId, entry.relatedClientId)
                OutboxOperationType.CREATE_STEP_REAGENT ->
                    protocolRepository.syncLocallyCreatedStepReagent(instanceId, entry.relatedClientId)
                OutboxOperationType.CREATE_SESSION ->
                    sessionRepository.syncLocallyCreatedSession(instanceId, entry.relatedClientId)
                OutboxOperationType.CREATE_JOB ->
                    jobRepository.syncLocallyCreatedJob(instanceId, entry.relatedClientId)
                OutboxOperationType.CREATE_BOOKING ->
                    instrumentRepository.syncLocallyCreatedBooking(instanceId, entry.relatedClientId)
                OutboxOperationType.CREATE_STORED_REAGENT ->
                    reagentRepository.syncLocallyCreatedStoredReagent(instanceId, entry.relatedClientId)
                OutboxOperationType.UPDATE_STORED_REAGENT ->
                    reagentRepository.syncLocallyUpdatedStoredReagent(instanceId, entry.relatedClientId)
                OutboxOperationType.DELETE_STORED_REAGENT -> {
                    val serverId = entry.payloadJson?.toLongOrNull() ?: return@replayPending
                    reagentRepository.syncDeletedStoredReagent(instanceId, serverId)
                }
                OutboxOperationType.UPDATE_STORAGE_LOCATION_ACCESS -> {
                    val serverId = entry.relatedClientId.toLongOrNull() ?: return@replayPending
                    storageLocationRepository.syncLocallyUpdatedLocationAccess(instanceId, serverId)
                }
                OutboxOperationType.CREATE_REAGENT_ACTION ->
                    reagentRepository.syncLocallyCreatedReagentAction(instanceId, entry.relatedClientId)
                OutboxOperationType.CREATE_TEXT_ANNOTATION ->
                    sessionRepository.syncLocallyCreatedStepAnnotation(instanceId, entry.relatedClientId)
                OutboxOperationType.CREATE_FILE_ANNOTATION ->
                    sessionRepository.syncLocallyCreatedFileAnnotation(instanceId, entry.relatedClientId)
                OutboxOperationType.SYNC_TIME_KEEPER_ACTION ->
                    sessionRepository.syncLocalTimeKeeperAction(
                        instanceId,
                        entry.relatedClientId,
                        entry.payloadJson ?: "start_timer"
                    )
                OutboxOperationType.CREATE_FAVOURITE_METADATA_OPTION ->
                    favouriteMetadataOptionRepository.syncLocallyCreatedFavourite(instanceId, entry.relatedClientId)
                OutboxOperationType.DELETE_FAVOURITE_METADATA_OPTION -> {
                    val serverId = entry.payloadJson?.toLongOrNull() ?: return@replayPending
                    favouriteMetadataOptionRepository.syncDeletedFavourite(instanceId, serverId)
                }
                OutboxOperationType.CREATE_TRANSCRIPTION_TERM ->
                    transcriptionTermRepository.syncLocallyCreatedTerm(instanceId, entry.relatedClientId)
                OutboxOperationType.UPDATE_TRANSCRIPTION_TERM ->
                    transcriptionTermRepository.syncLocalUpdate(instanceId, entry.relatedClientId)
                OutboxOperationType.DELETE_TRANSCRIPTION_TERM -> {
                    val serverId = entry.payloadJson?.toLongOrNull() ?: return@replayPending
                    transcriptionTermRepository.syncDeletedTerm(instanceId, serverId)
                }
                OutboxOperationType.UPDATE_ANNOTATION_TRANSCRIPTION ->
                    sessionRepository.syncAnnotationTranscription(instanceId, entry.relatedClientId)
                OutboxOperationType.REQUEST_SERVER_TRANSCRIPTION ->
                    sessionRepository.syncServerTranscriptionRequest(instanceId, entry.relatedClientId)
                OutboxOperationType.ADD_METADATA_COLUMN -> {
                    val raw = entry.payloadJson ?: return@replayPending
                    val payload = json.decodeFromString<QueuedAddMetadataColumnPayload>(raw)
                    val serverId = when (payload.scope) {
                        MetadataTableCacheStore.SCOPE_INSTRUMENT ->
                            instrumentRepository.syncQueuedAddMetadataColumn(instanceId, payload)
                        MetadataTableCacheStore.SCOPE_STORED_REAGENT ->
                            reagentRepository.syncQueuedAddMetadataColumn(instanceId, payload)
                        else ->
                            jobRepository.syncQueuedAddMetadataColumn(instanceId, payload)
                    }
                    remappedColumnIds[payload.localColumnId] = serverId
                    outboxRepository.remapMetadataColumnId(instanceId, payload.localColumnId, serverId)
                }
                OutboxOperationType.CREATE_JOB_TEXT_NOTE ->
                    jobNotesRepository.syncLocallyCreatedTextNote(instanceId, entry.relatedClientId)
                OutboxOperationType.CREATE_JOB_FILE_NOTE ->
                    jobNotesRepository.syncLocallyCreatedFileNote(instanceId, entry.relatedClientId)
                OutboxOperationType.UPDATE_JOB_NOTE_TRANSCRIPTION ->
                    jobNotesRepository.syncTranscription(instanceId, entry.relatedClientId)
                OutboxOperationType.REQUEST_JOB_NOTE_TRANSCRIPTION ->
                    jobNotesRepository.syncServerTranscriptionRequest(instanceId, entry.relatedClientId)
                OutboxOperationType.CREATE_SESSION_TEXT_ANNOTATION -> {
                    sessionNotesRepository.syncLocallyCreatedTextNote(instanceId, entry.relatedClientId)
                }
                OutboxOperationType.SET_SESSION_ANNOTATION_METADATA_VALUE -> {
                    val raw = entry.payloadJson ?: return@replayPending
                    val payload = json.decodeFromString<SetSessionAnnotationMetadataValuePayload>(raw)
                    sessionNotesRepository.syncQueuedValue(instanceId, entry.relatedClientId, payload)
                }
                OutboxOperationType.UPDATE_METADATA_COLUMN_VALUE -> {
                    val raw = entry.payloadJson ?: return@replayPending
                    val decoded = json.decodeFromString<QueuedMetadataValueUpdatePayload>(raw)
                    val remappedId = remappedColumnIds[decoded.columnId] ?: decoded.columnId
                    val payload = decoded.copy(columnId = remappedId)
                    when (payload.scope) {
                        MetadataTableCacheStore.SCOPE_INSTRUMENT ->
                            instrumentRepository.syncQueuedUpdateMetadataValue(instanceId, payload)
                        MetadataTableCacheStore.SCOPE_STORED_REAGENT ->
                            reagentRepository.syncQueuedUpdateMetadataValue(instanceId, payload)
                        else -> {
                            val newUpdatedAt = jobRepository.syncQueuedUpdateMetadataColumnValue(instanceId, payload)
                            outboxRepository.restampMetadataExpectation(
                                instanceId, payload.columnId, payload.expectedUpdatedAt, newUpdatedAt, entry.id
                            )
                        }
                    }
                }
                OutboxOperationType.BULK_UPDATE_METADATA_COLUMN_VALUES -> {
                    val raw = entry.payloadJson ?: return@replayPending
                    val decoded = json.decodeFromString<QueuedBulkMetadataColumnValuesPayload>(raw)
                    val remappedId = remappedColumnIds[decoded.columnId] ?: decoded.columnId
                    val payload = decoded.copy(columnId = remappedId)
                    val newUpdatedAt = jobRepository.syncQueuedBulkUpdateMetadataColumnValues(instanceId, payload)
                    outboxRepository.restampMetadataExpectation(
                        instanceId, payload.columnId, payload.expectedUpdatedAt, newUpdatedAt, entry.id
                    )
                }
                OutboxOperationType.ATTACH_LOCAL_SDRF_TO_JOB ->
                    localSdrfAttachCoordinator.syncQueuedAttach(instanceId, entry)
            }
        }
        if (pullAll) {
            protocolRepository.refetchAll(instanceId)
            protocolRepository.refetchStepReagents(instanceId)
            sessionRepository.refetchAll(instanceId)
            jobRepository.refetchAll(instanceId)
            labGroupRepository.refetchAll(instanceId)
            instrumentRepository.refetchAll(instanceId)
            projectRepository.refetchAll(instanceId)
            runCatching { transcriptionTermRepository.refetchAll(instanceId) }
        }
        runCatching { transcriptionTermRepository.importDeviceListIfNeeded(instanceId) }
    }
}
