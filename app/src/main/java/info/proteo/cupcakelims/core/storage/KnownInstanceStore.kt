package info.proteo.cupcakelims.core.storage

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import info.proteo.cupcakelims.data.backup.RestoredNotebookSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.instanceDataStore by preferencesDataStore(name = "cupcake_known_instances")

@Singleton
class KnownInstanceStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json
) {
    private object Keys {
        val INSTANCES = stringPreferencesKey("known_instances")
        val ACTIVE_ID = stringPreferencesKey("active_instance_id")
        val ACTIVE_STANDALONE = booleanPreferencesKey("active_is_standalone")
        val RESTORED_NOTEBOOKS = stringPreferencesKey("restored_notebooks")
        val ACTIVE_RESTORED_ID = stringPreferencesKey("active_restored_id")
        fun lastVerifiedBackup(storageKey: String) = longPreferencesKey("last_verified_backup_$storageKey")
    }

    private fun Preferences.decodedInstances(): List<KnownInstance> =
        this[Keys.INSTANCES]?.let { raw ->
            runCatching { json.decodeFromString<List<KnownInstance>>(raw) }.getOrDefault(emptyList())
        } ?: emptyList()

    private fun Preferences.decodedRestoredNotebooks(): List<RestoredNotebookSummary> =
        this[Keys.RESTORED_NOTEBOOKS]?.let { raw ->
            runCatching { json.decodeFromString<List<RestoredNotebookSummary>>(raw) }.getOrDefault(emptyList())
        } ?: emptyList()

    val instances: Flow<List<KnownInstance>> =
        context.instanceDataStore.data.map { it.decodedInstances() }

    val restoredNotebooks: Flow<List<RestoredNotebookSummary>> =
        context.instanceDataStore.data.map { it.decodedRestoredNotebooks() }

    private val tutorialGeneration = MutableStateFlow<Int?>(null)

    private val persistedContext: Flow<ActiveContext> = context.instanceDataStore.data.map { prefs ->
        when {
            prefs[Keys.ACTIVE_STANDALONE] == true -> ActiveContext.Standalone
            prefs[Keys.ACTIVE_RESTORED_ID] != null ->
                prefs.decodedRestoredNotebooks().firstOrNull { it.id == prefs[Keys.ACTIVE_RESTORED_ID] }
                    ?.let { ActiveContext.Restored(it) } ?: ActiveContext.None
            prefs[Keys.ACTIVE_ID] != null ->
                prefs.decodedInstances().firstOrNull { it.id == prefs[Keys.ACTIVE_ID] }
                    ?.let { ActiveContext.Instance(it) } ?: ActiveContext.None
            else -> ActiveContext.None
        }
    }

    val activeContext: Flow<ActiveContext> = combine(persistedContext, tutorialGeneration) { persisted, generation ->
        if (generation != null) ActiveContext.Tutorial(generation) else persisted
    }

    fun setTutorialActive(active: Boolean) {
        tutorialGeneration.value = if (active) tutorialGeneration.value ?: 0 else null
    }

    fun reloadTutorial() {
        tutorialGeneration.value = tutorialGeneration.value?.plus(1)
    }

    fun isTutorialActive(): Boolean = tutorialGeneration.value != null

    suspend fun persistedContextSnapshot(): ActiveContext = persistedContext.first()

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

    suspend fun addOrUpdateRestored(notebook: RestoredNotebookSummary) {
        context.instanceDataStore.edit { prefs ->
            val updated = listOf(notebook) + prefs.decodedRestoredNotebooks().filterNot { it.id == notebook.id }
            prefs[Keys.RESTORED_NOTEBOOKS] = json.encodeToString(updated)
        }
    }

    suspend fun removeRestored(id: String) {
        context.instanceDataStore.edit { prefs ->
            prefs[Keys.RESTORED_NOTEBOOKS] = json.encodeToString(prefs.decodedRestoredNotebooks().filterNot { it.id == id })
            if (prefs[Keys.ACTIVE_RESTORED_ID] == id) {
                prefs.remove(Keys.ACTIVE_RESTORED_ID)
            }
        }
    }

    suspend fun setActiveInstance(id: String) {
        tutorialGeneration.value = null
        context.instanceDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_ID] = id
            prefs.remove(Keys.ACTIVE_STANDALONE)
            prefs.remove(Keys.ACTIVE_RESTORED_ID)
        }
    }

    suspend fun setActiveStandalone() {
        tutorialGeneration.value = null
        context.instanceDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_STANDALONE] = true
            prefs.remove(Keys.ACTIVE_ID)
            prefs.remove(Keys.ACTIVE_RESTORED_ID)
        }
    }

    suspend fun setActiveRestored(id: String) {
        tutorialGeneration.value = null
        context.instanceDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_RESTORED_ID] = id
            prefs.remove(Keys.ACTIVE_ID)
            prefs.remove(Keys.ACTIVE_STANDALONE)
        }
    }

    suspend fun clearActive() {
        tutorialGeneration.value = null
        context.instanceDataStore.edit { prefs ->
            prefs.remove(Keys.ACTIVE_ID)
            prefs.remove(Keys.ACTIVE_STANDALONE)
            prefs.remove(Keys.ACTIVE_RESTORED_ID)
        }
    }

    fun observeLastVerifiedBackup(storageKey: String): Flow<Long?> =
        context.instanceDataStore.data.map { it[Keys.lastVerifiedBackup(storageKey)] }

    suspend fun recordVerifiedBackup(storageKey: String, epochMillis: Long = System.currentTimeMillis()) {
        context.instanceDataStore.edit { prefs ->
            prefs[Keys.lastVerifiedBackup(storageKey)] = epochMillis
        }
    }
}
