package info.proteo.cupcakelims

import android.app.PendingIntent
import android.content.Intent
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import dagger.hilt.android.AndroidEntryPoint
import info.proteo.cupcakelims.auth.data.OrcidRedirectDispatcher
import info.proteo.cupcakelims.navigation.AppDeepLinkDispatcher
import info.proteo.cupcakelims.navigation.CupcakeNavHost
import info.proteo.cupcakelims.storage.data.CupcakeNFCController
import info.proteo.cupcakelims.storage.data.CupcakeScanPayloadParser
import info.proteo.cupcakelims.storage.data.NfcWriteState
import info.proteo.cupcakelims.ui.keyboard.SuppressInitialKeyboard
import info.proteo.cupcakelims.ui.restored.LocalLocksServerRecords
import info.proteo.cupcakelims.ui.restored.RecordLockViewModel
import info.proteo.cupcakelims.ui.restored.locksServerRecords
import info.proteo.cupcakelims.ui.theme.AppThemeViewModel
import info.proteo.cupcakelims.ui.theme.CupcakeLIMSTheme
import javax.inject.Inject
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import android.view.Menu
import info.proteo.cupcakelims.session.ui.SessionShortcut
import info.proteo.cupcakelims.session.ui.ActivityKeyShortcuts
import android.view.KeyEvent

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var orcidRedirectDispatcher: OrcidRedirectDispatcher

    @Inject
    lateinit var deepLinkDispatcher: AppDeepLinkDispatcher

    @Inject
    lateinit var nfcController: CupcakeNFCController

    private var nfcAdapter: NfcAdapter? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        nfcAdapter = NfcAdapter.getDefaultAdapter(this)
        handleIncomingIntent(intent)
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
                    val recordLock: RecordLockViewModel = hiltViewModel()
                    val lockContext by recordLock.activeContext.collectAsState()
                    CompositionLocalProvider(LocalLocksServerRecords provides lockContext.locksServerRecords) {
                        CupcakeNavHost()
                    }
                }
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (ActivityKeyShortcuts.dispatch(event)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>?, menu: Menu?, deviceId: Int) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        data?.add(
            KeyboardShortcutGroup(
                "Session",
                SessionShortcut.entries.map { KeyboardShortcutInfo(it.label, it.keyCode, it.metaState) }
            )
        )
    }

    override fun onResume() {
        super.onResume()
        val adapter = nfcAdapter ?: return
        if (!adapter.isEnabled) return
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val nfcIntent = Intent(this, javaClass).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pendingIntent = PendingIntent.getActivity(this, 0, nfcIntent, flags)
        runCatching { adapter.enableForegroundDispatch(this, pendingIntent, null, null) }
    }

    override fun onPause() {
        super.onPause()
        runCatching { nfcAdapter?.disableForegroundDispatch(this) }
        if (nfcController.writeState.value is NfcWriteState.WaitingForTag) {
            nfcController.cancelWrite()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent) {
        if (nfcController.handleIntent(intent)) return
        intent.data?.let { uri ->
            if (uri.scheme == "cupcake" && uri.host == "oauth-callback") {
                orcidRedirectDispatcher.handle(uri)
            } else if (nfcController.activeBenchScanHandler != null) {
                val payload = CupcakeScanPayloadParser.parse(uri.toString())
                if (payload != null) {
                    nfcController.offerBenchModeInterruption(uri.toString(), payload)
                } else {
                    deepLinkDispatcher.handle(uri)
                }
            } else {
                deepLinkDispatcher.handle(uri)
            }
        }
    }
}
