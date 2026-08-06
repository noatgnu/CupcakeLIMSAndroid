package info.proteo.cupcakelims.core.storage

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
}

fun ActiveContext.instanceIdOrNull(): String? = (this as? ActiveContext.Instance)?.instance?.id
