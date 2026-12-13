package info.proteo.cupcakelims.core.storage

import info.proteo.cupcakelims.data.backup.RestoredNotebookSummary
import kotlinx.serialization.Serializable

@Serializable
data class KnownInstance(
    val id: String,
    val label: String,
    val baseUrl: String,
    val lastUsername: String? = null,
    val lastSignedInAtEpochMillis: Long? = null
)

sealed class ActiveContext {
    data object None : ActiveContext()
    data object Standalone : ActiveContext()
    data class Instance(val instance: KnownInstance) : ActiveContext()
    data class Restored(val notebook: RestoredNotebookSummary) : ActiveContext()
}

fun ActiveContext.instanceIdOrNull(): String? = when (this) {
    is ActiveContext.Instance -> instance.id
    is ActiveContext.Restored -> notebook.storageKey
    ActiveContext.None, ActiveContext.Standalone -> null
}

fun ActiveContext.isRestored(): Boolean = this is ActiveContext.Restored
