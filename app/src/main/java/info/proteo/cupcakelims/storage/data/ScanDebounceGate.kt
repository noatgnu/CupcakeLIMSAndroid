package info.proteo.cupcakelims.storage.data

class ScanDebounceGate(
    val cooldownMillis: Long = 2_500L
) {
    private val lastAcceptedByPayload = LinkedHashMap<String, Long>()
    var lastAcceptedPayload: String? = null
        private set
    var lastAcceptedAtMillis: Long? = null
        private set

    @Synchronized
    fun acceptIfReady(rawPayload: String, nowMillis: Long = System.currentTimeMillis()): String? {
        val normalized = rawPayload.trim()
        if (normalized.isEmpty()) return null
        val previous = lastAcceptedByPayload[normalized]
        if (previous != null && (nowMillis - previous) < cooldownMillis) {
            return null
        }
        lastAcceptedByPayload[normalized] = nowMillis
        lastAcceptedPayload = normalized
        lastAcceptedAtMillis = nowMillis
        val cutoff = nowMillis - maxOf(cooldownMillis * 4L, 30_000L)
        lastAcceptedByPayload.entries.removeAll { it.value < cutoff }
        return normalized
    }

    @Synchronized
    fun reset() {
        lastAcceptedByPayload.clear()
        lastAcceptedPayload = null
        lastAcceptedAtMillis = null
    }
}

data class BenchStepReagentInput(
    val stepReagentServerId: Long?,
    val reagentServerId: Long?,
    val reagentName: String,
    val requiredQuantity: Double,
    val unit: String
)

data class BenchReagentScanSuggestion(
    val quantity: Double,
    val unit: String,
    val matchedStepReagentServerId: Long?,
    val matchesActiveStep: Boolean,
    val alreadyReserved: Double
)

object BenchScanSuggestionCalculator {
    fun suggest(
        storedReagentServerId: Long?,
        storedReagentName: String,
        storedReagentUnit: String?,
        stepReagents: List<BenchStepReagentInput>,
        alreadyReservedByStepReagentId: Map<Long, Double> = emptyMap(),
        fallbackQuantity: Double = 1.0
    ): BenchReagentScanSuggestion {
        val matched = stepReagents.firstOrNull { candidate ->
            (storedReagentServerId != null && candidate.reagentServerId != null && storedReagentServerId == candidate.reagentServerId) ||
                candidate.reagentName.equals(storedReagentName, ignoreCase = true)
        }

        if (matched == null) {
            val fallbackUnit = storedReagentUnit?.trim()?.takeIf { it.isNotEmpty() } ?: "unit"
            return BenchReagentScanSuggestion(
                quantity = fallbackQuantity,
                unit = fallbackUnit,
                matchedStepReagentServerId = null,
                matchesActiveStep = false,
                alreadyReserved = 0.0
            )
        }

        val reserved = matched.stepReagentServerId?.let { alreadyReservedByStepReagentId[it] } ?: 0.0
        val remaining = matched.requiredQuantity - reserved
        val suggested = if (remaining > 0.0) remaining else matched.requiredQuantity
        val unit = matched.unit.trim().takeIf { it.isNotEmpty() }
            ?: storedReagentUnit?.trim()?.takeIf { it.isNotEmpty() }
            ?: "unit"

        return BenchReagentScanSuggestion(
            quantity = suggested,
            unit = unit,
            matchedStepReagentServerId = matched.stepReagentServerId,
            matchesActiveStep = true,
            alreadyReserved = reserved
        )
    }
}
