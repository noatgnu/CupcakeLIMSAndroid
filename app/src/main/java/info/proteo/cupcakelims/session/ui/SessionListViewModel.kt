package info.proteo.cupcakelims.session.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.data.sync.SyncTrigger
import info.proteo.cupcakelims.session.data.SessionEntity
import info.proteo.cupcakelims.session.data.SessionRepository
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SessionListViewModel @Inject constructor(
    instanceRepository: InstanceRepository,
    sessionRepository: SessionRepository,
    protocolRepository: ProtocolRepository,
    private val syncTrigger: SyncTrigger
) : ViewModel() {

    private val activeContext = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), instanceRepository.currentContext())

    val sessions: StateFlow<List<SessionEntity>> = activeContext
        .flatMapLatest { ctx -> sessionRepository.observeSessions(ctx.instanceIdOrNull()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val protocolTitles: StateFlow<Map<String, List<String>>> = activeContext
        .flatMapLatest { ctx ->
            combine(sessions, protocolRepository.observeProtocols(ctx.instanceIdOrNull())) { sessions, protocols ->
                val byClientId = protocols.associateBy { it.clientId }
                val byServerId = protocols.filter { it.serverId != null }.associateBy { it.serverId }
                sessions.associate { session ->
                    val matched = session.protocolClientIds.mapNotNull(byClientId::get)
                        .ifEmpty { session.protocolServerIds.mapNotNull(byServerId::get) }
                    session.clientId to matched.map { if (it.missingSince != null) "${it.protocolTitle} · Missing" else it.protocolTitle }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val isSignedIn: StateFlow<Boolean> = activeContext
        .map { it is ActiveContext.Instance }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun syncNow() {
        syncTrigger.enqueue(pullAll = true)
    }
}
