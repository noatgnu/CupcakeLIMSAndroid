package info.proteo.cupcakelims.bench.data

data class BenchEarconCue(
    val kind: BenchEarconKind,
    val id: Long
)

data class BenchVisualCue(
    val kind: BenchEarconKind,
    val message: String
) {
    val persistsUntilDismissed: Boolean
        get() = kind == BenchEarconKind.TIMER_DONE

    val isDismissible: Boolean
        get() = kind == BenchEarconKind.TIMER_DONE || kind == BenchEarconKind.ERROR

    fun survivesStatusChange(status: String): Boolean = persistsUntilDismissed || status == message

    companion object {
        val bannerKinds: Set<BenchEarconKind> = setOf(
            BenchEarconKind.CAPTURED,
            BenchEarconKind.ERROR,
            BenchEarconKind.TIMER_WARNING,
            BenchEarconKind.TIMER_DONE
        )

        fun raisedBy(cue: BenchEarconCue?, status: String): BenchVisualCue? {
            if (cue == null || cue.kind !in bannerKinds) return null
            return BenchVisualCue(cue.kind, status)
        }
    }
}
