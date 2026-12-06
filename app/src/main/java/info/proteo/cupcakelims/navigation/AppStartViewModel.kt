package info.proteo.cupcakelims.navigation

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.ActiveContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class AppStartViewModel @Inject constructor(
    private val instanceRepository: InstanceRepository
) : ViewModel() {

    suspend fun resolveStartDestination(): Any = withContext(Dispatchers.Main.immediate) {
        when (val ctx = instanceRepository.activeContext.first()) {
            ActiveContext.Standalone -> HomeRoute
            is ActiveContext.Instance -> {
                val hasToken = instanceRepository.deviceTokenFor(ctx.instance.id) != null
                if (hasToken) HomeRoute else LoginRoute(ctx.instance.id)
            }
            ActiveContext.None -> InstanceListRoute
        }
    }
}
