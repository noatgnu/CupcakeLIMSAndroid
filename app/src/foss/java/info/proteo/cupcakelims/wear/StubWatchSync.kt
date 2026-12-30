package info.proteo.cupcakelims.wear

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StubWatchSync @Inject constructor() : WatchSync {
    override val isAvailable: Boolean = false

    private val _pinnedSessionIds = MutableStateFlow<List<String>>(emptyList())
    override val pinnedSessionIds: StateFlow<List<String>> = _pinnedSessionIds.asStateFlow()

    override fun isPinned(sessionClientId: String): Boolean = false

    override fun togglePinned(sessionClientId: String) {}

    override fun requestSnapshotPush(activeSessionClientId: String?, activeStepIndex: Int?) {}
}
