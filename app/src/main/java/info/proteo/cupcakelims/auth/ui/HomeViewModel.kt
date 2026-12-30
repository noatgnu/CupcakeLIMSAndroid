package info.proteo.cupcakelims.auth.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.AuthRepository
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.network.ForceOfflineController
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.db.InstanceMetadataEntity
import info.proteo.cupcakelims.data.sync.SyncTrigger
import info.proteo.cupcakelims.notification.data.SystemNotificationRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val instanceRepository: InstanceRepository,
    private val authRepository: AuthRepository,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val forceOfflineController: ForceOfflineController,
    private val syncTrigger: SyncTrigger,
    private val systemNotificationRepository: SystemNotificationRepository
) : ViewModel() {

    val activeContext: StateFlow<ActiveContext> = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), instanceRepository.currentContext())

    init {
        viewModelScope.launch {
            activeContext.collect { ctx ->
                if (ctx is ActiveContext.Instance) syncTrigger.enqueue(pullAll = true)
                refreshNotifications()
            }
        }
    }

    val metadata: StateFlow<InstanceMetadataEntity?> = activeContext
        .flatMapLatest { ctx ->
            databaseProvider.databaseFor(ctx.instanceIdOrNull()).instanceMetadataDao().observe()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val isForceOffline: StateFlow<Boolean> = forceOfflineController.isForceOffline

    val unreadNotificationCount: StateFlow<Int?> = systemNotificationRepository.unreadCount

    fun refreshNotifications() {
        viewModelScope.launch {
            val ctx = activeContext.value
            if (ctx is ActiveContext.Instance) {
                systemNotificationRepository.refreshUnreadCount(ctx.instanceIdOrNull())
            } else {
                systemNotificationRepository.clear()
            }
        }
    }

    fun setForceOffline(value: Boolean) {
        if (activeContext.value is ActiveContext.Tutorial) return
        forceOfflineController.setForceOffline(value)
        viewModelScope.launch {
            val dao = databaseProvider.databaseFor(activeContext.value.instanceIdOrNull()).instanceMetadataDao()
            dao.get()?.let { dao.upsert(it.copy(isForceOffline = value)) }
            if (!value) syncTrigger.enqueue(pullAll = false)
        }
    }

    fun exitTutorial() {
        viewModelScope.launch {
            instanceRepository.exitTutorial()
        }
    }

    fun resetTutorial() {
        viewModelScope.launch {
            instanceRepository.resetTutorial()
        }
    }

    fun signOut(onDone: () -> Unit) {
        viewModelScope.launch {
            if (activeContext.value is ActiveContext.Instance) {
                authRepository.signOut(activeContext.value.instanceIdOrNull())
            } else {
                instanceRepository.leaveActiveContext()
            }
            onDone()
        }
    }
}
