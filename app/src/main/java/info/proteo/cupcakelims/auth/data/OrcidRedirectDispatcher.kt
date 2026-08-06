package info.proteo.cupcakelims.auth.data

import android.net.Uri
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

sealed class OrcidRedirectResult {
    data class Success(val authCode: String) : OrcidRedirectResult()
    data class Failure(val message: String) : OrcidRedirectResult()
}

/**
 * `MainActivity` emits into this from the `cupcake://oauth-callback` intent
 * (`onCreate`/`onNewIntent`); `LoginViewModel` collects it. Decouples the
 * Activity-level deep-link handling from whichever screen is listening.
 */
@Singleton
class OrcidRedirectDispatcher @Inject constructor() {
    private val _events = MutableSharedFlow<OrcidRedirectResult>(extraBufferCapacity = 1)
    val events: SharedFlow<OrcidRedirectResult> = _events.asSharedFlow()

    fun handle(uri: Uri) {
        val authCode = uri.getQueryParameter("auth_code")
        val error = uri.getQueryParameter("error")
        when {
            authCode != null -> _events.tryEmit(OrcidRedirectResult.Success(authCode))
            error != null -> _events.tryEmit(OrcidRedirectResult.Failure(error))
        }
    }
}
