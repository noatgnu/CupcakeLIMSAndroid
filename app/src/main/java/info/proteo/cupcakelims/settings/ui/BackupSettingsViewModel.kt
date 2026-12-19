package info.proteo.cupcakelims.settings.ui

import info.proteo.cupcakelims.data.backup.ReconciliationCandidateRow
import info.proteo.cupcakelims.sync.ui.operationLabel
import info.proteo.cupcakelims.data.sync.OutboxOutcome
import info.proteo.cupcakelims.data.sync.OutboxRepository
import info.proteo.cupcakelims.data.sync.SyncCoordinator
import info.proteo.cupcakelims.data.backup.sharesServer
import info.proteo.cupcakelims.data.backup.DeletedResourceQuery
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.data.backup.ServerIdentityMatch
import info.proteo.cupcakelims.data.backup.BackupReplayRequestDto
import info.proteo.cupcakelims.data.backup.BackupReplayException
import info.proteo.cupcakelims.data.backup.BackupReplayRepository
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import info.proteo.cupcakelims.BuildConfig
import info.proteo.cupcakelims.R
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.network.ForceOfflineController
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.core.storage.isRestored
import info.proteo.cupcakelims.data.backup.NotebookBackupExport
import info.proteo.cupcakelims.data.backup.NotebookBackupRestore
import info.proteo.cupcakelims.data.backup.NotebookReconciliation
import info.proteo.cupcakelims.data.backup.ReconciliationApplySummary
import info.proteo.cupcakelims.data.backup.ReconciliationPlanSummary
import info.proteo.cupcakelims.data.backup.PortablePendingOperationV1
import info.proteo.cupcakelims.data.backup.RestoredNotebookMetadata
import info.proteo.cupcakelims.data.backup.RestoredNotebookSummary
import info.proteo.cupcakelims.data.backup.SyncedServerAttachmentCandidate
import info.proteo.cupcakelims.data.backup.TutorialNotebook
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.db.NotebookRecoveryImport
import info.proteo.cupcakelims.data.sync.SyncTrigger
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import info.proteo.cupcakelims.session.data.SessionRepository
import java.io.File
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface BackupExportUiState {
    data object Idle : BackupExportUiState
    data class InProgress(val stageLabel: String) : BackupExportUiState
    data class ReadyToSave(val suggestedFileName: String) : BackupExportUiState
    data class Completed(val message: String) : BackupExportUiState
    data class Failed(val message: String) : BackupExportUiState
}

sealed interface BackupRestoreUiState {
    data object Idle : BackupRestoreUiState
    data object Restoring : BackupRestoreUiState
    data class Restored(
        val summary: RestoredNotebookSummary,
        val sessionsCount: Int,
        val protocolsCount: Int,
        val annotationsCount: Int
    ) : BackupRestoreUiState
    data class Failed(val message: String) : BackupRestoreUiState
}

data class ActiveRestoredDetails(
    val label: String,
    val restoredAtEpochMillis: Long,
    val sourcePlatform: String,
    val sourceAppVersion: String,
    val sourceSchemaVersion: String,
    val sourceBaseUrl: String?,
    val sourceUsername: String?,
    val excludedAttachmentIds: List<String>,
    val pausedOperations: List<PausedOperationRow>
)

data class PausedOperationRow(
    val id: String,
    val operation: String,
    val targetKind: String,
    val relatedId: String,
    val sourceState: String
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BackupSettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val instanceRepository: InstanceRepository,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val sessionRepository: SessionRepository,
    private val forceOfflineController: ForceOfflineController,
    private val syncTrigger: SyncTrigger,
    private val backupReplayRepository: BackupReplayRepository,
    private val syncCoordinator: SyncCoordinator,
    private val outboxRepository: OutboxRepository
) : ViewModel() {

    val activeContext: StateFlow<ActiveContext> = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), instanceRepository.currentContext())

    val knownInstances: StateFlow<List<KnownInstance>> = instanceRepository.knownInstances
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val canDownloadSyncedAttachments: StateFlow<Boolean> =
        combine(activeContext, forceOfflineController.isForceOffline) { ctx, forceOffline ->
            ctx is ActiveContext.Instance && !forceOffline
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _syncedServerAttachments = MutableStateFlow<List<SyncedServerAttachmentCandidate>>(emptyList())
    val syncedServerAttachmentCount: StateFlow<Int> = _syncedServerAttachments
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val restoredNotebooks: StateFlow<List<RestoredNotebookSummary>> = instanceRepository.restoredNotebooks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val lastVerifiedBackupMillis: StateFlow<Long?> = activeContext
        .flatMapLatest { ctx ->
            val key = PendingAnnotationFileStorage.contextKey(ctx.instanceIdOrNull())
            instanceRepository.observeLastVerifiedBackup(key)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val activeRestoredDetails: StateFlow<ActiveRestoredDetails?> = activeContext
        .map { ctx ->
            val restored = (ctx as? ActiveContext.Restored)?.notebook ?: return@map null
            val dbFile = databaseProvider.databaseFile(restored.storageKey)
            val meta = withContext(Dispatchers.IO) { RestoredNotebookMetadata.load(dbFile) }
            if (meta != null) {
                ActiveRestoredDetails(
                    label = meta.label,
                    restoredAtEpochMillis = meta.restoredAtEpochMillis,
                    sourcePlatform = meta.summary.sourcePlatform,
                    sourceAppVersion = meta.sourceAppVersion,
                    sourceSchemaVersion = meta.sourceSchemaVersion,
                    sourceBaseUrl = meta.sourceBaseUrl,
                    sourceUsername = meta.sourceUsername,
                    excludedAttachmentIds = meta.excludedAttachmentIds,
                    pausedOperations = meta.pausedPendingOperations.map { op ->
                        PausedOperationRow(
                            id = op.id,
                            operation = op.operation,
                            targetKind = op.targetKind.name.lowercase(),
                            relatedId = op.relatedId,
                            sourceState = op.sourceState.name.lowercase()
                        )
                    }
                )
            } else {
                ActiveRestoredDetails(
                    label = restored.label,
                    restoredAtEpochMillis = restored.restoredAtEpochMillis,
                    sourcePlatform = restored.sourcePlatform,
                    sourceAppVersion = restored.sourceAppVersion,
                    sourceSchemaVersion = "",
                    sourceBaseUrl = restored.sourceBaseUrl,
                    sourceUsername = restored.sourceUsername,
                    excludedAttachmentIds = emptyList(),
                    pausedOperations = emptyList()
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _exportState = MutableStateFlow<BackupExportUiState>(BackupExportUiState.Idle)
    val exportState: StateFlow<BackupExportUiState> = _exportState.asStateFlow()

    private val _restoreState = MutableStateFlow<BackupRestoreUiState>(BackupRestoreUiState.Idle)
    val restoreState: StateFlow<BackupRestoreUiState> = _restoreState.asStateFlow()

    private val _reconciliationPlan = MutableStateFlow<ReconciliationPlanSummary?>(null)
    val reconciliationPlan: StateFlow<ReconciliationPlanSummary?> = _reconciliationPlan.asStateFlow()

    private val _reconciliationResult = MutableStateFlow<ReconciliationApplySummary?>(null)
    val reconciliationResult: StateFlow<ReconciliationApplySummary?> = _reconciliationResult.asStateFlow()

    private val _replaySend = MutableStateFlow<ReplaySendUiState>(ReplaySendUiState.Idle)
    val replaySend: StateFlow<ReplaySendUiState> = _replaySend.asStateFlow()
    private var appliedCandidates: Map<String, ReconciliationCandidateRow> = emptyMap()
    private var appliedRelinkIds: Set<String> = emptySet()
    private var appliedOriginalOperations: Map<String, PortablePendingOperationV1> = emptyMap()

    private val _reconciliationError = MutableStateFlow<String?>(null)
    val reconciliationError: StateFlow<String?> = _reconciliationError.asStateFlow()

    private val _accountApproval = MutableStateFlow<AccountApprovalUiState>(AccountApprovalUiState.Idle)
    val accountApproval: StateFlow<AccountApprovalUiState> = _accountApproval.asStateFlow()

    private val _parentCheck = MutableStateFlow<ParentCheckUiState>(ParentCheckUiState.Idle)
    val parentCheck: StateFlow<ParentCheckUiState> = _parentCheck.asStateFlow()

    private var parentBlocks: Map<String, NotebookReconciliation.ParentBlock> = emptyMap()

    private val _relinkOptions = MutableStateFlow<Map<String, List<NotebookReconciliation.RelinkOption>>>(emptyMap())
    internal val relinkOptions: StateFlow<Map<String, List<NotebookReconciliation.RelinkOption>>> = _relinkOptions.asStateFlow()

    private val _relinks = MutableStateFlow<Map<String, NotebookReconciliation.Relink>>(emptyMap())
    internal val relinks: StateFlow<Map<String, NotebookReconciliation.Relink>> = _relinks.asStateFlow()

    private val parentBlockReasons: Map<String, String>
        get() = parentBlocks.filterKeys { it !in _relinks.value }.mapValues { it.value.reason }

    internal val blockedParents: Map<String, NotebookReconciliation.ServerParent>
        get() = parentBlocks.mapValues { it.value.parent }

    internal fun chooseRelink(targetInstance: KnownInstance, operationId: String, option: NotebookReconciliation.RelinkOption) {
        val block = parentBlocks[operationId] ?: return
        _relinks.value = _relinks.value + (operationId to NotebookReconciliation.Relink(option.parentClientId, option.parent, option.label, block.parent, option.recreation))
        viewModelScope.launch { evaluatePlan(targetInstance) }
    }

    fun clearRelink(targetInstance: KnownInstance, operationId: String) {
        _relinks.value = _relinks.value - operationId
        viewModelScope.launch { evaluatePlan(targetInstance) }
    }

    private val approvedRequest: BackupReplayRequestDto?
        get() = (_accountApproval.value as? AccountApprovalUiState.Request)?.request?.takeIf { it.status == "approved" }

    private val _isReconciling = MutableStateFlow(false)
    val isReconciling: StateFlow<Boolean> = _isReconciling.asStateFlow()

    private var stagedExport: NotebookBackupExport.StagedExport? = null
    private var exportJob: Job? = null

    fun refreshSyncedAttachmentCandidates() {
        val instanceId = activeContext.value.instanceIdOrNull()
        viewModelScope.launch {
            _syncedServerAttachments.value = runCatching {
                val db = withContext(Dispatchers.IO) { databaseProvider.databaseFor(instanceId) }
                NotebookBackupExport.syncedServerAttachments(db)
            }.getOrDefault(emptyList())
        }
    }

    fun startExport(passphrase: String, includeSyncedAttachments: Boolean = false) {
        if (exportJob?.isActive == true) return
        discardStagedExport()
        val ctx = activeContext.value
        if (ctx is ActiveContext.Tutorial) {
            exportJob = viewModelScope.launch {
                _exportState.value = BackupExportUiState.InProgress("Encrypting and verifying")
                delay(600)
                TutorialNotebook.reportSimulatedAction("exported an encrypted backup")
                _exportState.value = BackupExportUiState.Completed(
                    "Simulated in tutorial: the notebook was encrypted with your passphrase and verified. In your own notebook, Cupcake now asks where to save the .cupcakebackup file."
                )
            }
            return
        }
        val instanceId = ctx.instanceIdOrNull()
        val contextKey = PendingAnnotationFileStorage.contextKey(instanceId)
        val allowLegacyFallback = !ctx.isRestored()
        val shouldDownload = includeSyncedAttachments && canDownloadSyncedAttachments.value

        exportJob = viewModelScope.launch {
            try {
                val db = withContext(Dispatchers.IO) { databaseProvider.databaseFor(instanceId) }
                val candidates = if (shouldDownload) {
                    NotebookBackupExport.syncedServerAttachments(db)
                } else {
                    emptyList()
                }
                val staged = NotebookBackupExport.prepareVerified(
                    context = context,
                    database = db,
                    attachmentContextKey = contextKey,
                    allowLegacyAttachmentFallback = allowLegacyFallback,
                    passphrase = passphrase,
                    appVersion = BuildConfig.VERSION_NAME,
                    serverAttachmentsToDownload = candidates,
                    downloadServerAttachment = if (shouldDownload) {
                        { candidate, target ->
                            sessionRepository.downloadAnnotationMedia(candidate.fileUrl, target).getOrThrow()
                        }
                    } else {
                        null
                    },
                    onStage = { stage ->
                        _exportState.value = BackupExportUiState.InProgress(stage.label)
                        postProgressNotification(stage.label, ongoing = true)
                    }
                )
                stagedExport = staged
                cancelProgressNotification()
                _exportState.value = BackupExportUiState.ReadyToSave(NotebookBackupExport.defaultBackupFileName())
            } catch (e: Exception) {
                cancelProgressNotification()
                _exportState.value = BackupExportUiState.Failed(e.message ?: "Backup export failed.")
            }
        }
    }

    fun onExportDestinationSelected(uri: Uri?) {
        val staged = stagedExport
        if (uri == null || staged == null) {
            discardStagedExport()
            _exportState.value = BackupExportUiState.Idle
            return
        }
        val contextKey = PendingAnnotationFileStorage.contextKey(activeContext.value.instanceIdOrNull())
        exportJob = viewModelScope.launch {
            try {
                val readBack = NotebookBackupExport.writeAndVerifyToUri(
                    context = context,
                    staged = staged,
                    destinationUri = uri,
                    onStage = { stage ->
                        _exportState.value = BackupExportUiState.InProgress(stage.label)
                        postProgressNotification(stage.label, ongoing = true)
                    }
                )
                val summary = staged.summary
                discardStagedExport()
                cancelProgressNotification()
                when (readBack) {
                    NotebookBackupExport.ReadBackResult.Verified -> {
                        instanceRepository.recordVerifiedBackup(contextKey)
                        _exportState.value = BackupExportUiState.Completed(
                            buildExportMessage(summary, "Saved copy read back and hash verified.")
                        )
                    }
                    NotebookBackupExport.ReadBackResult.SkippedUnavailable -> {
                        instanceRepository.recordVerifiedBackup(contextKey)
                        _exportState.value = BackupExportUiState.Completed(
                            buildExportMessage(summary, "Encrypted archive verified before saving.")
                        )
                    }
                    NotebookBackupExport.ReadBackResult.Mismatch -> {
                        _exportState.value = BackupExportUiState.Failed(
                            "The saved file did not match the verified backup checksum. Please export again to a reliable location."
                        )
                    }
                }
            } catch (e: Exception) {
                discardStagedExport()
                cancelProgressNotification()
                _exportState.value = BackupExportUiState.Failed(e.message ?: "Could not save the encrypted backup.")
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
        discardStagedExport()
        cancelProgressNotification()
        _exportState.value = BackupExportUiState.Idle
    }

    fun resetExportState() {
        discardStagedExport()
        _exportState.value = BackupExportUiState.Idle
    }

    fun restoreFromUri(uri: Uri, passphrase: String, customLabel: String?) {
        _restoreState.value = BackupRestoreUiState.Restoring
        viewModelScope.launch {
            val tempCopy = File(context.cacheDir, "cupcake-import-${UUID.randomUUID()}.cupcakebackup")
            try {
                withContext(Dispatchers.IO) {
                    val input = context.contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("Could not open the selected backup file.")
                    input.use { stream ->
                        tempCopy.outputStream().buffered().use { out ->
                            stream.copyTo(out)
                        }
                    }
                }
                val result = NotebookBackupRestore.restore(
                    context = context,
                    backupFile = tempCopy,
                    passphrase = passphrase,
                    label = customLabel?.trim()?.takeIf { it.isNotEmpty() }
                )
                instanceRepository.registerRestoredNotebook(result.metadata.summary, openImmediately = false)
                _restoreState.value = BackupRestoreUiState.Restored(
                    summary = result.metadata.summary,
                    sessionsCount = result.metadata.recordCounts["sessions"] ?: 0,
                    protocolsCount = result.metadata.recordCounts["protocols"] ?: 0,
                    annotationsCount = result.metadata.recordCounts["annotations"] ?: 0
                )
            } catch (e: NotebookBackupRestore.RestoreException) {
                _restoreState.value = BackupRestoreUiState.Failed(restoreFailureMessage(e))
            } catch (e: Exception) {
                _restoreState.value = BackupRestoreUiState.Failed(e.message ?: "Restore failed.")
            } finally {
                tempCopy.delete()
            }
        }
    }

    fun recoverFromRecoveryZipUri(uri: Uri, onRecovered: () -> Unit) {
        _restoreState.value = BackupRestoreUiState.Restoring
        viewModelScope.launch {
            val tempCopy = File(context.cacheDir, "cupcake-recovery-import-${UUID.randomUUID()}.zip")
            try {
                withContext(Dispatchers.IO) {
                    val input = context.contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("Could not open the selected recovery ZIP.")
                    input.use { stream ->
                        tempCopy.outputStream().buffered().use { out ->
                            stream.copyTo(out)
                        }
                    }
                }
                val result = NotebookRecoveryImport.recover(context = context, zipFile = tempCopy)
                instanceRepository.registerRestoredNotebook(result.metadata.summary, openImmediately = true)
                _restoreState.value = BackupRestoreUiState.Idle
                onRecovered()
            } catch (e: NotebookRecoveryImport.RecoveryImportException) {
                val message = when (e.failure) {
                    NotebookRecoveryImport.Failure.InvalidArchive -> "This file is not a valid Cupcake recovery ZIP."
                    NotebookRecoveryImport.Failure.UnsupportedArchive -> "This recovery ZIP format is not supported."
                    NotebookRecoveryImport.Failure.UnreadableStore -> "The notebook database inside the recovery ZIP could not be opened or migrated."
                    NotebookRecoveryImport.Failure.SizeLimitExceeded -> "The recovery ZIP exceeds the supported size limit."
                }
                _restoreState.value = BackupRestoreUiState.Failed(message)
            } catch (e: Exception) {
                _restoreState.value = BackupRestoreUiState.Failed(e.message ?: "Recovery from ZIP failed.")
            } finally {
                tempCopy.delete()
            }
        }
    }

    fun resetRestoreState() {
        _restoreState.value = BackupRestoreUiState.Idle
    }

    fun openRestoredNotebook(summary: RestoredNotebookSummary, onOpened: () -> Unit) {
        viewModelScope.launch {
            instanceRepository.switchToRestoredNotebook(summary)
            onOpened()
        }
    }

    fun removeRestoredNotebook(summary: RestoredNotebookSummary) {
        viewModelScope.launch {
            instanceRepository.removeRestoredNotebook(summary)
        }
    }

    fun leaveRestoredNotebook(onLeft: () -> Unit) {
        viewModelScope.launch {
            instanceRepository.leaveActiveContext()
            onLeft()
        }
    }

    fun resetReconciliation() {
        _reconciliationPlan.value = null
        _reconciliationResult.value = null
        _reconciliationError.value = null
        _isReconciling.value = false
        _replaySend.value = ReplaySendUiState.Idle
        _accountApproval.value = AccountApprovalUiState.Idle
        _parentCheck.value = ParentCheckUiState.Idle
        parentBlocks = emptyMap()
        _relinkOptions.value = emptyMap()
        _relinks.value = emptyMap()
    }

    fun evaluateReconciliation(targetInstance: KnownInstance) {
        _accountApproval.value = AccountApprovalUiState.Idle
        _parentCheck.value = ParentCheckUiState.Idle
        parentBlocks = emptyMap()
        _relinkOptions.value = emptyMap()
        _relinks.value = emptyMap()
        viewModelScope.launch {
            evaluatePlan(targetInstance)
            checkParents(targetInstance)
            if (_reconciliationPlan.value?.serverMatch is ServerIdentityMatch.SameServerDifferentAccount) {
                loadAccountApproval(targetInstance)
            }
        }
    }

    fun recheckParents(targetInstance: KnownInstance) {
        viewModelScope.launch { checkParents(targetInstance) }
    }

    private suspend fun checkParents(targetInstance: KnownInstance) {
        val restored = (activeContext.value as? ActiveContext.Restored)?.notebook ?: return
        val plan = _reconciliationPlan.value
        parentBlocks = emptyMap()
        _relinkOptions.value = emptyMap()
        _relinks.value = emptyMap()
        if (plan == null || !plan.serverMatch.sharesServer) {
            _parentCheck.value = ParentCheckUiState.Idle
            return
        }
        _parentCheck.value = ParentCheckUiState.Checking
        val parents = runCatching {
            val restoredDb = withContext(Dispatchers.IO) { databaseProvider.databaseFor(restored.storageKey) }
            NotebookReconciliation.serverParents(restoredDb, plan.candidates)
        }.getOrElse {
            _parentCheck.value = ParentCheckUiState.Failed(PARENT_CHECK_FAILED)
            return
        }
        val items = parents.values.flatten().map { DeletedResourceQuery(it.type, it.id) }
        backupReplayRepository.checkAvailability(targetInstance, items)
            .onSuccess { availability ->
                parentBlocks = NotebookReconciliation.parentBlocks(parents, availability)
                _parentCheck.value = ParentCheckUiState.Done(parentBlocks.size)
                loadRelinkOptions(restored.storageKey, plan, targetInstance)
            }
            .onFailure { error ->
                _parentCheck.value = ParentCheckUiState.Failed(
                    if (error is BackupReplayException) {
                        "Sign in to ${targetInstance.label} to check that the records these changes belong to still exist. Changes the server refuses will be listed under Sync Issues."
                    } else {
                        PARENT_CHECK_FAILED
                    }
                )
            }
        evaluatePlan(targetInstance)
    }

    private suspend fun loadRelinkOptions(restoredKey: String, plan: ReconciliationPlanSummary, targetInstance: KnownInstance) {
        val relinkable = plan.candidates.mapNotNull { candidate ->
            val block = parentBlocks[candidate.id] ?: return@mapNotNull null
            if (NotebookReconciliation.relinkableParentType(candidate.operation, block.parent) == null) null else candidate to block
        }
        if (relinkable.isEmpty()) return
        val unconfirmed = runCatching {
            val restoredDb = withContext(Dispatchers.IO) { databaseProvider.databaseFor(restoredKey) }
            val targetDb = withContext(Dispatchers.IO) { databaseProvider.openDetachedDatabase(targetInstance.id) }
            try {
                relinkable.associate { (candidate, block) ->
                    candidate.id to NotebookReconciliation.relinkOptions(candidate, block.parent, restoredDb, targetDb, restoredKey)
                }
            } finally {
                withContext(Dispatchers.IO) { targetDb.close() }
            }
        }.getOrElse { return }
        val items = unconfirmed.values.flatten().flatMap { it.availabilityItems }.map { DeletedResourceQuery(it.type, it.id) }
        val availability = if (items.isEmpty()) emptyList() else backupReplayRepository.checkAvailability(targetInstance, items).getOrDefault(emptyList())
        val sameAccount = plan.serverMatch == ServerIdentityMatch.ExactMatch
        _relinkOptions.value = unconfirmed.mapValues {
            NotebookReconciliation.confirmedRelinkOptions(it.value, availability, ownerMustBeConfirmed = sameAccount)
        }
    }

    fun checkAccountApproval(targetInstance: KnownInstance) {
        viewModelScope.launch { loadAccountApproval(targetInstance) }
    }

    fun requestAccountApproval(targetInstance: KnownInstance, reason: String) {
        val restored = (activeContext.value as? ActiveContext.Restored)?.notebook ?: return
        val plan = _reconciliationPlan.value ?: return
        val previous = (_accountApproval.value as? AccountApprovalUiState.Request)?.request
        val requested = previous?.operationIds.orEmpty().toSet()
        val coverage = NotebookReconciliation.approvalCoverage(plan, requested)
        if (coverage.uncovered.isEmpty()) return
        val covered = coverage.replacement
        _isReconciling.value = true
        viewModelScope.launch {
            val sourceUser = (plan.serverMatch as? ServerIdentityMatch.SameServerDifferentAccount)?.sourceUser.orEmpty()
            val fullReason = listOfNotNull(
                previous?.let { "Replaces request #${it.id}, adding changes chosen after it was sent." },
                reason.trim().takeIf(String::isNotEmpty)
            ).joinToString(" ")
            backupReplayRepository.createRequest(restored.storageKey, targetInstance, sourceUser, covered, fullReason)
                .onSuccess { _accountApproval.value = AccountApprovalUiState.Request(it) }
                .onFailure { error ->
                    if (error is ApiError.Http && error.status == 403) {
                        _accountApproval.value = AccountApprovalUiState.BlockedByServer
                    } else {
                        _reconciliationError.value = "Could not send the approval request: ${error.message}"
                    }
                }
            _isReconciling.value = false
        }
    }

    fun requestAccountApprovalAgain(targetInstance: KnownInstance) {
        val restored = (activeContext.value as? ActiveContext.Restored)?.notebook ?: return
        backupReplayRepository.clearStoredRequest(restored.storageKey, targetInstance)
        _accountApproval.value = AccountApprovalUiState.NotRequested
    }

    private suspend fun loadAccountApproval(targetInstance: KnownInstance) {
        val restored = (activeContext.value as? ActiveContext.Restored)?.notebook ?: return
        _accountApproval.value = AccountApprovalUiState.Checking
        val requestId = backupReplayRepository.storedRequestId(restored.storageKey, targetInstance)
        _accountApproval.value = if (requestId != null) {
            backupReplayRepository.request(targetInstance, requestId).fold(
                onSuccess = { AccountApprovalUiState.Request(it) },
                onFailure = { approvalUnavailable(targetInstance, it) }
            )
        } else {
            backupReplayRepository.allowsApproval(targetInstance).fold(
                onSuccess = { if (it) AccountApprovalUiState.NotRequested else AccountApprovalUiState.BlockedByServer },
                onFailure = { approvalUnavailable(targetInstance, it) }
            )
        }
        evaluatePlan(targetInstance)
    }

    private fun approvalUnavailable(targetInstance: KnownInstance, error: Throwable): AccountApprovalUiState =
        AccountApprovalUiState.Unavailable(
            if (error is BackupReplayException) {
                error.message.orEmpty()
            } else {
                "Could not reach ${targetInstance.label} to check approval. Try again when you are online."
            }
        )

    private suspend fun evaluatePlan(targetInstance: KnownInstance) {
        val restored = (activeContext.value as? ActiveContext.Restored)?.notebook ?: return
        _reconciliationError.value = null
        run {
            try {
                val restoredDbFile = databaseProvider.databaseFile(restored.storageKey)
                val meta = withContext(Dispatchers.IO) { RestoredNotebookMetadata.load(restoredDbFile) }
                    ?: throw IllegalStateException("Restored notebook metadata sidecar was not found.")
                val restoredDb = withContext(Dispatchers.IO) { databaseProvider.databaseFor(restored.storageKey) }
                val targetDb = withContext(Dispatchers.IO) { databaseProvider.openDetachedDatabase(targetInstance.id) }
                try {
                    _reconciliationPlan.value = NotebookReconciliation.evaluate(
                        context = context,
                        restoredMetadata = meta,
                        restoredDb = restoredDb,
                        targetInstance = targetInstance,
                        targetDb = targetDb,
                        accountApprovedOperationIds = approvedRequest?.operationIds?.toSet().orEmpty(),
                        parentBlockReasons = parentBlockReasons,
                        relinks = _relinks.value
                    )
                } finally {
                    withContext(Dispatchers.IO) { targetDb.close() }
                }
            } catch (e: Exception) {
                _reconciliationError.value = e.message ?: "Could not inspect target server store."
                _reconciliationPlan.value = null
            }
        }
    }

    fun applyReconciliation(
        targetInstance: KnownInstance,
        approvedOperationIds: Set<String>,
        discardedOperationIds: Set<String>
    ) {
        val restored = (activeContext.value as? ActiveContext.Restored)?.notebook ?: return
        _isReconciling.value = true
        _reconciliationError.value = null
        viewModelScope.launch {
            try {
                var accountApproved = emptySet<String>()
                val approved = approvedRequest
                if (_reconciliationPlan.value?.serverMatch is ServerIdentityMatch.SameServerDifferentAccount &&
                    approved != null && approvedOperationIds.any { it in approved.operationIds }
                ) {
                    backupReplayRepository.markUsed(targetInstance, approved.id).getOrElse { error ->
                        _reconciliationError.value = error.message ?: "The approval is no longer valid."
                        loadAccountApproval(targetInstance)
                        return@launch
                    }
                    accountApproved = approved.operationIds.toSet()
                }
                appliedCandidates = _reconciliationPlan.value?.candidates.orEmpty().associateBy { it.id }
                appliedRelinkIds = _relinks.value.keys
                _replaySend.value = ReplaySendUiState.Idle
                val restoredDbFile = databaseProvider.databaseFile(restored.storageKey)
                val meta = withContext(Dispatchers.IO) { RestoredNotebookMetadata.load(restoredDbFile) }
                    ?: throw IllegalStateException("Restored notebook metadata sidecar was not found.")
                appliedOriginalOperations = meta.pausedPendingOperations.associateBy { it.id }
                val restoredDb = withContext(Dispatchers.IO) { databaseProvider.databaseFor(restored.storageKey) }
                val targetDb = withContext(Dispatchers.IO) { databaseProvider.openDetachedDatabase(targetInstance.id) }
                val applied = try {
                    NotebookReconciliation.apply(
                        context = context,
                        restoredMetadata = meta,
                        restoredDbFile = restoredDbFile,
                        restoredDb = restoredDb,
                        targetInstance = targetInstance,
                        targetDb = targetDb,
                        approvedOperationIds = approvedOperationIds,
                        discardedOperationIds = discardedOperationIds,
                        accountApprovedOperationIds = accountApproved,
                        parentBlockReasons = parentBlockReasons,
                        relinks = _relinks.value
                    )
                } finally {
                    withContext(Dispatchers.IO) { targetDb.close() }
                }
                instanceRepository.registerRestoredNotebook(applied.updatedSummary, openImmediately = false)
                _reconciliationResult.value = applied
            } catch (e: Exception) {
                _reconciliationError.value = e.message ?: "Reconciliation failed."
            } finally {
                _isReconciling.value = false
            }
        }
    }

    fun sendReplayedChanges(targetInstance: KnownInstance) {
        val applied = _reconciliationResult.value ?: return
        viewModelScope.launch {
            _replaySend.value = ReplaySendUiState.Sending
            val sent = runCatching {
                withContext(Dispatchers.IO) { syncCoordinator.syncAll(targetInstance.id, pullAll = false) }
            }
            if (sent.isFailure) {
                _replaySend.value = ReplaySendUiState.Failed(
                    "Could not send these changes now. They stay queued in ${targetInstance.label} and are sent the next time it syncs."
                )
                return@launch
            }
            refreshReplaySend(targetInstance, applied)
        }
    }

    fun retryReplayedChange(targetInstance: KnownInstance, operationId: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { outboxRepository.retryRejected(targetInstance.id, operationId) }
            sendReplayedChanges(targetInstance)
        }
    }

    fun moveBackReplayedChange(targetInstance: KnownInstance, operationId: String) {
        val restored = (activeContext.value as? ActiveContext.Restored)?.notebook ?: return
        val operation = appliedOriginalOperations[operationId] ?: return
        viewModelScope.launch {
            try {
                val restoredDbFile = databaseProvider.databaseFile(restored.storageKey)
                val updated = withContext(Dispatchers.IO) {
                    val meta = RestoredNotebookMetadata.load(restoredDbFile)
                        ?: throw IllegalStateException("Restored notebook metadata sidecar was not found.")
                    NotebookReconciliation.moveBack(listOf(operation), meta, restoredDbFile)
                }
                instanceRepository.registerRestoredNotebook(updated.summary, openImmediately = false)
                withContext(Dispatchers.IO) { outboxRepository.discard(targetInstance.id, operationId) }
                val current = _replaySend.value as? ReplaySendUiState.Done ?: return@launch
                _replaySend.value = current.copy(
                    rows = current.rows.filterNot { it.id == operationId },
                    movedBackCount = current.movedBackCount + 1
                )
            } catch (e: Exception) {
                _reconciliationError.value = e.message ?: "Could not move the change back."
            }
        }
    }

    fun discardReplayedChange(targetInstance: KnownInstance, operationId: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { outboxRepository.discard(targetInstance.id, operationId) }
            val current = _replaySend.value as? ReplaySendUiState.Done ?: return@launch
            _replaySend.value = current.copy(rows = current.rows.filterNot { it.id == operationId })
        }
    }

    private suspend fun refreshReplaySend(targetInstance: KnownInstance, applied: ReconciliationApplySummary) {
        val ids = applied.enqueuedOperationIds
        val outcomes = withContext(Dispatchers.IO) { outboxRepository.outcomes(targetInstance.id, ids) }
        var rows = ids.map { id ->
            ReplaySendRow(
                id = id,
                label = appliedCandidates[id]?.operation?.let(::operationLabel) ?: "Change",
                outcome = outcomes[id] ?: OutboxOutcome.Sent,
                canMoveBack = id in appliedOriginalOperations
            )
        }
        val unavailable = rows
            .filter { it.outcome == OutboxOutcome.Rejected(OutboxRepository.UNAVAILABLE_REASON) && it.id !in appliedRelinkIds }
            .mapNotNull { appliedCandidates[it.id] }
        val restored = (activeContext.value as? ActiveContext.Restored)?.notebook
        if (unavailable.isNotEmpty() && restored != null) {
            val parents = runCatching {
                val restoredDb = withContext(Dispatchers.IO) { databaseProvider.databaseFor(restored.storageKey) }
                NotebookReconciliation.serverParents(restoredDb, unavailable)
            }.getOrNull()
            if (parents != null) {
                val items = parents.values.flatten().map { DeletedResourceQuery(it.type, it.id) }
                backupReplayRepository.checkAvailability(targetInstance, items).onSuccess { availability ->
                    val blocks = NotebookReconciliation.parentBlocks(parents, availability)
                    rows = rows.map { it.copy(detail = blocks[it.id]?.reason) }
                }
            }
        }
        _replaySend.value = ReplaySendUiState.Done(rows)
    }

    fun switchToReconciledInstance(targetInstance: KnownInstance, onSwitched: () -> Unit) {
        viewModelScope.launch {
            instanceRepository.switchToInstance(targetInstance)
            syncTrigger.enqueue(pullAll = false)
            onSwitched()
        }
    }

    fun displayNameForUri(uri: Uri): String {
        val queried = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
        return queried?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment ?: "Selected backup"
    }

    override fun onCleared() {
        exportJob?.cancel()
        discardStagedExport()
        cancelProgressNotification()
    }

    private fun discardStagedExport() {
        stagedExport?.discard()
        stagedExport = null
    }

    private fun buildExportMessage(summary: NotebookBackupExport.Summary, verificationNote: String): String {
        val kb = maxOf(1L, summary.byteCount / 1024L)
        val parts = mutableListOf(
            "Encrypted backup saved ($kb KB).",
            verificationNote,
            "Included ${summary.recordEntryCount} record tables and ${summary.attachmentEntryCount} attachments."
        )
        if (summary.downloadedServerAttachmentCount > 0) {
            parts.add("Downloaded ${summary.downloadedServerAttachmentCount} synced server attachment(s) for offline restore.")
        }
        if (summary.failedServerAttachmentCount > 0) {
            parts.add("${summary.failedServerAttachmentCount} server attachment(s) could not be downloaded and were listed as excluded.")
        } else if (summary.excludedAttachmentCount > 0) {
            parts.add("${summary.excludedAttachmentCount} server-only attachments were not stored locally and are listed as excluded.")
        }
        return parts.joinToString(" ")
    }

    private fun restoreFailureMessage(error: NotebookBackupRestore.RestoreException): String = when (error.failure) {
        NotebookBackupRestore.Failure.InvalidPassphrase ->
            "Enter the backup passphrase."
        NotebookBackupRestore.Failure.AuthenticationFailed ->
            "Wrong passphrase or the backup file was modified. Check your passphrase and try again."
        NotebookBackupRestore.Failure.UnsupportedVersion ->
            "This backup was created with a newer Cupcake backup format. Update Cupcake before restoring it."
        NotebookBackupRestore.Failure.UnsupportedRecordType ->
            "This backup contains an unsupported record type (${error.detail ?: "unknown"}). Update Cupcake before restoring it."
        NotebookBackupRestore.Failure.MalformedBackup ->
            "This file is not a valid or complete Cupcake backup."
        NotebookBackupRestore.Failure.DuplicateIdentifier ->
            "The backup contains duplicate record identifiers and cannot be restored."
        NotebookBackupRestore.Failure.DanglingReference ->
            "The backup has inconsistent cross-record links and cannot be restored."
        NotebookBackupRestore.Failure.MissingAttachment ->
            "The backup is missing one or more required attachment files."
        NotebookBackupRestore.Failure.InsufficientSpace ->
            "Not enough free storage space is available to restore this backup."
    }

    private fun postProgressNotification(text: String, ongoing: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                BACKUP_CHANNEL_ID,
                "Notebook Backup",
                NotificationManager.IMPORTANCE_LOW
            )
            manager.createNotificationChannel(channel)
        }
        val notification = NotificationCompat.Builder(context, BACKUP_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_cupcake_logo)
            .setContentTitle("Cupcake Backup")
            .setContentText(text)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .setProgress(0, 0, ongoing)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(BACKUP_NOTIFICATION_ID, notification) }
    }

    private fun cancelProgressNotification() {
        runCatching { NotificationManagerCompat.from(context).cancel(BACKUP_NOTIFICATION_ID) }
    }

    companion object {
        private const val BACKUP_CHANNEL_ID = "cupcake_notebook_backup"
        private const val BACKUP_NOTIFICATION_ID = 4301
    }
}

sealed interface AccountApprovalUiState {
    data object Idle : AccountApprovalUiState
    data object Checking : AccountApprovalUiState
    data object BlockedByServer : AccountApprovalUiState
    data object NotRequested : AccountApprovalUiState
    data class Request(val request: BackupReplayRequestDto) : AccountApprovalUiState
    data class Unavailable(val message: String) : AccountApprovalUiState
}

sealed interface ReplaySendUiState {
    data object Idle : ReplaySendUiState
    data object Sending : ReplaySendUiState
    data class Done(val rows: List<ReplaySendRow>, val movedBackCount: Int = 0) : ReplaySendUiState
    data class Failed(val message: String) : ReplaySendUiState
}

data class ReplaySendRow(
    val id: String,
    val label: String,
    val outcome: OutboxOutcome,
    val detail: String? = null,
    val canMoveBack: Boolean = false
)

sealed interface ParentCheckUiState {
    data object Idle : ParentCheckUiState
    data object Checking : ParentCheckUiState
    data class Done(val blockedCount: Int) : ParentCheckUiState
    data class Failed(val message: String) : ParentCheckUiState
}

private const val PARENT_CHECK_FAILED =
    "Could not check that the records these changes belong to still exist. Changes the server refuses will be listed under Sync Issues."
