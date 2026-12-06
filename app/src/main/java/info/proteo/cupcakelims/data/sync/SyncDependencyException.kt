package info.proteo.cupcakelims.data.sync

class SyncDependencyException(
    message: String = "Waiting for its parent to sync first"
) : Exception(message)
