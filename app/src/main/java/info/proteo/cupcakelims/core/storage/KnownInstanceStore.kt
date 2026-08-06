package info.proteo.cupcakelims.core.storage

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.instanceDataStore by preferencesDataStore(name = "cupcake_known_instances")

/** Mirrors iOS's `KnownInstanceRegistry` — a UserDefaults-backed JSON array of known servers. */
@Singleton
class KnownInstanceStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json
) {
    private object Keys {
        val INSTANCES = stringPreferencesKey("known_instances")
        val ACTIVE_ID = stringPreferencesKey("active_instance_id")
        val ACTIVE_STANDALONE = booleanPreferencesKey("active_is_standalone")
    }

    private fun Preferences.decodedInstances(): List<KnownInstance> =
        this[Keys.INSTANCES]?.let { raw ->
            runCatching { json.decodeFromString<List<KnownInstance>>(raw) }.getOrDefault(emptyList())
        } ?: emptyList()

    val instances: Flow<List<KnownInstance>> =
        context.instanceDataStore.data.map { it.decodedInstances() }

    val activeContext: Flow<ActiveContext> = context.instanceDataStore.data.map { prefs ->
        when {
            prefs[Keys.ACTIVE_STANDALONE] == true -> ActiveContext.Standalone
            prefs[Keys.ACTIVE_ID] != null ->
                prefs.decodedInstances().firstOrNull { it.id == prefs[Keys.ACTIVE_ID] }
                    ?.let { ActiveContext.Instance(it) } ?: ActiveContext.None
            else -> ActiveContext.None
        }
    }

    suspend fun activeContextSnapshot(): ActiveContext = activeContext.first()

    suspend fun addOrUpdate(instance: KnownInstance) {
        context.instanceDataStore.edit { prefs ->
            val updated = prefs.decodedInstances().filterNot { it.id == instance.id } + instance
            prefs[Keys.INSTANCES] = json.encodeToString(updated)
        }
    }

    suspend fun remove(id: String) {
        context.instanceDataStore.edit { prefs ->
            prefs[Keys.INSTANCES] = json.encodeToString(prefs.decodedInstances().filterNot { it.id == id })
        }
    }

    suspend fun setActiveInstance(id: String) {
        context.instanceDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_ID] = id
            prefs.remove(Keys.ACTIVE_STANDALONE)
        }
    }

    suspend fun setActiveStandalone() {
        context.instanceDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_STANDALONE] = true
            prefs.remove(Keys.ACTIVE_ID)
        }
    }

    suspend fun clearActive() {
        context.instanceDataStore.edit { prefs ->
            prefs.remove(Keys.ACTIVE_ID)
            prefs.remove(Keys.ACTIVE_STANDALONE)
        }
    }
}
