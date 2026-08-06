package info.proteo.cupcakelims.core.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ForceOfflineController @Inject constructor() {
    private val _isForceOffline = MutableStateFlow(false)
    val isForceOffline: StateFlow<Boolean> = _isForceOffline.asStateFlow()

    fun setForceOffline(value: Boolean) {
        _isForceOffline.value = value
    }
}

class ForceOfflineInterceptor @Inject constructor(
    private val controller: ForceOfflineController
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        if (controller.isForceOffline.value) {
            throw IOException("Force offline enabled")
        }
        return chain.proceed(chain.request())
    }
}
