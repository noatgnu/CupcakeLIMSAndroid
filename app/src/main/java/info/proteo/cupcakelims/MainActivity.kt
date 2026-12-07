package info.proteo.cupcakelims

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import dagger.hilt.android.AndroidEntryPoint
import info.proteo.cupcakelims.auth.data.OrcidRedirectDispatcher
import info.proteo.cupcakelims.navigation.AppDeepLinkDispatcher
import info.proteo.cupcakelims.navigation.CupcakeNavHost
import info.proteo.cupcakelims.ui.keyboard.SuppressInitialKeyboard
import info.proteo.cupcakelims.ui.theme.AppThemeViewModel
import info.proteo.cupcakelims.ui.theme.CupcakeLIMSTheme
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var orcidRedirectDispatcher: OrcidRedirectDispatcher

    @Inject
    lateinit var deepLinkDispatcher: AppDeepLinkDispatcher

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleOrcidRedirect(intent)
        setContent {
            val themeViewModel: AppThemeViewModel = hiltViewModel()
            val appearance by themeViewModel.appearance.collectAsState()
            val darkTheme = when (appearance) {
                "light" -> false
                "dark" -> true
                else -> isSystemInDarkTheme()
            }
            CupcakeLIMSTheme(darkTheme = darkTheme) {
                SuppressInitialKeyboard {
                    CupcakeNavHost()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOrcidRedirect(intent)
    }

    private fun handleOrcidRedirect(intent: Intent) {
        intent.data?.let { uri ->
            if (uri.scheme == "cupcake" && uri.host == "oauth-callback") {
                orcidRedirectDispatcher.handle(uri)
            } else {
                deepLinkDispatcher.handle(uri)
            }
        }
    }
}
