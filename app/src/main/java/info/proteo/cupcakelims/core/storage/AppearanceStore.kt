package info.proteo.cupcakelims.core.storage

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import info.proteo.cupcakelims.bench.data.BenchInputConfiguration
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.appearanceDataStore by preferencesDataStore(name = "cupcake_appearance")

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class AppearanceStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val GLOBAL_APPEARANCE = stringPreferencesKey("global_appearance")
        val USE_FIXED_STEP_TEXT_SIZE = booleanPreferencesKey("use_fixed_step_text_size")
        val STEP_TEXT_SIZE = intPreferencesKey("step_text_size")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val PROTOCOL_LINE_SPACING = stringPreferencesKey("protocol_line_spacing")
        val USE_ATKINSON_HYPERLEGIBLE = booleanPreferencesKey("use_atkinson_hyperlegible")
        val LARGER_TAP_TARGETS = booleanPreferencesKey("larger_tap_targets")
        val BENCH_INPUT_CONFIG_JSON = stringPreferencesKey("bench_input_config_json")
        val BENCH_FOCUS_MODE_ENABLED = booleanPreferencesKey("bench_focus_mode_enabled")
        fun overrideEnabled(instanceId: String) = booleanPreferencesKey("appearance_override_enabled_$instanceId")
        fun instanceAppearance(instanceId: String) = stringPreferencesKey("appearance_override_$instanceId")
    }

    val globalAppearance: Flow<String> =
        context.appearanceDataStore.data.map { it[Keys.GLOBAL_APPEARANCE] ?: "system" }

    suspend fun setGlobalAppearance(value: String) {
        context.appearanceDataStore.edit { it[Keys.GLOBAL_APPEARANCE] = value }
    }

    val useFixedStepTextSize: Flow<Boolean> =
        context.appearanceDataStore.data.map { it[Keys.USE_FIXED_STEP_TEXT_SIZE] ?: false }

    suspend fun setUseFixedStepTextSize(value: Boolean) {
        context.appearanceDataStore.edit { it[Keys.USE_FIXED_STEP_TEXT_SIZE] = value }
    }

    val stepTextSize: Flow<Int> =
        context.appearanceDataStore.data.map { it[Keys.STEP_TEXT_SIZE] ?: 16 }

    suspend fun setStepTextSize(value: Int) {
        context.appearanceDataStore.edit { it[Keys.STEP_TEXT_SIZE] = value }
    }

    fun instanceOverrideEnabled(instanceId: String): Flow<Boolean> =
        context.appearanceDataStore.data.map { it[Keys.overrideEnabled(instanceId)] ?: false }

    suspend fun setInstanceOverrideEnabled(instanceId: String, enabled: Boolean) {
        context.appearanceDataStore.edit { it[Keys.overrideEnabled(instanceId)] = enabled }
    }

    fun instanceAppearance(instanceId: String): Flow<String> =
        context.appearanceDataStore.data.map { it[Keys.instanceAppearance(instanceId)] ?: "system" }

    suspend fun setInstanceAppearance(instanceId: String, value: String) {
        context.appearanceDataStore.edit { it[Keys.instanceAppearance(instanceId)] = value }
    }

    val keepScreenOn: Flow<Boolean> =
        context.appearanceDataStore.data.map { it[Keys.KEEP_SCREEN_ON] ?: false }

    suspend fun setKeepScreenOn(value: Boolean) {
        context.appearanceDataStore.edit { it[Keys.KEEP_SCREEN_ON] = value }
    }

    val protocolLineSpacing: Flow<String> =
        context.appearanceDataStore.data.map { it[Keys.PROTOCOL_LINE_SPACING] ?: "normal" }

    suspend fun setProtocolLineSpacing(value: String) {
        context.appearanceDataStore.edit { it[Keys.PROTOCOL_LINE_SPACING] = value }
    }

    val useAtkinsonHyperlegible: Flow<Boolean> =
        context.appearanceDataStore.data.map { it[Keys.USE_ATKINSON_HYPERLEGIBLE] ?: false }

    suspend fun setUseAtkinsonHyperlegible(value: Boolean) {
        context.appearanceDataStore.edit { it[Keys.USE_ATKINSON_HYPERLEGIBLE] = value }
    }

    val largerTapTargets: Flow<Boolean> =
        context.appearanceDataStore.data.map { it[Keys.LARGER_TAP_TARGETS] ?: false }

    suspend fun setLargerTapTargets(value: Boolean) {
        context.appearanceDataStore.edit { it[Keys.LARGER_TAP_TARGETS] = value }
    }

    val benchInputConfig: Flow<BenchInputConfiguration> =
        context.appearanceDataStore.data.map { BenchInputConfiguration.decodeFromJson(it[Keys.BENCH_INPUT_CONFIG_JSON]) }

    suspend fun setBenchInputConfig(config: BenchInputConfiguration) {
        context.appearanceDataStore.edit { it[Keys.BENCH_INPUT_CONFIG_JSON] = config.encodeToJson() }
    }

    suspend fun resetBenchInputConfig() {
        context.appearanceDataStore.edit { it.remove(Keys.BENCH_INPUT_CONFIG_JSON) }
    }

    val benchFocusModeEnabled: Flow<Boolean> =
        context.appearanceDataStore.data.map { it[Keys.BENCH_FOCUS_MODE_ENABLED] ?: false }

    suspend fun setBenchFocusModeEnabled(value: Boolean) {
        context.appearanceDataStore.edit { it[Keys.BENCH_FOCUS_MODE_ENABLED] = value }
    }

    fun effectiveAppearance(activeContext: ActiveContext): Flow<String> {
        val instanceId = activeContext.instanceIdOrNull() ?: return globalAppearance
        return instanceOverrideEnabled(instanceId).flatMapLatest { overridden ->
            if (overridden) instanceAppearance(instanceId) else globalAppearance
        }
    }
}
