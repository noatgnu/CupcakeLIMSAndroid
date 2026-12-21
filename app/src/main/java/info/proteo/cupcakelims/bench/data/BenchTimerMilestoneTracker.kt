package info.proteo.cupcakelims.bench.data

enum class BenchTimerMilestone {
    ONE_MINUTE,
    TEN_SECONDS,
    DONE;

    val earconKind: BenchEarconKind
        get() = when (this) {
            ONE_MINUTE, TEN_SECONDS -> BenchEarconKind.TIMER_WARNING
            DONE -> BenchEarconKind.TIMER_DONE
        }

    fun message(stepLabel: String): String = when (this) {
        ONE_MINUTE -> "1 minute remaining on $stepLabel."
        TEN_SECONDS -> "10 seconds remaining on $stepLabel."
        DONE -> "Timer complete for $stepLabel."
    }
}

data class BenchRunningTimerSnapshot(
    val id: String,
    val stepLabel: String,
    val runSignature: String,
    val totalDurationSeconds: Int,
    val remainingSeconds: Int
)

data class BenchTimerMilestoneEvent(
    val timerId: String,
    val stepLabel: String,
    val milestone: BenchTimerMilestone
) {
    val message: String get() = milestone.message(stepLabel)
    val earconKind: BenchEarconKind get() = milestone.earconKind
}

class BenchTimerMilestoneTracker {
    private data class TrackedRun(
        val signature: String,
        val fired: MutableSet<BenchTimerMilestone>
    )

    private val runsByTimerId = mutableMapOf<String, TrackedRun>()

    fun evaluate(runningTimers: List<BenchRunningTimerSnapshot>): List<BenchTimerMilestoneEvent> {
        val activeIds = runningTimers.map { it.id }.toSet()
        runsByTimerId.keys.retainAll(activeIds)

        val events = mutableListOf<BenchTimerMilestoneEvent>()
        for (timer in runningTimers) {
            if (timer.totalDurationSeconds <= 0) continue
            val existing = runsByTimerId[timer.id]
            val current = if (existing == null || existing.signature != timer.runSignature) {
                val initialFired = mutableSetOf<BenchTimerMilestone>()
                val firstSeenSeconds = minOf(timer.totalDurationSeconds, timer.remainingSeconds)
                if (firstSeenSeconds <= 60) {
                    initialFired.add(BenchTimerMilestone.ONE_MINUTE)
                }
                if (firstSeenSeconds <= 10) {
                    initialFired.add(BenchTimerMilestone.TEN_SECONDS)
                }
                if (timer.remainingSeconds <= 0) {
                    initialFired.add(BenchTimerMilestone.DONE)
                }
                TrackedRun(timer.runSignature, initialFired).also {
                    runsByTimerId[timer.id] = it
                }
            } else {
                existing
            }

            when {
                timer.remainingSeconds <= 0 -> {
                    if (current.fired.add(BenchTimerMilestone.DONE)) {
                        current.fired.add(BenchTimerMilestone.ONE_MINUTE)
                        current.fired.add(BenchTimerMilestone.TEN_SECONDS)
                        events.add(
                            BenchTimerMilestoneEvent(
                                timerId = timer.id,
                                stepLabel = timer.stepLabel,
                                milestone = BenchTimerMilestone.DONE
                            )
                        )
                    }
                }
                timer.remainingSeconds <= 10 -> {
                    if (current.fired.add(BenchTimerMilestone.TEN_SECONDS)) {
                        current.fired.add(BenchTimerMilestone.ONE_MINUTE)
                        events.add(
                            BenchTimerMilestoneEvent(
                                timerId = timer.id,
                                stepLabel = timer.stepLabel,
                                milestone = BenchTimerMilestone.TEN_SECONDS
                            )
                        )
                    }
                }
                timer.remainingSeconds <= 60 -> {
                    if (current.fired.add(BenchTimerMilestone.ONE_MINUTE)) {
                        events.add(
                            BenchTimerMilestoneEvent(
                                timerId = timer.id,
                                stepLabel = timer.stepLabel,
                                milestone = BenchTimerMilestone.ONE_MINUTE
                            )
                        )
                    }
                }
            }
        }
        return events
    }

    fun reset() {
        runsByTimerId.clear()
    }
}
