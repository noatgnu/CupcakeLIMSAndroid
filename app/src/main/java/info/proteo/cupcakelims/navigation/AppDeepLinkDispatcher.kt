package info.proteo.cupcakelims.navigation

import android.net.Uri
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.storage.data.CupcakeScanPayload
import info.proteo.cupcakelims.storage.data.CupcakeScanPayloadParser
import info.proteo.cupcakelims.storage.data.ReagentRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppDeepLinkDispatcher @Inject constructor() {
    private val _pending = MutableStateFlow<CupcakeScanPayload?>(null)
    val pending: StateFlow<CupcakeScanPayload?> = _pending.asStateFlow()

    fun handle(uri: Uri) {
        handleRaw(uri.toString())
    }

    fun handleRaw(raw: String) {
        val parsed = CupcakeScanPayloadParser.parse(raw) ?: return
        if (parsed is CupcakeScanPayload.StoredReagent ||
            parsed is CupcakeScanPayload.StorageObject ||
            parsed is CupcakeScanPayload.Instrument
        ) {
            _pending.value = parsed
        }
    }

    fun open(payload: CupcakeScanPayload) {
        _pending.value = payload
    }

    fun consume(): CupcakeScanPayload? {
        val value = _pending.value
        _pending.value = null
        return value
    }
}

@HiltViewModel
class DeepLinkResolverViewModel @Inject constructor(
    val dispatcher: AppDeepLinkDispatcher,
    private val instanceRepository: InstanceRepository,
    private val reagentRepository: ReagentRepository
) : ViewModel() {

    suspend fun resolveReagentClientId(serverId: Long): String? {
        val instanceId = instanceRepository.activeContext.first().instanceIdOrNull()
        return reagentRepository.fetchStoredReagentByServerId(instanceId, serverId)?.clientId
    }
}
