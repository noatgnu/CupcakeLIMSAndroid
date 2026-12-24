package info.proteo.cupcakelims.wear

import android.content.Context
import android.util.Log
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import info.proteo.cupcakelims.wear.shared.WearBenchAction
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream

class WearBenchRepository(private val context: Context) : DataClient.OnDataChangedListener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val storageDir = File(context.filesDir, "cupcake_wear").apply { mkdirs() }
    private val snapshotFile = File(storageDir, "snapshot.json")
    private val queueFile = File(storageDir, "pending_actions.json")

    private val _snapshot = MutableStateFlow<WearBenchSnapshot?>(null)
    val snapshot: StateFlow<WearBenchSnapshot?> = _snapshot.asStateFlow()

    private val _pendingActions = MutableStateFlow<List<WearBenchAction>>(emptyList())
    val pendingActions: StateFlow<List<WearBenchAction>> = _pendingActions.asStateFlow()

    private val _isPhoneConnected = MutableStateFlow(false)
    val isPhoneConnected: StateFlow<Boolean> = _isPhoneConnected.asStateFlow()

    private val _lastSyncedAtMs = MutableStateFlow<Long?>(null)
    val lastSyncedAtMs: StateFlow<Long?> = _lastSyncedAtMs.asStateFlow()

    init {
        loadFromDisk()
    }

    fun startListening() {
        runCatching {
            Wearable.getDataClient(context).addListener(this)
        }
        scope.launch {
            refreshConnectivity()
            pullLatestSnapshotFromDataLayer()
            flushPendingActions()
        }
    }

    fun stopListening() {
        runCatching {
            Wearable.getDataClient(context).removeListener(this)
        }
    }

    fun requestSyncFromPhone() {
        scope.launch {
            refreshConnectivity()
            runCatching {
                val nodes = Wearable.getNodeClient(context).connectedNodes.await()
                val msgClient = Wearable.getMessageClient(context)
                for (node in nodes) {
                    msgClient.sendMessage(node.id, WearBenchWireKeys.SYNC_REQUEST_PATH, ByteArray(0)).await()
                }
            }
            flushPendingActions()
        }
    }

    fun injectPreviewSnapshot(previewScreen: String) {
        val nowMs = System.currentTimeMillis()
        val runningTimer = previewScreen == "step"
        val preview = WearBenchSnapshot(
            generatedAtEpochMs = nowMs,
            instanceLabel = "Proteomics Lab",
            sessions = listOf(
                WearBenchSession(
                    sessionClientId = "preview-session-1",
                    sessionServerId = 1L,
                    name = "Rab10 Prep, Batch 12",
                    activeStepIndex = if (previewScreen == "step") 1 else 0,
                    isPinned = true,
                    metadataSummary = listOf(
                        WearBenchMetadataItem("Organism", "Homo sapiens")
                    ),
                    steps = listOf(
                        WearBenchStep(
                            stepClientId = "preview-step-1",
                            stepServerId = 107L,
                            sectionTitle = "Overnight culture",
                            stepNumber = 1,
                            plainInstructions = "Using a 200 µL pipette tip, remove one of the colonies from the plate and drop the tip into 300 mL LB Broth Medium, supplemented with 50 mg/L Kanamycin Monosulphate.",
                            reagents = listOf(
                                WearBenchStepReagent(
                                    stepReagentServerId = 38L,
                                    reagentName = "LB Broth Medium",
                                    requiredQuantity = 300.0,
                                    unit = "mL",
                                    linkedStoredReagentClientId = "preview-stored-1",
                                    storedReagentCurrentQuantity = 4.5,
                                    storedReagentUnit = "L",
                                    locationBreadcrumb = "Media Room > Shelf 2"
                                ),
                                WearBenchStepReagent(
                                    stepReagentServerId = 39L,
                                    reagentName = "Kanamycin Monosulphate",
                                    requiredQuantity = 50.0,
                                    unit = "mg/L",
                                    linkedStoredReagentClientId = "preview-stored-2",
                                    storedReagentCurrentQuantity = 25.0,
                                    storedReagentUnit = "mL",
                                    locationBreadcrumb = "Freezer A > Antibiotics"
                                )
                            ),
                            recentNotes = listOf(
                                WearBenchNote(
                                    id = "preview-note-1",
                                    text = "Selected an isolated colony. Labelled the flask Rab10-01.",
                                    createdAtEpochMs = nowMs
                                )
                            )
                        ),
                        WearBenchStep(
                            stepClientId = "preview-step-2",
                            stepServerId = 108L,
                            sectionTitle = "Overnight culture",
                            stepNumber = 2,
                            plainInstructions = "Incubate at 37 °C with 180 rpm rotational shaking overnight. The culture medium should become totally opaque in the morning.",
                            presetDurationSeconds = 14400,
                            timer = WearBenchTimerState(
                                started = runningTimer,
                                startTimeEpochMs = if (runningTimer) nowMs - 7_000L else null,
                                currentDurationSeconds = 14400,
                                originalDurationSeconds = 14400
                            )
                        )
                    )
                ),
                WearBenchSession(
                    sessionClientId = "preview-session-2",
                    sessionServerId = 2L,
                    name = "Rab10 Starter Culture Run",
                    activeStepIndex = 0,
                    isPinned = false,
                    steps = listOf(
                        WearBenchStep(
                            stepClientId = "preview-step-3",
                            stepServerId = 200L,
                            sectionTitle = "Overnight culture",
                            stepNumber = 1,
                            plainInstructions = "Transfer the selected colony into 300 mL LB Broth Medium.",
                            presetDurationSeconds = 1200
                        )
                    )
                )
            )
        )
        _snapshot.value = preview
        _lastSyncedAtMs.value = nowMs
        WearOngoingTimerController.sync(context, preview, nowMs)
        if (previewScreen == "sessions") {
            _pendingActions.value = listOf(
                WearBenchAction(
                    actionId = "preview-queued-1",
                    sessionClientId = "preview-session-1",
                    stepClientId = "preview-step-1",
                    occurredAtEpochMs = nowMs,
                    kind = WearBenchActionKind.AddNote("Flask moved to the 37 °C shaker")
                )
            )
        }
    }

    fun setActiveStep(sessionClientId: String, index: Int) {
        val sess = _snapshot.value?.sessions?.firstOrNull { it.sessionClientId == sessionClientId } ?: return
        val step = sess.steps.getOrNull(index) ?: return
        val action = WearBenchAction(
            sessionClientId = sessionClientId,
            stepClientId = step.stepClientId,
            kind = WearBenchActionKind.StepProgress(activeStepIndex = index)
        )
        WearTimerAlertScheduler.vibratePulse(context, 30L)
        enqueueAndApply(action)
    }

    fun toggleTimer(sessionClientId: String, step: WearBenchStep) {
        if (!step.hasPresetTimer) return
        val operation = if (step.timer?.started == true) {
            WearBenchTimerOperation.PAUSE
        } else {
            WearBenchTimerOperation.START
        }
        val nowMs = System.currentTimeMillis()
        val action = WearBenchAction(
            sessionClientId = sessionClientId,
            stepClientId = step.stepClientId,
            occurredAtEpochMs = nowMs,
            kind = WearBenchActionKind.Timer(operation = operation)
        )
        enqueueAndApply(action)
        if (operation == WearBenchTimerOperation.START) {
            val remaining = WearBenchReconciler.reconcileTimer(
                current = step.timer,
                presetDurationSeconds = step.presetDurationSeconds,
                operation = WearBenchTimerOperation.START,
                occurredAtEpochMs = nowMs
            )?.remainingSeconds(nowMs) ?: (step.presetDurationSeconds ?: 0)
            WearTimerAlertScheduler.schedule(
                context = context,
                stepClientId = step.stepClientId,
                sectionTitle = step.sectionTitle,
                stepNumber = step.stepNumber,
                remainingSeconds = remaining
            )
            WearTimerAlertScheduler.vibratePulse(context, 60L)
        } else {
            WearTimerAlertScheduler.cancel(context, step.stepClientId)
            WearTimerAlertScheduler.vibratePulse(context, 40L)
        }
    }

    fun resetTimer(sessionClientId: String, step: WearBenchStep) {
        if (!step.hasPresetTimer) return
        val action = WearBenchAction(
            sessionClientId = sessionClientId,
            stepClientId = step.stepClientId,
            kind = WearBenchActionKind.Timer(operation = WearBenchTimerOperation.RESET)
        )
        enqueueAndApply(action)
        WearTimerAlertScheduler.cancel(context, step.stepClientId)
        WearTimerAlertScheduler.vibratePulse(context, 40L)
    }

    fun logNote(sessionClientId: String, stepClientId: String, text: String, isVariation: Boolean) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val kind = if (isVariation) {
            WearBenchActionKind.AddVariation(trimmed)
        } else {
            WearBenchActionKind.AddNote(trimmed)
        }
        enqueueAndApply(
            WearBenchAction(
                sessionClientId = sessionClientId,
                stepClientId = stepClientId,
                kind = kind
            )
        )
        WearTimerAlertScheduler.vibratePulse(context, 70L)
    }

    fun reserveReagent(sessionClientId: String, stepClientId: String, reagent: WearBenchStepReagent) {
        val storedId = reagent.linkedStoredReagentClientId ?: return
        enqueueAndApply(
            WearBenchAction(
                sessionClientId = sessionClientId,
                stepClientId = stepClientId,
                kind = WearBenchActionKind.ReserveReagent(
                    stepReagentServerId = reagent.stepReagentServerId,
                    storedReagentClientId = storedId,
                    reagentName = reagent.reagentName,
                    quantity = reagent.requiredQuantity,
                    unit = reagent.unit
                )
            )
        )
        WearTimerAlertScheduler.vibratePulse(context, 80L)
    }

    fun queueAudioNote(
        sessionClientId: String,
        stepClientId: String,
        actionId: String,
        audioFile: File,
        durationSeconds: Double
    ) {
        enqueueAndApply(
            WearBenchAction(
                actionId = actionId,
                sessionClientId = sessionClientId,
                stepClientId = stepClientId,
                kind = WearBenchActionKind.AudioNote(
                    audioFileName = audioFile.name,
                    durationSeconds = durationSeconds
                )
            )
        )
        WearTimerAlertScheduler.vibratePulse(context, 80L)
    }

    private fun enqueueAndApply(action: WearBenchAction) {
        _snapshot.value?.let { current ->
            _snapshot.value = WearBenchReconciler.apply(action, current)
        }
        _pendingActions.value = _pendingActions.value + action
        saveToDisk()
        scope.launch {
            flushPendingActions()
        }
    }

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        for (event in dataEvents) {
            if (event.type == DataEvent.TYPE_CHANGED &&
                event.dataItem.uri.path == WearBenchWireKeys.SNAPSHOT_DATA_PATH
            ) {
                val dataMap = DataMapItem.fromDataItem(event.dataItem).dataMap
                val raw = dataMap.getString(WearBenchWireKeys.SNAPSHOT_JSON_KEY) ?: continue
                applyIncomingSnapshotJson(raw)
            }
        }
    }

    fun applyIncomingSnapshotJson(raw: String) {
        runCatching {
            val decoded = WearBenchCodec.decodeSnapshot(raw)
            var merged = decoded
            for (pending in _pendingActions.value) {
                merged = WearBenchReconciler.apply(pending, merged)
            }
            _snapshot.value = merged
            _lastSyncedAtMs.value = decoded.generatedAtEpochMs
            saveToDisk()
        }
    }

    private suspend fun refreshConnectivity() {
        val connected = runCatching {
            Wearable.getNodeClient(context).connectedNodes.await().isNotEmpty()
        }.getOrDefault(false)
        _isPhoneConnected.value = connected
    }

    private suspend fun pullLatestSnapshotFromDataLayer() {
        runCatching {
            val buffer = Wearable.getDataClient(context).dataItems.await()
            try {
                for (item in buffer) {
                    if (item.uri.path == WearBenchWireKeys.SNAPSHOT_DATA_PATH) {
                        val raw = DataMapItem.fromDataItem(item).dataMap.getString(WearBenchWireKeys.SNAPSHOT_JSON_KEY)
                        if (raw != null) {
                            applyIncomingSnapshotJson(raw)
                        }
                    }
                }
            } finally {
                buffer.release()
            }
        }
    }

    suspend fun flushPendingActions() {
        val queued = _pendingActions.value
        if (queued.isEmpty()) return

        val nodes = runCatching {
            Wearable.getNodeClient(context).connectedNodes.await()
        }.getOrDefault(emptyList())
        _isPhoneConnected.value = nodes.isNotEmpty()
        val phoneNode = nodes.firstOrNull() ?: return

        val remaining = mutableListOf<WearBenchAction>()
        val nonAudio = mutableListOf<WearBenchAction>()

        for (action in queued) {
            val kind = action.kind
            if (kind is WearBenchActionKind.AudioNote) {
                val file = File(WearAudioRecorder.pendingAudioDir(context), kind.audioFileName)
                if (!file.exists()) continue
                val sent = sendAudioAction(phoneNode.id, action, file)
                if (sent) {
                    file.delete()
                } else {
                    remaining.add(action)
                }
            } else {
                nonAudio.add(action)
            }
        }

        if (nonAudio.isNotEmpty()) {
            val payload = WearBenchCodec.encodeActions(nonAudio).toByteArray(Charsets.UTF_8)
            val sent = runCatching {
                Wearable.getMessageClient(context)
                    .sendMessage(phoneNode.id, WearBenchWireKeys.ACTION_BATCH_PATH, payload)
                    .await()
                true
            }.getOrDefault(false)
            if (!sent) {
                remaining.addAll(nonAudio)
            }
        }

        _pendingActions.value = remaining
        saveToDisk()
    }

    private suspend fun sendAudioAction(
        nodeId: String,
        action: WearBenchAction,
        audioFile: File
    ): Boolean = runCatching {
        val channelClient = Wearable.getChannelClient(context)
        val path = "${WearBenchWireKeys.AUDIO_CHANNEL_PATH_PREFIX}${action.actionId}"
        val channel = channelClient.openChannel(nodeId, path).await()
        try {
            val outStream = channelClient.getOutputStream(channel).await()
            outStream.use { rawOut ->
                val dataOut = DataOutputStream(rawOut)
                val metaBytes = WearBenchCodec.encodeSingleAction(action).toByteArray(Charsets.UTF_8)
                dataOut.writeInt(metaBytes.size)
                dataOut.write(metaBytes)
                FileInputStream(audioFile).use { input ->
                    input.copyTo(dataOut)
                }
                dataOut.flush()
            }
            true
        } finally {
            runCatching { channelClient.close(channel).await() }
        }
    }.onFailure { err ->
        Log.d(TAG, "Deferred Wear audio transfer: ${err.message}")
    }.getOrDefault(false)

    fun syncOngoingActivity() {
        WearOngoingTimerController.sync(context, _snapshot.value)
    }

    private fun loadFromDisk() {
        runCatching {
            if (snapshotFile.exists()) {
                val loaded = WearBenchCodec.decodeSnapshot(snapshotFile.readText())
                _snapshot.value = loaded
                _lastSyncedAtMs.value = loaded.generatedAtEpochMs
            }
        }
        runCatching {
            if (queueFile.exists()) {
                _pendingActions.value = WearBenchCodec.decodeActions(queueFile.readText())
            }
        }
        WearOngoingTimerController.sync(context, _snapshot.value)
    }

    private fun saveToDisk() {
        runCatching {
            _snapshot.value?.let { snap ->
                snapshotFile.writeText(WearBenchCodec.encodeSnapshot(snap))
            }
            queueFile.writeText(WearBenchCodec.encodeActions(_pendingActions.value))
        }
        WearOngoingTimerController.sync(context, _snapshot.value)
        CupcakeBenchTileService.requestUpdate(context)
        CupcakeBenchComplicationService.requestUpdate(context)
    }

    companion object {
        private const val TAG = "WearBenchRepository"

        fun persistRawSnapshotToDisk(context: Context, rawJson: String) {
            runCatching {
                val dir = File(context.filesDir, "cupcake_wear").apply { mkdirs() }
                File(dir, "snapshot.json").writeText(rawJson)
            }
            runCatching {
                val decoded = WearBenchCodec.decodeSnapshot(rawJson)
                WearOngoingTimerController.sync(context, decoded)
            }
            CupcakeBenchTileService.requestUpdate(context)
            CupcakeBenchComplicationService.requestUpdate(context)
        }
    }
}
