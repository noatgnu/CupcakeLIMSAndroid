package info.proteo.cupcakelims.core.storage

import info.proteo.cupcakelims.data.backup.RestoredNotebookSummary
import info.proteo.cupcakelims.data.backup.TutorialNotebook
import kotlinx.serialization.Serializable

@Serializable
data class KnownInstance(
    val id: String,
    val label: String,
    val baseUrl: String,
    val lastUsername: String? = null,
    val lastSignedInAtEpochMillis: Long? = null,
    val userId: Long? = null
)

fun KnownInstance.belongsTo(userId: Long, usernames: Collection<String>): Boolean {
    this.userId?.let { return it == userId }
    val last = lastUsername ?: return true
    return usernames.any { it.equals(last, ignoreCase = true) }
}

fun List<KnownInstance>.accountFor(
    baseUrl: String,
    userId: Long,
    usernames: Collection<String>,
    preferredId: String?
): KnownInstance? {
    val sameServer = filter { it.baseUrl == baseUrl }
    return sameServer.firstOrNull { it.id == preferredId && it.belongsTo(userId, usernames) }
        ?: sameServer.firstOrNull { it.userId == userId }
        ?: sameServer.firstOrNull { it.userId == null && it.belongsTo(userId, usernames) }
}

sealed class ActiveContext {
    data object None : ActiveContext()
    data object Standalone : ActiveContext()
    data class Instance(val instance: KnownInstance) : ActiveContext()
    data class Restored(val notebook: RestoredNotebookSummary) : ActiveContext()
    data class Tutorial(val generation: Int = 0) : ActiveContext()
}

fun ActiveContext.instanceIdOrNull(): String? = when (this) {
    is ActiveContext.Instance -> instance.id
    is ActiveContext.Restored -> notebook.storageKey
    is ActiveContext.Tutorial -> TutorialNotebook.STORAGE_KEY
    ActiveContext.None, ActiveContext.Standalone -> null
}

fun ActiveContext.isRestored(): Boolean = this is ActiveContext.Restored

fun ActiveContext.isTutorial(): Boolean = this is ActiveContext.Tutorial
