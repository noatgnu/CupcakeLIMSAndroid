package info.proteo.cupcakelims.wear

import android.content.Context
import android.util.Log
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import dagger.hilt.android.qualifiers.ApplicationContext
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.metadata.data.MetadataTableDto
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import info.proteo.cupcakelims.session.data.SessionRepository
import info.proteo.cupcakelims.storage.data.ReagentRepository
import info.proteo.cupcakelims.storage.data.StorageLocationEntity
import info.proteo.cupcakelims.storage.data.StoredReagentEntity
import info.proteo.cupcakelims.transcription.data.DictationTermContext
import info.proteo.cupcakelims.transcription.data.ProtocolTranscriptionContext
import info.proteo.cupcakelims.transcription.data.TranscriptionCoordinator
import info.proteo.cupcakelims.transcription.data.TranscriptionOutcome
import info.proteo.cupcakelims.ui.text.StepTemplateRenderer
import info.proteo.cupcakelims.ui.text.htmlToPlainText
import info.proteo.cupcakelims.wear.shared.WearBenchAction
import info.proteo.cupcakelims.wear.shared.WearBenchActionDeduplicator
import info.proteo.cupcakelims.wear.shared.WearBenchActionKind
import info.proteo.cupcakelims.wear.shared.WearBenchCodec
import info.proteo.cupcakelims.wear.shared.WearBenchMetadataItem
import info.proteo.cupcakelims.wear.shared.WearBenchNote
import info.proteo.cupcakelims.wear.shared.WearBenchReconciler
import info.proteo.cupcakelims.wear.shared.WearBenchSession
import info.proteo.cupcakelims.wear.shared.WearBenchSnapshot
import info.proteo.cupcakelims.wear.shared.WearBenchStep
import info.proteo.cupcakelims.wear.shared.WearBenchStepReagent
import info.proteo.cupcakelims.wear.shared.WearBenchTimerOperation
import info.proteo.cupcakelims.wear.shared.WearBenchTimerState
import info.proteo.cupcakelims.wear.shared.WearBenchWireKeys
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WearBenchSyncManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val instanceRepository: InstanceRepository,
    private val knownInstanceStore: KnownInstanceStore,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val sessionRepository: SessionRepository,
    private val protocolRepository: ProtocolRepository,
    private val reagentRepository: ReagentRepository,
    private val transcriptionCoordinator: TranscriptionCoordinator
) : WatchSync {
    override val isAvailable: Boolean = true

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }

    private val _pinnedSessionIds = MutableStateFlow(loadPinnedIds())
    override val pinnedSessionIds: StateFlow<List<String>> = _pinnedSessionIds.asStateFlow()

    @Volatile
    private var recentActiveSessionClientId: String? = null
    private val activeStepOverrides = ConcurrentHashMap<String, Int>()
    private var deduplicator: WearBenchActionDeduplicator = loadDeduplicator()

    override fun isPinned(sessionClientId: String): Boolean = sessionClientId in _pinnedSessionIds.value

    override fun togglePinned(sessionClientId: String) {
        if (knownInstanceStore.isTutorialActive()) return
        val current = _pinnedSessionIds.value.toMutableList()
        if (sessionClientId in current) {
            current.remove(sessionClientId)
        } else {
            current.add(0, sessionClientId)
            while (current.size > WearBenchWireKeys.MAX_PINNED_SESSIONS) {
                current.removeAt(current.lastIndex)
            }
        }
        _pinnedSessionIds.value = current
        savePinnedIds(current)
        scope.launch {
            pushSnapshot()
        }
    }

    override fun requestSnapshotPush(activeSessionClientId: String?, activeStepIndex: Int?) {
        if (knownInstanceStore.isTutorialActive()) return
        if (activeSessionClientId != null) {
            recentActiveSessionClientId = activeSessionClientId
            if (activeStepIndex != null) {
                activeStepOverrides[activeSessionClientId] = activeStepIndex
            }
        }
        scope.launch {
            pushSnapshot(activeSessionClientId, activeStepIndex)
        }
    }

    suspend fun pushSnapshot(
        activeSessionClientId: String? = null,
        activeStepIndex: Int? = null
    ): WearBenchSnapshot = withContext(Dispatchers.IO) {
        if (knownInstanceStore.isTutorialActive()) {
            return@withContext WearBenchSnapshot(instanceLabel = "Tutorial", sessions = emptyList())
        }
        if (activeSessionClientId != null) {
            recentActiveSessionClientId = activeSessionClientId
            if (activeStepIndex != null) {
                activeStepOverrides[activeSessionClientId] = activeStepIndex
            }
        }
        val snapshot = buildSnapshot()
        runCatching {
            val payload = WearBenchCodec.encodeSnapshot(snapshot)
            val request = PutDataMapRequest.create(WearBenchWireKeys.SNAPSHOT_DATA_PATH).apply {
                dataMap.putString(WearBenchWireKeys.SNAPSHOT_JSON_KEY, payload)
                dataMap.putLong(WearBenchWireKeys.SNAPSHOT_TIMESTAMP_KEY, snapshot.generatedAtEpochMs)
            }.asPutDataRequest().setUrgent()
            Wearable.getDataClient(context).putDataItem(request).await()
        }.onFailure { error ->
            Log.d(TAG, "Wear DataClient push skipped: ${error.message}")
        }
        snapshot
    }

    suspend fun buildSnapshot(): WearBenchSnapshot = withContext(Dispatchers.IO) {
        val activeCtx = instanceRepository.activeContext.first()
        val instanceId = activeCtx.instanceIdOrNull()
        val db = databaseProvider.databaseFor(instanceId)

        val allSessions = db.sessionDao().observeAll().first()
        val allStepReagents = db.stepReagentDao().all()
        val allStoredReagents = db.storedReagentDao().getAll()
        val allStorageLocations = db.storageLocationDao().getAll()
        val storageById = allStorageLocations.associateBy { it.serverId }

        val storedByReagentServerId: Map<Long, List<StoredReagentEntity>> = allStoredReagents
            .filter { it.reagentServerId != null }
            .groupBy { it.reagentServerId!! }
        val storedByNameLower: Map<String, List<StoredReagentEntity>> = allStoredReagents
            .groupBy { it.reagentName.trim().lowercase(Locale.US) }

        val pinnedList = _pinnedSessionIds.value
        val pinnedSet = pinnedList.toSet()
        val candidateIds = (pinnedList + listOfNotNull(recentActiveSessionClientId)).toSet()
        val matchingSessions = allSessions.filter { it.clientId in candidateIds }

        val metadataTables = db.cachedMetadataTableDao().getAll()
        val metadataSummary = extractMetadataSummary(metadataTables.firstOrNull()?.payloadJson)

        val builtSessions = matchingSessions.map { session ->
            val protocols = session.protocolClientIds.mapNotNull { protoId ->
                protocolRepository.observeProtocolWithSectionsAndSteps(instanceId, protoId).first()
            }
            val orderedStepEntries = protocols.flatMap { proto ->
                proto.sections.sortedBy { it.section.order }.flatMap { sec ->
                    val title = sec.section.sectionDescription?.takeIf { it.isNotBlank() }
                        ?: proto.protocol.protocolTitle
                    sec.steps.sortedBy { it.order }.map { title to it }
                }
            }

            val timeKeepers = db.timeKeeperDao().getForSession(session.clientId)
            val annotations = db.stepAnnotationDao().observeForSession(session.clientId).first()

            val stepIndex = activeStepOverrides[session.clientId]
                ?.coerceIn(0, (orderedStepEntries.size - 1).coerceAtLeast(0))
                ?: 0

            val wearSteps = orderedStepEntries.mapIndexed { index, (sectionTitle, step) ->
                val attachedReagents = allStepReagents.filter { it.stepClientId == step.clientId }
                val plainText = StepTemplateRenderer.renderPlainText(
                    stepDescription = step.stepDescription,
                    reagents = attachedReagents
                )

                val wearReagents = attachedReagents.map { sr ->
                    val candidates = sr.reagentServerId?.let { storedByReagentServerId[it] }
                        ?: storedByNameLower[sr.reagentName.trim().lowercase(Locale.US)]
                    val bestStored = candidates
                        ?.sortedByDescending { it.currentQuantity ?: it.quantity }
                        ?.firstOrNull()
                    val crumb = bestStored?.storageLocationServerId?.let { locId ->
                        buildBreadcrumb(locId, storageById)
                    }
                    WearBenchStepReagent(
                        stepReagentServerId = sr.serverId,
                        reagentName = sr.reagentName,
                        requiredQuantity = sr.quantity,
                        unit = sr.reagentUnit,
                        linkedStoredReagentClientId = bestStored?.clientId,
                        storedReagentCurrentQuantity = bestStored?.currentQuantity ?: bestStored?.quantity,
                        storedReagentUnit = bestStored?.reagentUnit ?: sr.reagentUnit,
                        locationBreadcrumb = crumb
                    )
                }

                val existingTk = timeKeepers.firstOrNull { it.stepClientId == step.clientId }
                val preset = step.stepDuration?.takeIf { it > 0 }
                val timerState = if (preset != null) {
                    if (existingTk != null) {
                        val startEpochMs = existingTk.startTime?.let { parseIsoEpochMs(it) }
                        WearBenchTimerState(
                            timeKeeperClientId = existingTk.clientId,
                            started = existingTk.started,
                            startTimeEpochMs = startEpochMs,
                            currentDurationSeconds = existingTk.currentDuration,
                            originalDurationSeconds = if (existingTk.originalDuration > 0) existingTk.originalDuration else preset
                        )
                    } else {
                        WearBenchTimerState(
                            timeKeeperClientId = null,
                            started = false,
                            startTimeEpochMs = null,
                            currentDurationSeconds = preset,
                            originalDurationSeconds = preset
                        )
                    }
                } else {
                    null
                }

                val recentNotes = annotations
                    .filter { it.stepClientId == step.clientId && !it.scratched }
                    .sortedByDescending { it.createdAt }
                    .take(WearBenchWireKeys.MAX_RECENT_NOTES_PER_STEP)
                    .map { note ->
                        val display = when {
                            note.annotationText.isNotBlank() -> note.annotationText
                            !note.transcription.isNullOrBlank() -> note.transcription
                            else -> "[${note.annotationType}]"
                        }
                        WearBenchNote(
                            id = note.clientId,
                            text = display,
                            createdAtEpochMs = note.createdAt
                        )
                    }

                WearBenchStep(
                    stepClientId = step.clientId,
                    stepServerId = step.serverId,
                    sectionTitle = sectionTitle,
                    stepNumber = index + 1,
                    plainInstructions = plainText,
                    presetDurationSeconds = preset,
                    timer = timerState,
                    reagents = wearReagents,
                    recentNotes = recentNotes
                )
            }

            WearBenchSession(
                sessionClientId = session.clientId,
                sessionServerId = session.serverId,
                name = session.name?.takeIf { it.isNotBlank() } ?: "Untitled Session",
                activeStepIndex = stepIndex,
                isPinned = session.clientId in pinnedSet,
                metadataSummary = metadataSummary,
                steps = wearSteps
            )
        }

        val selected = WearBenchReconciler.selectCachedSessions(
            pinnedIds = pinnedList,
            recentActiveId = recentActiveSessionClientId,
            allAvailable = builtSessions
        )

        val instanceLabel = instanceId?.let { id ->
            knownInstanceStore.instances.first().firstOrNull { it.id == id }?.label?.takeIf { it.isNotBlank() }
        } ?: "Cupcake LIMS"

        WearBenchSnapshot(
            instanceLabel = instanceLabel,
            sessions = selected
        )
    }

    suspend fun ingestActions(
        actions: List<WearBenchAction>,
        audioFiles: Map<String, File> = emptyMap()
    ) = withContext(Dispatchers.IO) {
        val instanceId = instanceRepository.activeContext.first().instanceIdOrNull()
        val db = databaseProvider.databaseFor(instanceId)
        var didMutate = false

        for (action in actions.sortedBy { it.occurredAtEpochMs }) {
            val (isNew, updatedDedup) = synchronized(this) {
                val res = deduplicator.markIfNew(action.actionId)
                deduplicator = res.second
                res
            }
            if (!isNew) continue
            saveDeduplicator(updatedDedup)
            didMutate = true

            when (val kind = action.kind) {
                is WearBenchActionKind.StepProgress -> {
                    activeStepOverrides[action.sessionClientId] = kind.activeStepIndex
                }

                is WearBenchActionKind.Timer -> {
                    val stepId = action.stepClientId ?: continue
                    val step = protocolRepository.getStep(instanceId, stepId) ?: continue
                    val preset = step.stepDuration?.takeIf { it > 0 } ?: continue
                    val existingTk = db.timeKeeperDao().getForSession(action.sessionClientId)
                        .firstOrNull { it.stepClientId == stepId }

                    when (kind.operation) {
                        WearBenchTimerOperation.START -> {
                            sessionRepository.startStepTimer(instanceId, action.sessionClientId, stepId, preset)
                        }

                        WearBenchTimerOperation.PAUSE -> {
                            if (existingTk != null) {
                                sessionRepository.stopStepTimer(instanceId, existingTk.clientId)
                            }
                        }

                        WearBenchTimerOperation.RESET -> {
                            if (existingTk != null) {
                                sessionRepository.resetStepTimer(instanceId, existingTk.clientId)
                            }
                        }
                    }
                }

                is WearBenchActionKind.AddNote -> {
                    val stepId = action.stepClientId ?: continue
                    sessionRepository.createStepAnnotation(
                        instanceId = instanceId,
                        sessionClientId = action.sessionClientId,
                        stepClientId = stepId,
                        text = kind.text,
                        annotationType = "text"
                    )
                }

                is WearBenchActionKind.AddVariation -> {
                    val stepId = action.stepClientId ?: continue
                    sessionRepository.createStepAnnotation(
                        instanceId = instanceId,
                        sessionClientId = action.sessionClientId,
                        stepClientId = stepId,
                        text = "Variation: ${kind.text}",
                        annotationType = "text"
                    )
                }

                is WearBenchActionKind.ReserveReagent -> {
                    val session = db.sessionDao().getByClientId(action.sessionClientId)
                    val step = action.stepClientId?.let { protocolRepository.getStep(instanceId, it) }
                    reagentRepository.recordAction(
                        instanceId = instanceId,
                        storedReagentClientId = kind.storedReagentClientId,
                        actionType = "reserve",
                        quantity = kind.quantity,
                        notes = "[Wear] Reserved ${StepTemplateRenderer.formatQuantity(kind.quantity)} ${kind.unit} of ${kind.reagentName}",
                        sessionServerId = session?.serverId,
                        stepServerId = step?.serverId,
                        stepReagentServerId = kind.stepReagentServerId
                    )
                }

                is WearBenchActionKind.AudioNote -> {
                    val stepId = action.stepClientId ?: continue
                    val audioFile = audioFiles[action.actionId]
                    if (audioFile != null && audioFile.exists() && audioFile.length() > 0L) {
                        val audioBytes = audioFile.readBytes()
                        val outcome = runCatching {
                            transcriptionCoordinator.transcribe(
                                file = audioFile,
                                contextVocabulary = protocolVocabulary(instanceId, action.sessionClientId, stepId),
                                clipDuration = kind.durationSeconds.coerceAtLeast(1.0),
                                termContext = dictationTermContext(instanceId, action.sessionClientId)
                            )
                        }.getOrNull()
                        val webVtt = (outcome as? TranscriptionOutcome.OnDevice)?.webVtt
                        val lang = (outcome as? TranscriptionOutcome.OnDevice)?.languageCode
                        sessionRepository.createAudioAnnotation(
                            instanceId = instanceId,
                            sessionClientId = action.sessionClientId,
                            stepClientId = stepId,
                            audioBytes = audioBytes,
                            transcription = webVtt,
                            languageCode = lang
                        )
                        audioFile.delete()
                    }
                }
            }
        }

        if (didMutate) {
            pushSnapshot()
        }
    }

    private fun extractMetadataSummary(payloadJson: String?): List<WearBenchMetadataItem> {
        if (payloadJson.isNullOrBlank()) return emptyList()
        return runCatching {
            val table = json.decodeFromString<MetadataTableDto>(payloadJson)
            table.columns
                .filter { !it.hidden && !it.value.isNullOrBlank() }
                .take(8)
                .map { col ->
                    WearBenchMetadataItem(
                        label = col.name,
                        value = col.value.orEmpty()
                    )
                }
        }.getOrDefault(emptyList())
    }

    private fun buildBreadcrumb(
        locationServerId: Long,
        byId: Map<Long, StorageLocationEntity>
    ): String? {
        var cursor = byId[locationServerId] ?: return null
        val parts = mutableListOf(cursor.name)
        val visited = mutableSetOf(cursor.serverId)
        while (cursor.parentId != null && cursor.parentId !in visited) {
            val parent = byId[cursor.parentId] ?: break
            visited.add(parent.serverId)
            parts.add(parent.name)
            cursor = parent
        }
        return parts.asReversed().joinToString(" > ")
    }

    private fun parseIsoEpochMs(iso: String): Long? =
        runCatching { Instant.parse(iso).toEpochMilli() }.getOrNull()

    private fun loadPinnedIds(): List<String> {
        val raw = prefs.getString(KEY_PINNED_IDS, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.take(WearBenchWireKeys.MAX_PINNED_SESSIONS)
    }

    private fun savePinnedIds(ids: List<String>) {
        prefs.edit().putString(KEY_PINNED_IDS, ids.joinToString(",")).apply()
    }

    private fun loadDeduplicator(): WearBenchActionDeduplicator {
        val raw = prefs.getString(KEY_DEDUPLICATOR, null) ?: return WearBenchActionDeduplicator()
        return runCatching { WearBenchCodec.decodeDeduplicator(raw) }.getOrDefault(WearBenchActionDeduplicator())
    }

    private fun saveDeduplicator(dedup: WearBenchActionDeduplicator) {
        prefs.edit().putString(KEY_DEDUPLICATOR, WearBenchCodec.encodeDeduplicator(dedup)).apply()
    }

    companion object {
        private const val TAG = "WearBenchSyncManager"
        private const val PREFS_NAME = "cupcake_wear_bench"
        private const val KEY_PINNED_IDS = "pinned_session_client_ids"
        private const val KEY_DEDUPLICATOR = "action_deduplicator_json"
    }

    private suspend fun dictationTermContext(instanceId: String?, sessionClientId: String): DictationTermContext {
        val database = databaseProvider.databaseFor(instanceId)
        val session = database.sessionDao().getByClientId(sessionClientId) ?: return DictationTermContext()
        val protocols = session.protocolClientIds.mapNotNull { database.protocolDao().getByClientId(it) }
        return DictationTermContext(
            protocolClientIds = session.protocolClientIds.toSet(),
            protocolServerIds = protocols.mapNotNull { it.serverId }.toSet(),
            projectServerIds = session.projectIds.toSet()
        )
    }

    private suspend fun protocolVocabulary(instanceId: String?, sessionClientId: String, stepClientId: String): List<String> {
        val session = databaseProvider.databaseFor(instanceId).sessionDao().getByClientId(sessionClientId) ?: return emptyList()
        val protocols = session.protocolClientIds.mapNotNull { protocolId ->
            protocolRepository.observeProtocolWithSectionsAndSteps(instanceId, protocolId).first()
        }
        val steps = protocols.flatMap { proto ->
            proto.sections.sortedBy { it.section.order }.flatMap { section -> section.steps.sortedBy { it.order } }
        }
        val currentStepReagentNames = protocolRepository.observeStepReagents(instanceId, stepClientId).first().map { it.reagentName }
        return ProtocolTranscriptionContext.vocabulary(
            protocolTitles = protocols.map { it.protocol.protocolTitle },
            sectionDescriptions = protocols.flatMap { proto -> proto.sections.mapNotNull { it.section.sectionDescription } },
            reagentNames = currentStepReagentNames,
            stepDescriptions = steps.map { htmlToPlainText(it.stepDescription) },
            currentStepText = steps.firstOrNull { it.clientId == stepClientId }?.let { htmlToPlainText(it.stepDescription) }
        )
    }
}
