package info.proteo.cupcakelims.tutorial.data

import android.content.Context
import info.proteo.cupcakelims.data.backup.TutorialNotebook
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class TutorialProgress(
    val activeTutorialId: String? = null,
    val stepIndexByTutorial: Map<String, Int> = emptyMap(),
    val completedTutorialIds: List<String> = emptyList()
)

class TutorialProgressStore(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class SavedEntry(val version: Int, val stepId: String? = null, val completed: Boolean)

    @Serializable
    private data class SavedProgress(
        val activeTutorialId: String?,
        val entries: Map<String, SavedEntry>,
        val notebookFileName: String? = null
    )

    fun load(tutorials: List<TutorialDefinition>): TutorialProgress {
        if (tutorials.isEmpty()) return TutorialProgress()
        val prefs = context.getSharedPreferences(TutorialNotebook.PROGRESS_PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_PROGRESS, null) ?: return TutorialProgress()
        val current = runCatching { json.decodeFromString<SavedProgress>(raw) }.getOrNull()
        val saved = current ?: migrate(raw) ?: return TutorialProgress()
        val savedFileName = saved.notebookFileName ?: TutorialNotebook.DATABASE_FILE_NAME
        val selectedFileName = TutorialNotebook.selectedDatabaseName(context)
        val steps = mutableMapOf<String, Int>()
        val completed = mutableListOf<String>()
        for (tutorial in tutorials) {
            val entry = saved.entries[tutorial.id] ?: continue
            if (entry.version != tutorial.version) continue
            if (entry.completed) {
                completed.add(tutorial.id)
            } else if (savedFileName == selectedFileName) {
                val index = tutorial.steps.indexOfFirst { it.id == entry.stepId }
                if (index >= 0) steps[tutorial.id] = index
            }
        }
        val progress = TutorialProgress(
            activeTutorialId = saved.activeTutorialId?.takeIf { it in steps || it in completed },
            stepIndexByTutorial = steps,
            completedTutorialIds = completed
        )
        if (current == null || saved.entries.size != steps.size + completed.size) save(progress, tutorials)
        return progress
    }

    private fun migrate(raw: String): SavedProgress? {
        val legacy = runCatching { json.decodeFromString<TutorialProgress>(raw) }.getOrNull() ?: return null
        val order = context.assets.open("tutorial/tutorials/legacy-progress-v1.json")
            .bufferedReader().use { json.decodeFromString<Map<String, List<String>>>(it.readText()) }
        val entries = buildMap {
            for ((id, index) in legacy.stepIndexByTutorial) {
                val stepId = order[id]?.getOrNull(index) ?: continue
                put(id, SavedEntry(version = 1, stepId = stepId, completed = false))
            }
            for (id in legacy.completedTutorialIds) {
                if (id in order) put(id, SavedEntry(version = 1, completed = true))
            }
        }
        return SavedProgress(legacy.activeTutorialId, entries)
    }

    fun save(progress: TutorialProgress, tutorials: List<TutorialDefinition>) {
        val entries = buildMap {
            for (tutorial in tutorials) {
                if (tutorial.id in progress.completedTutorialIds) {
                    put(tutorial.id, SavedEntry(version = tutorial.version, completed = true))
                } else {
                    val index = progress.stepIndexByTutorial[tutorial.id] ?: continue
                    val step = tutorial.steps.getOrNull(index) ?: continue
                    put(tutorial.id, SavedEntry(version = tutorial.version, stepId = step.id, completed = false))
                }
            }
        }
        val prefs = context.getSharedPreferences(TutorialNotebook.PROGRESS_PREFS_NAME, Context.MODE_PRIVATE)
        val saved = SavedProgress(progress.activeTutorialId, entries, TutorialNotebook.selectedDatabaseName(context))
        prefs.edit().putString(KEY_PROGRESS, json.encodeToString(saved)).apply()
    }

    fun clear() {
        TutorialNotebook.clearProgress(context)
    }

    companion object {
        private const val KEY_PROGRESS = "progress_v1"
    }
}
