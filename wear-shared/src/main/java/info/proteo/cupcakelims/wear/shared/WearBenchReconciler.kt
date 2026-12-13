package info.proteo.cupcakelims.wear.shared

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object WearBenchReconciler {

    fun reconcileTimer(
        current: WearBenchTimerState?,
        presetDurationSeconds: Int?,
        operation: WearBenchTimerOperation,
        occurredAtEpochMs: Long
    ): WearBenchTimerState? {
        val preset = presetDurationSeconds?.takeIf { it > 0 } ?: return null
        val base = current ?: WearBenchTimerState(
            timeKeeperClientId = null,
            started = false,
            startTimeEpochMs = null,
            currentDurationSeconds = preset,
            originalDurationSeconds = preset
        )
        val original = if (base.originalDurationSeconds > 0) base.originalDurationSeconds else preset

        return when (operation) {
            WearBenchTimerOperation.START -> {
                if (base.started) {
                    base
                } else {
                    val resumeFrom = if (base.currentDurationSeconds > 0) base.currentDurationSeconds else preset
                    base.copy(
                        started = true,
                        startTimeEpochMs = occurredAtEpochMs,
                        currentDurationSeconds = resumeFrom,
                        originalDurationSeconds = original
                    )
                }
            }

            WearBenchTimerOperation.PAUSE -> {
                val remaining = base.remainingSeconds(occurredAtEpochMs)
                base.copy(
                    started = false,
                    startTimeEpochMs = null,
                    currentDurationSeconds = remaining,
                    originalDurationSeconds = original
                )
            }

            WearBenchTimerOperation.RESET -> {
                base.copy(
                    started = false,
                    startTimeEpochMs = null,
                    currentDurationSeconds = preset,
                    originalDurationSeconds = preset
                )
            }
        }
    }

    fun apply(action: WearBenchAction, snapshot: WearBenchSnapshot): WearBenchSnapshot {
        val updatedSessions = snapshot.sessions.map { session ->
            if (session.sessionClientId != action.sessionClientId) {
                session
            } else {
                applyToSession(action, session)
            }
        }
        return snapshot.copy(sessions = updatedSessions)
    }

    private fun applyToSession(action: WearBenchAction, session: WearBenchSession): WearBenchSession {
        return when (val kind = action.kind) {
            is WearBenchActionKind.StepProgress -> {
                val clamped = if (session.steps.isEmpty()) 0 else kind.activeStepIndex.coerceIn(0, session.steps.lastIndex)
                session.copy(activeStepIndex = clamped)
            }

            is WearBenchActionKind.Timer -> {
                val targetStepId = action.stepClientId ?: return session
                val updatedSteps = session.steps.map { step ->
                    if (step.stepClientId != targetStepId) {
                        step
                    } else {
                        val updatedTimer = reconcileTimer(
                            current = step.timer,
                            presetDurationSeconds = step.presetDurationSeconds,
                            operation = kind.operation,
                            occurredAtEpochMs = action.occurredAtEpochMs
                        )
                        step.copy(timer = updatedTimer)
                    }
                }
                session.copy(steps = updatedSteps)
            }

            is WearBenchActionKind.AddNote -> {
                appendNote(session, action.stepClientId, action.actionId, kind.text, action.occurredAtEpochMs)
            }

            is WearBenchActionKind.AddVariation -> {
                appendNote(session, action.stepClientId, action.actionId, "Variation: ${kind.text}", action.occurredAtEpochMs)
            }

            is WearBenchActionKind.AudioNote -> {
                val label = "[Voice memo queued (${kind.durationSeconds.toInt()}s)]"
                appendNote(session, action.stepClientId, action.actionId, label, action.occurredAtEpochMs)
            }

            is WearBenchActionKind.ReserveReagent -> {
                val targetStepId = action.stepClientId ?: return session
                val updatedSteps = session.steps.map { step ->
                    if (step.stepClientId != targetStepId) {
                        step
                    } else {
                        val updatedReagents = step.reagents.map { reagent ->
                            if (reagent.linkedStoredReagentClientId == kind.storedReagentClientId &&
                                reagent.storedReagentCurrentQuantity != null
                            ) {
                                reagent.copy(
                                    storedReagentCurrentQuantity = maxOf(0.0, reagent.storedReagentCurrentQuantity - kind.quantity)
                                )
                            } else {
                                reagent
                            }
                        }
                        step.copy(reagents = updatedReagents)
                    }
                }
                session.copy(steps = updatedSteps)
            }
        }
    }

    private fun appendNote(
        session: WearBenchSession,
        stepClientId: String?,
        noteId: String,
        text: String,
        occurredAtEpochMs: Long
    ): WearBenchSession {
        val targetStepId = stepClientId ?: return session
        val updatedSteps = session.steps.map { step ->
            if (step.stepClientId != targetStepId) {
                step
            } else {
                val note = WearBenchNote(id = noteId, text = text, createdAtEpochMs = occurredAtEpochMs)
                val notes = (listOf(note) + step.recentNotes.filterNot { it.id == noteId })
                    .take(WearBenchWireKeys.MAX_RECENT_NOTES_PER_STEP)
                step.copy(recentNotes = notes)
            }
        }
        return session.copy(steps = updatedSteps)
    }

    fun selectCachedSessions(
        pinnedIds: List<String>,
        recentActiveId: String?,
        allAvailable: List<WearBenchSession>,
        maxPinned: Int = WearBenchWireKeys.MAX_PINNED_SESSIONS,
        maxTotal: Int = WearBenchWireKeys.MAX_TOTAL_SESSIONS
    ): List<WearBenchSession> {
        val byId = allAvailable.associateBy { it.sessionClientId }
        val result = mutableListOf<WearBenchSession>()
        val seen = mutableSetOf<String>()

        val cappedPins = pinnedIds.distinct().take(maxPinned)
        val pinnedSet = cappedPins.toSet()

        if (recentActiveId != null) {
            val active = byId[recentActiveId]
            if (active != null && seen.add(active.sessionClientId)) {
                result.add(active.copy(isPinned = active.sessionClientId in pinnedSet))
            }
        }

        for (pinnedId in cappedPins) {
            if (result.size >= maxTotal) break
            val pinned = byId[pinnedId]
            if (pinned != null && seen.add(pinned.sessionClientId)) {
                result.add(pinned.copy(isPinned = true))
            }
        }

        return result.take(maxTotal)
    }

    fun tileSummary(
        snapshot: WearBenchSnapshot?,
        nowEpochMs: Long,
        pendingActionCount: Int = 0
    ): WearBenchTileSummary? {
        if (snapshot == null || snapshot.sessions.isEmpty()) return null

        val prioritized = snapshot.sessions.firstOrNull { session ->
            if (session.steps.isEmpty()) return@firstOrNull false
            val idx = session.activeStepIndex.coerceIn(0, session.steps.lastIndex)
            val step = session.steps[idx]
            step.hasPresetTimer && step.timer?.started == true
        } ?: snapshot.sessions.first()

        if (prioritized.steps.isEmpty()) {
            return WearBenchTileSummary(
                sessionClientId = prioritized.sessionClientId,
                sessionName = prioritized.name,
                stepNumber = 1,
                totalSteps = 1,
                sectionTitle = snapshot.instanceLabel,
                timerRunning = false,
                pendingActionCount = pendingActionCount
            )
        }

        val idx = prioritized.activeStepIndex.coerceIn(0, prioritized.steps.lastIndex)
        val step = prioritized.steps[idx]
        val preset = step.presetDurationSeconds?.takeIf { it > 0 }

        var running = false
        var remaining: Int? = null
        var endMs: Long? = null
        if (preset != null) {
            val timer = step.timer
            if (timer != null) {
                val rem = timer.remainingSeconds(nowEpochMs)
                remaining = rem
                running = timer.started && rem > 0
                endMs = if (running) nowEpochMs + rem * 1000L else null
            } else {
                remaining = preset
            }
        }

        return WearBenchTileSummary(
            sessionClientId = prioritized.sessionClientId,
            sessionName = prioritized.name,
            stepNumber = step.stepNumber,
            totalSteps = prioritized.steps.size,
            sectionTitle = step.sectionTitle,
            timerRunning = running,
            timerEndEpochMs = endMs,
            timerRemainingSeconds = remaining,
            timerPresetSeconds = preset,
            pendingActionCount = pendingActionCount
        )
    }

    fun activeRunningTimer(
        snapshot: WearBenchSnapshot?,
        nowEpochMs: Long
    ): WearBenchActiveTimer? {
        if (snapshot == null || snapshot.sessions.isEmpty()) return null

        fun buildActive(session: WearBenchSession, step: WearBenchStep): WearBenchActiveTimer? {
            val preset = step.presetDurationSeconds?.takeIf { it > 0 } ?: return null
            val timer = step.timer ?: return null
            if (!timer.started) return null
            val remaining = timer.remainingSeconds(nowEpochMs)
            if (remaining <= 0) return null
            return WearBenchActiveTimer(
                sessionClientId = session.sessionClientId,
                sessionName = session.name,
                stepClientId = step.stepClientId,
                stepNumber = step.stepNumber,
                totalSteps = maxOf(1, session.steps.size),
                sectionTitle = step.sectionTitle,
                remainingSeconds = remaining,
                endEpochMs = nowEpochMs + remaining * 1000L,
                presetDurationSeconds = preset
            )
        }

        for (session in snapshot.sessions) {
            if (session.steps.isEmpty()) continue
            val idx = session.activeStepIndex.coerceIn(0, session.steps.lastIndex)
            buildActive(session, session.steps[idx])?.let { return it }
        }

        val candidates = snapshot.sessions.flatMap { session ->
            session.steps.mapNotNull { step -> buildActive(session, step) }
        }
        return candidates.minByOrNull { it.remainingSeconds }
    }
}

@Serializable
data class WearBenchActionDeduplicator(
    val processedIds: List<String> = emptyList(),
    val maxEntries: Int = 512
) {
    fun contains(actionId: String): Boolean = actionId in processedIds

    fun markIfNew(actionId: String): Pair<Boolean, WearBenchActionDeduplicator> {
        if (actionId in processedIds) {
            return false to this
        }
        val next = (processedIds + actionId).takeLast(maxEntries)
        return true to copy(processedIds = next)
    }
}

object WearBenchCodec {
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encodeSnapshot(snapshot: WearBenchSnapshot): String = json.encodeToString(snapshot)

    fun decodeSnapshot(raw: String): WearBenchSnapshot = json.decodeFromString(raw)

    fun encodeActions(actions: List<WearBenchAction>): String = json.encodeToString(actions)

    fun decodeActions(raw: String): List<WearBenchAction> = json.decodeFromString(raw)

    fun encodeSingleAction(action: WearBenchAction): String = json.encodeToString(action)

    fun decodeSingleAction(raw: String): WearBenchAction = json.decodeFromString(raw)

    fun encodeDeduplicator(dedup: WearBenchActionDeduplicator): String = json.encodeToString(dedup)

    fun decodeDeduplicator(raw: String): WearBenchActionDeduplicator = json.decodeFromString(raw)
}
