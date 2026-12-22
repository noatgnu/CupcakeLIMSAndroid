package info.proteo.cupcakelims

import android.app.PendingIntent
import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import info.proteo.cupcakelims.ui.theme.LocalBenchInputConfig
import info.proteo.cupcakelims.ui.theme.LocalReadingComfort
import info.proteo.cupcakelims.ui.theme.ProtocolLineSpacing
import info.proteo.cupcakelims.ui.theme.ReadingComfortConfig
import info.proteo.cupcakelims.ui.theme.areSystemAnimatorsEnabled
import info.proteo.cupcakelims.ui.theme.isSystemHighContrastEnabled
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
    private var systemHighContrast by mutableStateOf(false)
    private var systemAnimatorsEnabled by mutableStateOf(true)
    private var accessibilitySettingsObserver: ContentObserver? = null
    private var contrastChangeListener: Any? = null

    private fun refreshSystemAccessibilityState() {
        systemHighContrast = isSystemHighContrastEnabled(this)
        systemAnimatorsEnabled = areSystemAnimatorsEnabled(this)
    }

    private fun registerAccessibilityObservers() {
        refreshSystemAccessibilityState()
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                refreshSystemAccessibilityState()
            }
        }
        accessibilitySettingsObserver = observer
        runCatching {
            contentResolver.registerContentObserver(
                Settings.Secure.getUriFor("high_text_contrast_enabled"),
                false,
                observer
            )
        }
        runCatching {
            contentResolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
                false,
                observer
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val uiMode = getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
            val listener = UiModeManager.ContrastChangeListener {
                refreshSystemAccessibilityState()
            }
            contrastChangeListener = listener
            runCatching {
                uiMode?.addContrastChangeListener(mainExecutor, listener)
            }
        }
    }

    private fun unregisterAccessibilityObservers() {
        accessibilitySettingsObserver?.let { observer ->
            runCatching { contentResolver.unregisterContentObserver(observer) }
        }
        accessibilitySettingsObserver = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val uiMode = getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
            val listener = contrastChangeListener as? UiModeManager.ContrastChangeListener
            if (listener != null) {
                runCatching { uiMode?.removeContrastChangeListener(listener) }
            }
        }
        contrastChangeListener = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        nfcAdapter = NfcAdapter.getDefaultAdapter(this)
        registerAccessibilityObservers()
        handleIncomingIntent(intent)
        setContent {
            val themeViewModel: AppThemeViewModel = hiltViewModel()
            val appearance by themeViewModel.appearance.collectAsState()
            val protocolLineSpacingRaw by themeViewModel.protocolLineSpacing.collectAsState()
            val useAtkinsonHyperlegible by themeViewModel.useAtkinsonHyperlegible.collectAsState()
            val useFixedStepTextSize by themeViewModel.useFixedStepTextSize.collectAsState()
            val stepTextSize by themeViewModel.stepTextSize.collectAsState()
            val largerTapTargets by themeViewModel.largerTapTargets.collectAsState()
            val benchInputConfig by themeViewModel.benchInputConfig.collectAsState()
            val highContrast = systemHighContrast
            val animatorsEnabled = systemAnimatorsEnabled
            val readingComfort = ReadingComfortConfig(
                lineSpacing = ProtocolLineSpacing.fromKey(protocolLineSpacingRaw),
                useAtkinsonHyperlegible = useAtkinsonHyperlegible,
                useFixedStepTextSize = useFixedStepTextSize,
                fixedStepTextSizeSp = stepTextSize,
                isHighContrast = highContrast,
                animatorsEnabled = animatorsEnabled,
                largerTapTargets = largerTapTargets
            )
            val darkTheme = when (appearance) {
                "light" -> false
                "dark" -> true
                else -> isSystemInDarkTheme()
            }
            CupcakeLIMSTheme(darkTheme = darkTheme, highContrast = highContrast) {
                SuppressInitialKeyboard {
                    val recordLock: RecordLockViewModel = hiltViewModel()
                    val lockContext by recordLock.activeContext.collectAsState()
                    CompositionLocalProvider(
                        LocalLocksServerRecords provides lockContext.locksServerRecords,
                        LocalReadingComfort provides readingComfort,
                        LocalBenchInputConfig provides benchInputConfig
                    ) {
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
        refreshSystemAccessibilityState()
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

    override fun onDestroy() {
        unregisterAccessibilityObservers()
        super.onDestroy()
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
