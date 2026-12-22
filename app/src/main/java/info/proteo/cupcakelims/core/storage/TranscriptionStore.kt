package info.proteo.cupcakelims.core.storage

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import info.proteo.cupcakelims.bench.data.BenchOCRCaptureQuality
import info.proteo.cupcakelims.bench.data.BenchWakeWordModelStore
import info.proteo.cupcakelims.bench.data.BenchWakeWordSensitivity
import info.proteo.cupcakelims.transcription.data.SpokenLanguages
import info.proteo.cupcakelims.transcription.data.TranscriptionEngineKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

private val Context.transcriptionDataStore by preferencesDataStore(name = "cupcake_transcription")

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class TranscriptionStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val ENGINE_KIND = stringPreferencesKey("engine_kind")
        val SPOKEN_LANGUAGE = stringPreferencesKey("spoken_language")
        val VOCABULARY = stringSetPreferencesKey("custom_vocabulary")
        val WAKE_WORD_ENABLED = booleanPreferencesKey("bench_wake_word_enabled")
        val WAKE_WORD_PHRASE = stringPreferencesKey("bench_wake_word_phrase")
        val WAKE_WORD_SENSITIVITY = stringPreferencesKey("bench_wake_word_sensitivity")
        val OCR_CAPTURE_QUALITY = stringPreferencesKey("bench_ocr_capture_quality")
        val BENCH_SLM_ENABLED = booleanPreferencesKey("bench_slm_enabled")
        val BENCH_HAPTICS_ENABLED = booleanPreferencesKey("bench_haptics_enabled")
        val BENCH_SLM_MODEL_PATH = stringPreferencesKey("bench_slm_model_path")
        fun overrideEnabled(instanceId: String) = booleanPreferencesKey("engine_override_enabled_$instanceId")
        fun vocabularyImported(storageKey: String) = booleanPreferencesKey("vocabulary_imported_$storageKey")
        fun instanceEngine(instanceId: String) = stringPreferencesKey("engine_override_$instanceId")
    }

    val engineKind: Flow<TranscriptionEngineKind> =
        context.transcriptionDataStore.data.map { TranscriptionEngineKind.fromWireValue(it[Keys.ENGINE_KIND]) }

    suspend fun setEngineKind(kind: TranscriptionEngineKind) {
        context.transcriptionDataStore.edit { it[Keys.ENGINE_KIND] = kind.wireValue }
    }

    fun instanceOverrideEnabled(instanceId: String): Flow<Boolean> =
        context.transcriptionDataStore.data.map { it[Keys.overrideEnabled(instanceId)] ?: false }

    suspend fun setInstanceOverrideEnabled(instanceId: String, enabled: Boolean) {
        context.transcriptionDataStore.edit { it[Keys.overrideEnabled(instanceId)] = enabled }
    }

    fun instanceEngineKind(instanceId: String): Flow<TranscriptionEngineKind> =
        context.transcriptionDataStore.data.map { TranscriptionEngineKind.fromWireValue(it[Keys.instanceEngine(instanceId)]) }

    suspend fun setInstanceEngineKind(instanceId: String, kind: TranscriptionEngineKind) {
        context.transcriptionDataStore.edit { it[Keys.instanceEngine(instanceId)] = kind.wireValue }
    }

    fun effectiveEngineKind(activeContext: ActiveContext): Flow<TranscriptionEngineKind> {
        val instanceId = activeContext.instanceIdOrNull() ?: return engineKind
        return instanceOverrideEnabled(instanceId).flatMapLatest { overridden ->
            if (overridden) instanceEngineKind(instanceId) else engineKind
        }
    }

    val spokenLanguage: Flow<String> = context.transcriptionDataStore.data.map {
        it[Keys.SPOKEN_LANGUAGE] ?: SpokenLanguages.defaultFor(Locale.getDefault().toLanguageTag())
    }

    suspend fun setSpokenLanguage(code: String) {
        context.transcriptionDataStore.edit { it[Keys.SPOKEN_LANGUAGE] = code }
    }

    val customVocabulary: Flow<List<String>> =
        context.transcriptionDataStore.data.map { (it[Keys.VOCABULARY] ?: emptySet()).sorted() }

    suspend fun addVocabularyTerm(term: String) {
        val trimmed = term.trim()
        if (trimmed.isEmpty()) return
        context.transcriptionDataStore.edit { preferences ->
            val existing = preferences[Keys.VOCABULARY] ?: emptySet()
            if (existing.none { it.equals(trimmed, ignoreCase = true) }) {
                preferences[Keys.VOCABULARY] = existing + trimmed
            }
        }
    }

    suspend fun isVocabularyImported(storageKey: String): Boolean =
        context.transcriptionDataStore.data.first()[Keys.vocabularyImported(storageKey)] == true

    suspend fun markVocabularyImported(storageKey: String) {
        context.transcriptionDataStore.edit { it[Keys.vocabularyImported(storageKey)] = true }
    }

    suspend fun removeVocabularyTerm(term: String) {
        context.transcriptionDataStore.edit { preferences ->
            preferences[Keys.VOCABULARY] = (preferences[Keys.VOCABULARY] ?: emptySet()) - term
        }
    }

    val wakeWordEnabled: Flow<Boolean> =
        context.transcriptionDataStore.data.map { it[Keys.WAKE_WORD_ENABLED] ?: false }

    suspend fun setWakeWordEnabled(enabled: Boolean) {
        context.transcriptionDataStore.edit { it[Keys.WAKE_WORD_ENABLED] = enabled }
    }

    val benchHapticsEnabled: Flow<Boolean> =
        context.transcriptionDataStore.data.map { it[Keys.BENCH_HAPTICS_ENABLED] ?: true }

    suspend fun setBenchHapticsEnabled(enabled: Boolean) {
        context.transcriptionDataStore.edit { it[Keys.BENCH_HAPTICS_ENABLED] = enabled }
    }

    val wakeWordPhrase: Flow<String> =
        context.transcriptionDataStore.data.map {
            it[Keys.WAKE_WORD_PHRASE]?.trim()?.takeIf { s -> s.isNotEmpty() } ?: BenchWakeWordModelStore.DEFAULT_PHRASE
        }

    suspend fun setWakeWordPhrase(phrase: String) {
        val cleaned = phrase.trim().ifEmpty { BenchWakeWordModelStore.DEFAULT_PHRASE }
        context.transcriptionDataStore.edit { it[Keys.WAKE_WORD_PHRASE] = cleaned }
    }

    val wakeWordSensitivity: Flow<BenchWakeWordSensitivity> =
        context.transcriptionDataStore.data.map {
            BenchWakeWordSensitivity.fromWireValue(it[Keys.WAKE_WORD_SENSITIVITY])
        }

    suspend fun setWakeWordSensitivity(sensitivity: BenchWakeWordSensitivity) {
        context.transcriptionDataStore.edit { it[Keys.WAKE_WORD_SENSITIVITY] = sensitivity.wireValue }
    }

    val ocrCaptureQuality: Flow<BenchOCRCaptureQuality> =
        context.transcriptionDataStore.data.map {
            BenchOCRCaptureQuality.fromWireValue(it[Keys.OCR_CAPTURE_QUALITY])
        }

    suspend fun setOCRCaptureQuality(quality: BenchOCRCaptureQuality) {
        context.transcriptionDataStore.edit { it[Keys.OCR_CAPTURE_QUALITY] = quality.wireValue }
    }

    val benchSlmEnabled: Flow<Boolean> =
        context.transcriptionDataStore.data.map { it[Keys.BENCH_SLM_ENABLED] ?: false }

    suspend fun setBenchSlmEnabled(enabled: Boolean) {
        context.transcriptionDataStore.edit { it[Keys.BENCH_SLM_ENABLED] = enabled }
    }

    val benchSlmModelPath: Flow<String?> =
        context.transcriptionDataStore.data.map { it[Keys.BENCH_SLM_MODEL_PATH]?.takeIf { s -> s.isNotBlank() } }

    suspend fun setBenchSlmModelPath(path: String?) {
        context.transcriptionDataStore.edit { prefs ->
            if (path.isNullOrBlank()) {
                prefs.remove(Keys.BENCH_SLM_MODEL_PATH)
            } else {
                prefs[Keys.BENCH_SLM_MODEL_PATH] = path
            }
        }
    }
}
