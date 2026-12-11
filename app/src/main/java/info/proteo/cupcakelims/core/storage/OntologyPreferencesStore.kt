package info.proteo.cupcakelims.core.storage

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import info.proteo.cupcakelims.ontology.data.OntologyMatchType
import info.proteo.cupcakelims.ontology.data.OntologyRegistry
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.ontologyDataStore by preferencesDataStore(name = "cupcake_ontology")

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class OntologyPreferencesStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val PRELOAD_PROMPT_ANSWERED = booleanPreferencesKey("preload_prompt_answered")
        val ENABLED_ONLINE = stringSetPreferencesKey("enabled_online")
        val MATCH_TYPE = stringPreferencesKey("match_type")
        val DEFAULT_SDRF_SCHEMA = stringPreferencesKey("default_sdrf_schema")
        fun schemaOverrideEnabled(instanceId: String) = booleanPreferencesKey("schema_override_enabled_$instanceId")
        fun instanceSchema(instanceId: String) = stringPreferencesKey("schema_override_$instanceId")
    }

    val preloadPromptAnswered: Flow<Boolean> =
        context.ontologyDataStore.data.map { it[Keys.PRELOAD_PROMPT_ANSWERED] ?: false }

    suspend fun markPreloadPromptAnswered() {
        context.ontologyDataStore.edit { it[Keys.PRELOAD_PROMPT_ANSWERED] = true }
    }

    val defaultSdrfSchema: Flow<String> =
        context.ontologyDataStore.data.map { it[Keys.DEFAULT_SDRF_SCHEMA] ?: "" }

    suspend fun setDefaultSdrfSchema(name: String) {
        context.ontologyDataStore.edit { it[Keys.DEFAULT_SDRF_SCHEMA] = name }
    }

    fun instanceOverrideEnabled(instanceId: String): Flow<Boolean> =
        context.ontologyDataStore.data.map { it[Keys.schemaOverrideEnabled(instanceId)] ?: false }

    suspend fun setInstanceOverrideEnabled(instanceId: String, enabled: Boolean) {
        context.ontologyDataStore.edit { it[Keys.schemaOverrideEnabled(instanceId)] = enabled }
    }

    fun instanceSdrfSchema(instanceId: String): Flow<String> =
        context.ontologyDataStore.data.map { it[Keys.instanceSchema(instanceId)] ?: "" }

    suspend fun setInstanceSdrfSchema(instanceId: String, name: String) {
        context.ontologyDataStore.edit { it[Keys.instanceSchema(instanceId)] = name }
    }

    fun effectiveSdrfSchema(activeContext: ActiveContext): Flow<String> {
        val instanceId = activeContext.instanceIdOrNull() ?: return defaultSdrfSchema
        return instanceOverrideEnabled(instanceId).flatMapLatest { overridden ->
            if (overridden) instanceSdrfSchema(instanceId) else defaultSdrfSchema
        }
    }

    val enabledTypeKeys: Flow<Set<String>> = context.ontologyDataStore.data.map { prefs ->
        prefs[Keys.ENABLED_ONLINE] ?: OntologyRegistry.defaultEnabled
    }

    suspend fun setEnabledTypeKeys(keys: Set<String>) {
        context.ontologyDataStore.edit { it[Keys.ENABLED_ONLINE] = keys }
    }

    val matchType: Flow<OntologyMatchType> = context.ontologyDataStore.data.map { prefs ->
        val stored = prefs[Keys.MATCH_TYPE]
        OntologyMatchType.entries.firstOrNull { it.wireValue == stored } ?: OntologyMatchType.CONTAINS
    }

    suspend fun setMatchType(matchType: OntologyMatchType) {
        context.ontologyDataStore.edit { it[Keys.MATCH_TYPE] = matchType.wireValue }
    }
}
