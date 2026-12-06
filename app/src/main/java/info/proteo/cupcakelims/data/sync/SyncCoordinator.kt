package info.proteo.cupcakelims.data.sync

import info.proteo.cupcakelims.instrument.data.InstrumentRepository
import info.proteo.cupcakelims.job.data.JobRepository
import info.proteo.cupcakelims.labgroup.data.LabGroupRepository
import info.proteo.cupcakelims.project.data.ProjectRepository
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import info.proteo.cupcakelims.session.data.SessionRepository
import info.proteo.cupcakelims.storage.data.ReagentRepository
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
    private val projectRepository: ProjectRepository
) {
    suspend fun syncAll(instanceId: String?, pullAll: Boolean) {
        outboxRepository.replayPending(instanceId) { entry ->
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
                OutboxOperationType.CREATE_REAGENT_ACTION ->
                    reagentRepository.syncLocallyCreatedReagentAction(instanceId, entry.relatedClientId)
                OutboxOperationType.CREATE_TEXT_ANNOTATION ->
                    sessionRepository.syncLocallyCreatedStepAnnotation(instanceId, entry.relatedClientId)
                OutboxOperationType.CREATE_FILE_ANNOTATION ->
                    sessionRepository.syncLocallyCreatedFileAnnotation(instanceId, entry.relatedClientId)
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
        }
    }
}
