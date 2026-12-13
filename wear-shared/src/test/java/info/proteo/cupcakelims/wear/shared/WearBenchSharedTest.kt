package info.proteo.cupcakelims.wear.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WearBenchSharedTest {

    @Test
    fun selectCachedSessionsEnforcesActivePlusThreePinnedMaxFour() {
        val sessions = (1..6).map { idx ->
            WearBenchSession(
                sessionClientId = "session-$idx",
                name = "Session $idx"
            )
        }
        val selected = WearBenchReconciler.selectCachedSessions(
            pinnedIds = listOf("session-2", "session-3", "session-4", "session-5"),
            recentActiveId = "session-1",
            allAvailable = sessions
        )
        assertEquals(4, selected.size)
        assertEquals(listOf("session-1", "session-2", "session-3", "session-4"), selected.map { it.sessionClientId })
        assertFalse(selected[0].isPinned)
        assertTrue(selected[1].isPinned)
        assertTrue(selected[2].isPinned)
        assertTrue(selected[3].isPinned)
    }

    @Test
    fun selectCachedSessionsDeduplicatesWhenActiveIsAlsoPinned() {
        val sessions = (1..4).map { idx ->
            WearBenchSession(
                sessionClientId = "session-$idx",
                name = "Session $idx"
            )
        }
        val selected = WearBenchReconciler.selectCachedSessions(
            pinnedIds = listOf("session-1", "session-2", "session-3"),
            recentActiveId = "session-1",
            allAvailable = sessions
        )
        assertEquals(3, selected.size)
        assertTrue(selected[0].isPinned)
    }

    @Test
    fun reconcileTimerStrictlyEnforcesPresetDurationOnly() {
        val noPreset = WearBenchReconciler.reconcileTimer(
            current = null,
            presetDurationSeconds = null,
            operation = WearBenchTimerOperation.START,
            occurredAtEpochMs = 10_000L
        )
        assertNull(noPreset)

        val started = WearBenchReconciler.reconcileTimer(
            current = null,
            presetDurationSeconds = 300,
            operation = WearBenchTimerOperation.START,
            occurredAtEpochMs = 1_000_000L
        )
        assertNotNull(started)
        assertTrue(started!!.started)
        assertEquals(300, started.originalDurationSeconds)
        assertEquals(240, started.remainingSeconds(1_060_000L))

        val paused = WearBenchReconciler.reconcileTimer(
            current = started,
            presetDurationSeconds = 300,
            operation = WearBenchTimerOperation.PAUSE,
            occurredAtEpochMs = 1_060_000L
        )
        assertFalse(paused!!.started)
        assertEquals(240, paused.currentDurationSeconds)

        val reset = WearBenchReconciler.reconcileTimer(
            current = paused,
            presetDurationSeconds = 300,
            operation = WearBenchTimerOperation.RESET,
            occurredAtEpochMs = 1_120_000L
        )
        assertFalse(reset!!.started)
        assertEquals(300, reset.currentDurationSeconds)
    }

    @Test
    fun optimisticApplyHandlesReserveNoteVariationAndStepProgress() {
        val snapshot = WearBenchSnapshot(
            instanceLabel = "Proteomics Lab",
            sessions = listOf(
                WearBenchSession(
                    sessionClientId = "sess-1",
                    name = "HEp-3 Dormancy Run 1",
                    activeStepIndex = 0,
                    steps = listOf(
                        WearBenchStep(
                            stepClientId = "step-1",
                            sectionTitle = "Lysis",
                            stepNumber = 1,
                            plainInstructions = "Add 500 uL RIPA buffer",
                            presetDurationSeconds = 300,
                            reagents = listOf(
                                WearBenchStepReagent(
                                    stepReagentServerId = 10L,
                                    reagentName = "RIPA Lysis Buffer",
                                    requiredQuantity = 500.0,
                                    unit = "µL",
                                    linkedStoredReagentClientId = "stored-1",
                                    storedReagentCurrentQuantity = 1000.0,
                                    storedReagentUnit = "µL"
                                )
                            )
                        ),
                        WearBenchStep(
                            stepClientId = "step-2",
                            sectionTitle = "Clarification",
                            stepNumber = 2,
                            plainInstructions = "Centrifuge"
                        )
                    )
                )
            )
        )

        var current = WearBenchReconciler.apply(
            WearBenchAction(
                actionId = "act-1",
                sessionClientId = "sess-1",
                stepClientId = "step-1",
                kind = WearBenchActionKind.ReserveReagent(
                    stepReagentServerId = 10L,
                    storedReagentClientId = "stored-1",
                    reagentName = "RIPA Lysis Buffer",
                    quantity = 500.0,
                    unit = "µL"
                )
            ),
            snapshot
        )
        assertEquals(500.0, current.sessions[0].steps[0].reagents[0].storedReagentCurrentQuantity!!, 0.001)

        current = WearBenchReconciler.apply(
            WearBenchAction(
                actionId = "act-2",
                sessionClientId = "sess-1",
                stepClientId = "step-1",
                kind = WearBenchActionKind.AddVariation("Incubated 10 min on ice")
            ),
            current
        )
        assertEquals("Variation: Incubated 10 min on ice", current.sessions[0].steps[0].recentNotes[0].text)

        current = WearBenchReconciler.apply(
            WearBenchAction(
                actionId = "act-3",
                sessionClientId = "sess-1",
                stepClientId = "step-2",
                kind = WearBenchActionKind.StepProgress(activeStepIndex = 1)
            ),
            current
        )
        assertEquals(1, current.sessions[0].activeStepIndex)
    }

    @Test
    fun deduplicatorAndCodecRoundTripWorkIdempotently() {
        var dedup = WearBenchActionDeduplicator(maxEntries = 2)
        val (firstNew, d1) = dedup.markIfNew("a1")
        assertTrue(firstNew)
        val (dupNew, d2) = d1.markIfNew("a1")
        assertFalse(dupNew)
        val (_, d3) = d2.markIfNew("a2")
        val (_, d4) = d3.markIfNew("a3")
        assertFalse(d4.contains("a1"))
        assertTrue(d4.contains("a2"))
        assertTrue(d4.contains("a3"))

        val actions = listOf(
            WearBenchAction(
                actionId = "act-audio",
                sessionClientId = "s1",
                stepClientId = "st1",
                kind = WearBenchActionKind.AudioNote("memo.m4a", 12.5)
            )
        )
        val decoded = WearBenchCodec.decodeActions(WearBenchCodec.encodeActions(actions))
        assertEquals(actions, decoded)
    }

    @Test
    fun tileSummaryPrioritizesActiveRunningPresetTimer() {
        val nowMs = 3_000_000L
        val snapshot = WearBenchSnapshot(
            instanceLabel = "Proteomics Lab",
            sessions = listOf(
                WearBenchSession(
                    sessionClientId = "idle-1",
                    name = "Idle Session",
                    steps = listOf(
                        WearBenchStep("st-0", sectionTitle = "Prep", stepNumber = 1, plainInstructions = "Prepare")
                    )
                ),
                WearBenchSession(
                    sessionClientId = "run-1",
                    name = "Active Run",
                    steps = listOf(
                        WearBenchStep(
                            stepClientId = "st-1",
                            sectionTitle = "Lysis",
                            stepNumber = 1,
                            plainInstructions = "Incubate 5 min",
                            presetDurationSeconds = 300,
                            timer = WearBenchTimerState(
                                started = true,
                                startTimeEpochMs = nowMs - 45_000L,
                                currentDurationSeconds = 300,
                                originalDurationSeconds = 300
                            )
                        )
                    )
                )
            )
        )
        val summary = WearBenchReconciler.tileSummary(snapshot, nowMs, pendingActionCount = 3)
        assertNotNull(summary)
        assertEquals("run-1", summary!!.sessionClientId)
        assertTrue(summary.timerRunning)
        assertEquals(255, summary.timerRemainingSeconds)
        assertEquals(nowMs + 255_000L, summary.timerEndEpochMs)
        assertEquals(3, summary.pendingActionCount)
    }

    @Test
    fun activeRunningTimerPrioritizesActiveStepThenSoonestRunningPresetTimer() {
        val nowMs = 5_000_000L
        val snapshot = WearBenchSnapshot(
            instanceLabel = "Proteomics Lab",
            sessions = listOf(
                WearBenchSession(
                    sessionClientId = "sess-a",
                    name = "Run A",
                    activeStepIndex = 1,
                    steps = listOf(
                        WearBenchStep(
                            stepClientId = "step-a1",
                            sectionTitle = "Lysis",
                            stepNumber = 1,
                            plainInstructions = "Incubate 5 min",
                            presetDurationSeconds = 300,
                            timer = WearBenchTimerState(
                                started = true,
                                startTimeEpochMs = nowMs - 200_000L,
                                currentDurationSeconds = 300,
                                originalDurationSeconds = 300
                            )
                        ),
                        WearBenchStep(
                            stepClientId = "step-a2",
                            sectionTitle = "Clarification",
                            stepNumber = 2,
                            plainInstructions = "Centrifuge",
                            presetDurationSeconds = 900,
                            timer = WearBenchTimerState(
                                started = false,
                                startTimeEpochMs = null,
                                currentDurationSeconds = 900,
                                originalDurationSeconds = 900
                            )
                        )
                    )
                ),
                WearBenchSession(
                    sessionClientId = "sess-b",
                    name = "Run B",
                    activeStepIndex = 0,
                    steps = listOf(
                        WearBenchStep(
                            stepClientId = "step-b1",
                            sectionTitle = "Expired",
                            stepNumber = 1,
                            plainInstructions = "Done",
                            presetDurationSeconds = 60,
                            timer = WearBenchTimerState(
                                started = true,
                                startTimeEpochMs = nowMs - 120_000L,
                                currentDurationSeconds = 60,
                                originalDurationSeconds = 60
                            )
                        )
                    )
                )
            )
        )

        val fallbackRunning = WearBenchReconciler.activeRunningTimer(snapshot, nowMs)
        assertNotNull(fallbackRunning)
        assertEquals("sess-a", fallbackRunning!!.sessionClientId)
        assertEquals("step-a1", fallbackRunning.stepClientId)
        assertEquals(100, fallbackRunning.remainingSeconds)
        assertEquals(nowMs + 100_000L, fallbackRunning.endEpochMs)

        val expiredOnly = WearBenchReconciler.activeRunningTimer(
            snapshot.copy(sessions = listOf(snapshot.sessions[1])),
            nowMs
        )
        assertNull(expiredOnly)
    }

    @Test
    fun watchDirectBleParserFormatsSnapshotAndAppliesToStepNotes() {
        val readings = BenchBLEGATTParser.parseSerialLine(
            "pH 7.42, 22.4 °C",
            deviceName = "BLE pH Meter"
        )
        assertEquals(2, readings.size)
        val note = BenchBLESessionFormatter.formatSnapshotNote(readings)
        assertEquals("[BLE · BLE pH Meter] pH 7.42, 22.4 °C", note)

        val snapshot = WearBenchSnapshot(
            instanceLabel = "Proteomics Lab",
            sessions = listOf(
                WearBenchSession(
                    sessionClientId = "sess-ble",
                    name = "Buffer Prep",
                    activeStepIndex = 0,
                    steps = listOf(
                        WearBenchStep(
                            stepClientId = "step-ble",
                            sectionTitle = "Adjust pH",
                            stepNumber = 1,
                            plainInstructions = "Adjust buffer pH to 7.4"
                        )
                    )
                )
            )
        )
        val updated = WearBenchReconciler.apply(
            WearBenchAction(
                actionId = "act-ble-1",
                sessionClientId = "sess-ble",
                stepClientId = "step-ble",
                kind = WearBenchActionKind.AddNote(note)
            ),
            snapshot
        )
        assertEquals(note, updated.sessions[0].steps[0].recentNotes.first().text)
    }
}
