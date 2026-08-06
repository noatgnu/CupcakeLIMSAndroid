package info.proteo.cupcakelims.data.sync

/** Kotlin equivalent of iOS's `SyncDependencyError.parentNotSynced` (doc 03). */
class SyncDependencyException(
    message: String = "Waiting for its parent to sync first"
) : Exception(message)
