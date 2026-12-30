package info.proteo.cupcakelims.wear

import kotlinx.coroutines.flow.StateFlow

interface WatchSync {
    val isAvailable: Boolean
    val pinnedSessionIds: StateFlow<List<String>>
    fun isPinned(sessionClientId: String): Boolean
    fun togglePinned(sessionClientId: String)
    fun requestSnapshotPush(activeSessionClientId: String? = null, activeStepIndex: Int? = null)
}
