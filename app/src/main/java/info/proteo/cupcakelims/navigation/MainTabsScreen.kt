package info.proteo.cupcakelims.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assignment
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.ListAlt
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.collectAsState
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.auth.ui.HomeScreen
import info.proteo.cupcakelims.auth.ui.HomeViewModel
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.job.ui.JobsTwoPane
import info.proteo.cupcakelims.ui.keyboard.LocalKeyboardSuppression
import info.proteo.cupcakelims.protocol.ui.ProtocolsTwoPane
import info.proteo.cupcakelims.session.ui.SessionsTwoPane
import info.proteo.cupcakelims.storage.ui.StorageTwoPane
import info.proteo.cupcakelims.tutorial.ui.tutorialAnchor

private enum class MainTab(val label: String, val icon: ImageVector, val tutorialAnchorId: String) {
    PROTOCOLS("Protocols", Icons.Outlined.ListAlt, "tab.protocols"),
    SESSIONS("Sessions", Icons.Outlined.Schedule, "tab.sessions"),
    JOBS("Jobs", Icons.Outlined.Assignment, "tab.jobs"),
    STORAGE("Storage", Icons.Outlined.Inventory2, "tab.storage"),
    MORE("More", Icons.Outlined.MoreHoriz, "tab.more")
}

@Composable
fun MainTabsScreen(
    onSwitchInstance: () -> Unit,
    onSignedOut: () -> Unit,
    onCreateProtocol: () -> Unit,
    onImportProtocol: () -> Unit,
    onBrowseProtocolsIO: () -> Unit,
    onOpenSection: (String) -> Unit,
    onEditProtocol: (String) -> Unit,
    onManageProtocolAccess: (Long) -> Unit,
    onOpenSession: (String) -> Unit,
    onCreateSession: () -> Unit,
    onEditSession: (String) -> Unit,
    onOpenSessionFolders: (String) -> Unit,
    onOpenBenchMode: (String) -> Unit = {},
    onManageSessionAccess: (Long) -> Unit,
    onExportSessionToProtocolsIO: (Long) -> Unit,
    onCreateJob: () -> Unit,
    onOpenMetadataEditor: (String) -> Unit = {},
    onOpenLocalSdrf: () -> Unit = {},
    onOpenMetadataTables: () -> Unit = {},
    onOpenPendingLocalSdrfEditor: (String) -> Unit = {},
    onOpenStorageLocation: (Long) -> Unit,
    onCreateStorageLocation: (Long?) -> Unit,
    onEditStorageLocation: (Long?, Long) -> Unit,
    onOpenReagent: (String) -> Unit,
    onCreateReagent: (Long, String?) -> Unit,
    onOpenInstrument: (Long) -> Unit = {},
    onOpenProjects: () -> Unit,
    onOpenSyncIssues: () -> Unit,
    onOpenAsyncTasks: () -> Unit,
    onOpenOntologyBrowser: () -> Unit,
    onOpenVocabularyBrowser: () -> Unit,
    onOpenMetadataSettings: () -> Unit,
    onOpenFavouritesManagement: () -> Unit,
    onOpenLabGroups: () -> Unit,
    onOpenInstruments: () -> Unit,
    onOpenAccountSettings: () -> Unit,
    onOpenApiTokens: () -> Unit,
    onOpenProtocolsIOAccount: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenAccessibility: () -> Unit = {},
    onOpenBackupSettings: () -> Unit,
    onOpenTranscription: () -> Unit,
    onOpenHelp: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    referenceDataProgress: @Composable () -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val activeContext by viewModel.activeContext.collectAsState()
    val unreadNotifications by viewModel.unreadNotificationCount.collectAsState()
    val hasStorageTab = activeContext is ActiveContext.Instance || activeContext is ActiveContext.Restored || activeContext is ActiveContext.Tutorial
    var selectedTab by rememberSaveable { mutableStateOf(MainTab.PROTOCOLS) }
    val tabs = MainTab.entries.filter { it != MainTab.STORAGE || hasStorageTab }
    if (selectedTab !in tabs) selectedTab = MainTab.PROTOCOLS

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val keyboardSuppression = LocalKeyboardSuppression.current
    var previousTab by remember { mutableStateOf(selectedTab) }
    LaunchedEffect(selectedTab) {
        if (selectedTab == MainTab.MORE) viewModel.refreshNotifications()
        if (selectedTab != previousTab) {
            previousTab = selectedTab
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            keyboardSuppression.suppressUntilNextTouch()
        }
    }

    NavigationSuiteScaffold(
        modifier = Modifier.imePadding(),
        navigationSuiteItems = {
            tabs.forEach { tab ->
                item(
                    selected = selectedTab == tab,
                    onClick = { selectedTab = tab },
                    icon = {
                        val count = unreadNotifications ?: 0
                        if (tab == MainTab.MORE && count > 0) {
                            BadgedBox(badge = { Badge { Text(if (count > 99) "99+" else "$count") } }) {
                                Icon(tab.icon, contentDescription = "$count unread notifications")
                            }
                        } else {
                            Icon(tab.icon, contentDescription = null)
                        }
                    },
                    label = { Text(tab.label) },
                    modifier = Modifier.tutorialAnchor(tab.tutorialAnchorId)
                )
            }
        }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            val restoredContext = activeContext as? ActiveContext.Restored
            if (restoredContext != null) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = buildString {
                                append("Restored Offline: ${restoredContext.notebook.label}")
                                if (restoredContext.notebook.pausedOperationCount > 0) {
                                    append(" (${restoredContext.notebook.pausedOperationCount} paused)")
                                }
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onOpenBackupSettings) {
                            Text("Details")
                        }
                    }
                }
            }
            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                when (selectedTab) {
                    MainTab.PROTOCOLS -> ProtocolsTwoPane(
                        onBack = null,
                        onCreateProtocol = onCreateProtocol,
                        onImportProtocol = onImportProtocol,
                        onBrowseProtocolsIO = onBrowseProtocolsIO,
                        onOpenSection = onOpenSection,
                        onEditProtocol = onEditProtocol,
                        onManageAccess = onManageProtocolAccess,
                        onOpenSession = onOpenSession
                    )
                    MainTab.SESSIONS -> SessionsTwoPane(
                        onBack = null,
                        onCreateSession = onCreateSession,
                        onEditSession = onEditSession,
                        onOpenFolders = onOpenSessionFolders,
                        onOpenBenchMode = onOpenBenchMode,
                        onManageAccess = onManageSessionAccess,
                        onExportToProtocolsIO = onExportSessionToProtocolsIO
                    )
                    MainTab.JOBS -> JobsTwoPane(
                        onBack = null,
                        onCreateJob = onCreateJob,
                        onOpenMetadataEditor = onOpenMetadataEditor,
                        onOpenLocalSdrf = onOpenLocalSdrf,
                        onOpenMetadataTables = onOpenMetadataTables,
                        onOpenPendingLocalSdrfEditor = onOpenPendingLocalSdrfEditor
                    )
                    MainTab.STORAGE -> StorageTwoPane(
                        onBack = null,
                        onCreateLocation = onCreateStorageLocation,
                        onEditLocation = onEditStorageLocation,
                        onCreateReagent = onCreateReagent,
                        onOpenInstrument = onOpenInstrument
                    )
                    MainTab.MORE -> HomeScreen(
                        showWorkspaceShortcuts = false,
                        onSwitchInstance = onSwitchInstance,
                        onSignedOut = onSignedOut,
                        onOpenProtocols = {},
                        onOpenSessions = {},
                        onOpenJobs = {},
                        onOpenProjects = onOpenProjects,
                        onOpenSyncIssues = onOpenSyncIssues,
                        onOpenAsyncTasks = onOpenAsyncTasks,
                        onOpenOntologyBrowser = onOpenOntologyBrowser,
                        onOpenVocabularyBrowser = onOpenVocabularyBrowser,
                        onOpenMetadataSettings = onOpenMetadataSettings,
                        onOpenFavouritesManagement = onOpenFavouritesManagement,
                        onOpenLabGroups = onOpenLabGroups,
                        onOpenInstruments = onOpenInstruments,
                        onOpenAccountSettings = onOpenAccountSettings,
                        onOpenApiTokens = onOpenApiTokens,
                        onOpenProtocolsIOAccount = onOpenProtocolsIOAccount,
                        onOpenStorage = {},
                        onOpenAppearance = onOpenAppearance,
                        onOpenAccessibility = onOpenAccessibility,
                        onOpenBackupSettings = onOpenBackupSettings,
                        onOpenTranscription = onOpenTranscription,
                        onOpenHelp = onOpenHelp,
                        onOpenNotifications = onOpenNotifications
                    )
                }
            }
            referenceDataProgress()
        }
    }
}
