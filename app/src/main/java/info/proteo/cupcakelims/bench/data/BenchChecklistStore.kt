package info.proteo.cupcakelims.bench.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import javax.inject.Inject
import javax.inject.Singleton

private val Context.benchChecklistDataStore by preferencesDataStore(name = "cupcake_bench_checklist")

@Serializable
data class BenchSessionChecklistProgress(
    val completedStepIds: Set<String> = emptySet(),
    val completedReagentIds: Set<String> = emptySet()
) {
    val isEmpty: Boolean
        get() = completedStepIds.isEmpty() && completedReagentIds.isEmpty()

    fun isStepCompleted(stepClientId: String): Boolean =
        stepClientId.lowercase() in completedStepIds

    fun isReagentCompleted(stepReagentClientId: String): Boolean =
        stepReagentClientId.lowercase() in completedReagentIds

    fun completedStepCount(stepClientIds: Collection<String>): Int =
        stepClientIds.count { it.lowercase() in completedStepIds }

    fun completedReagentCount(reagentClientIds: Collection<String>): Int =
        reagentClientIds.count { it.lowercase() in completedReagentIds }

    fun normalized(): BenchSessionChecklistProgress = BenchSessionChecklistProgress(
        completedStepIds = completedStepIds.map { it.lowercase() }.toSet(),
        completedReagentIds = completedReagentIds.map { it.lowercase() }.toSet()
    )
}

@Serializable
data class BenchChecklistStoragePayload(
    val version: Int = 2,
    val contexts: Map<String, Map<String, BenchSessionChecklistProgress>> = emptyMap()
)

object BenchChecklistCodec {
    const val LEGACY_CONTEXT_KEY = "standalone"

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    fun decodeContexts(raw: String?): Map<String, Map<String, BenchSessionChecklistProgress>> {
        if (raw.isNullOrBlank()) return emptyMap()
        val element = runCatching { json.parseToJsonElement(raw) }.getOrNull() as? JsonObject ?: return emptyMap()
        if ("contexts" in element) {
            val versioned = runCatching {
                json.decodeFromJsonElement<BenchChecklistStoragePayload>(element)
            }.getOrNull()
            if (versioned != null) {
                return sanitizeContexts(versioned.contexts)
            }
        }
        val legacy = runCatching {
            json.decodeFromJsonElement<Map<String, BenchSessionChecklistProgress>>(element)
        }.getOrNull()
        if (legacy != null) {
            val cleaned = sanitizeSessions(legacy)
            return if (cleaned.isEmpty()) emptyMap() else mapOf(LEGACY_CONTEXT_KEY to cleaned)
        }
        return emptyMap()
    }

    fun encodeContexts(contexts: Map<String, Map<String, BenchSessionChecklistProgress>>): String =
        json.encodeToString(BenchChecklistStoragePayload(version = 2, contexts = sanitizeContexts(contexts)))

    fun withStepCompleted(
        contexts: Map<String, Map<String, BenchSessionChecklistProgress>>,
        contextKey: String,
        sessionClientId: String,
        stepClientId: String,
        completed: Boolean
    ): Map<String, Map<String, BenchSessionChecklistProgress>> {
        val sessionKey = sessionClientId.lowercase()
        val stepKey = stepClientId.lowercase()
        val contextSessions = contexts[contextKey].orEmpty()
        val current = contextSessions[sessionKey] ?: BenchSessionChecklistProgress()
        val updatedSteps = if (completed) {
            current.completedStepIds + stepKey
        } else {
            current.completedStepIds - stepKey
        }
        return withSessionProgress(contexts, contextKey, sessionKey, current.copy(completedStepIds = updatedSteps))
    }

    fun withReagentCompleted(
        contexts: Map<String, Map<String, BenchSessionChecklistProgress>>,
        contextKey: String,
        sessionClientId: String,
        stepReagentClientId: String,
        completed: Boolean
    ): Map<String, Map<String, BenchSessionChecklistProgress>> {
        val sessionKey = sessionClientId.lowercase()
        val reagentKey = stepReagentClientId.lowercase()
        val contextSessions = contexts[contextKey].orEmpty()
        val current = contextSessions[sessionKey] ?: BenchSessionChecklistProgress()
        val updatedReagents = if (completed) {
            current.completedReagentIds + reagentKey
        } else {
            current.completedReagentIds - reagentKey
        }
        return withSessionProgress(contexts, contextKey, sessionKey, current.copy(completedReagentIds = updatedReagents))
    }

    fun withSessionProgress(
        contexts: Map<String, Map<String, BenchSessionChecklistProgress>>,
        contextKey: String,
        sessionClientId: String,
        progress: BenchSessionChecklistProgress
    ): Map<String, Map<String, BenchSessionChecklistProgress>> {
        val sessionKey = sessionClientId.lowercase()
        val normalized = progress.normalized()
        val contextSessions = contexts[contextKey].orEmpty()
        val updatedContext = if (normalized.isEmpty) {
            contextSessions - sessionKey
        } else {
            contextSessions + (sessionKey to normalized)
        }
        return if (updatedContext.isEmpty()) {
            contexts - contextKey
        } else {
            contexts + (contextKey to updatedContext)
        }
    }

    fun withMergedProgress(
        contexts: Map<String, Map<String, BenchSessionChecklistProgress>>,
        contextKey: String,
        sessionClientId: String,
        progress: BenchSessionChecklistProgress
    ): Map<String, Map<String, BenchSessionChecklistProgress>> {
        val sessionKey = sessionClientId.lowercase()
        val existing = contexts[contextKey]?.get(sessionKey) ?: BenchSessionChecklistProgress()
        val incoming = progress.normalized()
        val merged = BenchSessionChecklistProgress(
            completedStepIds = existing.completedStepIds + incoming.completedStepIds,
            completedReagentIds = existing.completedReagentIds + incoming.completedReagentIds
        )
        return withSessionProgress(contexts, contextKey, sessionKey, merged)
    }

    fun withoutSession(
        contexts: Map<String, Map<String, BenchSessionChecklistProgress>>,
        contextKey: String,
        sessionClientId: String
    ): Map<String, Map<String, BenchSessionChecklistProgress>> {
        val sessionKey = sessionClientId.lowercase()
        val contextSessions = contexts[contextKey] ?: return contexts
        val updated = contextSessions - sessionKey
        return if (updated.isEmpty()) contexts - contextKey else contexts + (contextKey to updated)
    }

    fun withoutContext(
        contexts: Map<String, Map<String, BenchSessionChecklistProgress>>,
        contextKey: String
    ): Map<String, Map<String, BenchSessionChecklistProgress>> = contexts - contextKey

    private fun sanitizeContexts(
        raw: Map<String, Map<String, BenchSessionChecklistProgress>>
    ): Map<String, Map<String, BenchSessionChecklistProgress>> = buildMap {
        for ((ctx, sessions) in raw) {
            val cleaned = sanitizeSessions(sessions)
            if (cleaned.isNotEmpty()) put(ctx, cleaned)
        }
    }

    private fun sanitizeSessions(
        raw: Map<String, BenchSessionChecklistProgress>
    ): Map<String, BenchSessionChecklistProgress> = buildMap {
        for ((sessionId, progress) in raw) {
            val normalized = progress.normalized()
            if (!normalized.isEmpty) put(sessionId.lowercase(), normalized)
        }
    }
}

@Singleton
class BenchChecklistStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val PROGRESS_JSON = stringPreferencesKey("bench_session_checklist_progress_json")
    }

    val allContexts: Flow<Map<String, Map<String, BenchSessionChecklistProgress>>> =
        context.benchChecklistDataStore.data.map { prefs ->
            BenchChecklistCodec.decodeContexts(prefs[Keys.PROGRESS_JSON])
        }

    fun observeContext(contextKey: String): Flow<Map<String, BenchSessionChecklistProgress>> =
        allContexts.map { it[contextKey].orEmpty() }

    fun observeSession(contextKey: String, sessionClientId: String): Flow<BenchSessionChecklistProgress> {
        val key = sessionClientId.lowercase()
        return observeContext(contextKey).map { it[key] ?: BenchSessionChecklistProgress() }
    }

    suspend fun currentForContext(contextKey: String): Map<String, BenchSessionChecklistProgress> =
        allContexts.first()[contextKey].orEmpty()

    suspend fun currentForSession(contextKey: String, sessionClientId: String): BenchSessionChecklistProgress =
        currentForContext(contextKey)[sessionClientId.lowercase()] ?: BenchSessionChecklistProgress()

    suspend fun setStepCompleted(
        contextKey: String,
        sessionClientId: String,
        stepClientId: String,
        completed: Boolean
    ) {
        updateContexts { current ->
            BenchChecklistCodec.withStepCompleted(current, contextKey, sessionClientId, stepClientId, completed)
        }
    }

    suspend fun toggleStep(contextKey: String, sessionClientId: String, stepClientId: String): Boolean {
        var result = false
        updateContexts { current ->
            val progress = current[contextKey]?.get(sessionClientId.lowercase()) ?: BenchSessionChecklistProgress()
            val nextValue = !progress.isStepCompleted(stepClientId)
            result = nextValue
            BenchChecklistCodec.withStepCompleted(current, contextKey, sessionClientId, stepClientId, nextValue)
        }
        return result
    }

    suspend fun setReagentCompleted(
        contextKey: String,
        sessionClientId: String,
        stepReagentClientId: String,
        completed: Boolean
    ) {
        updateContexts { current ->
            BenchChecklistCodec.withReagentCompleted(current, contextKey, sessionClientId, stepReagentClientId, completed)
        }
    }

    suspend fun toggleReagent(contextKey: String, sessionClientId: String, stepReagentClientId: String): Boolean {
        var result = false
        updateContexts { current ->
            val progress = current[contextKey]?.get(sessionClientId.lowercase()) ?: BenchSessionChecklistProgress()
            val nextValue = !progress.isReagentCompleted(stepReagentClientId)
            result = nextValue
            BenchChecklistCodec.withReagentCompleted(current, contextKey, sessionClientId, stepReagentClientId, nextValue)
        }
        return result
    }

    suspend fun setProgress(
        contextKey: String,
        sessionClientId: String,
        progress: BenchSessionChecklistProgress
    ) {
        updateContexts { current ->
            BenchChecklistCodec.withSessionProgress(current, contextKey, sessionClientId, progress)
        }
    }

    suspend fun mergeProgress(
        contextKey: String,
        sessionClientId: String,
        progress: BenchSessionChecklistProgress
    ) {
        if (progress.isEmpty) return
        updateContexts { current ->
            BenchChecklistCodec.withMergedProgress(current, contextKey, sessionClientId, progress)
        }
    }

    suspend fun clearSession(contextKey: String, sessionClientId: String) {
        updateContexts { current ->
            BenchChecklistCodec.withoutSession(current, contextKey, sessionClientId)
        }
    }

    suspend fun clearContext(contextKey: String) {
        updateContexts { current ->
            BenchChecklistCodec.withoutContext(current, contextKey)
        }
    }

    suspend fun clearAll() {
        context.benchChecklistDataStore.edit { prefs ->
            prefs.remove(Keys.PROGRESS_JSON)
        }
    }

    private suspend fun updateContexts(
        transform: (Map<String, Map<String, BenchSessionChecklistProgress>>) -> Map<String, Map<String, BenchSessionChecklistProgress>>
    ) {
        context.benchChecklistDataStore.edit { prefs ->
            val current = BenchChecklistCodec.decodeContexts(prefs[Keys.PROGRESS_JSON])
            val updated = transform(current)
            if (updated.isEmpty()) {
                prefs.remove(Keys.PROGRESS_JSON)
            } else {
                prefs[Keys.PROGRESS_JSON] = BenchChecklistCodec.encodeContexts(updated)
            }
        }
    }
}
