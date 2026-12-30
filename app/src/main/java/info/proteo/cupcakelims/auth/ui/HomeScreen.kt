package info.proteo.cupcakelims.auth.ui

import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Assignment
import androidx.compose.material.icons.outlined.Biotech
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.Dataset
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.ListAlt
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.settings.ui.SectionHeader
import info.proteo.cupcakelims.settings.ui.SettingsRow
import info.proteo.cupcakelims.tutorial.ui.tutorialAnchor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    showWorkspaceShortcuts: Boolean = true,
    onSwitchInstance: () -> Unit,
    onSignedOut: () -> Unit,
    onOpenProtocols: () -> Unit,
    onOpenSessions: () -> Unit,
    onOpenJobs: () -> Unit,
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
    onOpenStorage: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenAccessibility: () -> Unit = {},
    onOpenBackupSettings: () -> Unit = {},
    onOpenTranscription: () -> Unit,
    onOpenHelp: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel()
) {
    val activeContext by viewModel.activeContext.collectAsState()
    val metadata by viewModel.metadata.collectAsState()
    val unreadNotifications by viewModel.unreadNotificationCount.collectAsState()
    val isForceOffline by viewModel.isForceOffline.collectAsState()

    val isInstance = activeContext is ActiveContext.Instance
    val isRestored = activeContext is ActiveContext.Restored
    val isTutorial = activeContext is ActiveContext.Tutorial
    val hasLabData = isInstance || isRestored || isTutorial

    val context = LocalContext.current

    Scaffold(
        topBar = { TopAppBar(title = { Text("Cupcake") }) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
        ) {
            when (val ctx = activeContext) {
                is ActiveContext.Instance -> {
                    ListItem(
                        headlineContent = { Text(metadata?.username ?: ctx.instance.label) },
                        supportingContent = {
                            Column {
                                metadata?.email?.let { Text(it) }
                                Text(ctx.instance.baseUrl, style = MaterialTheme.typography.bodySmall)
                            }
                        },
                        leadingContent = { Icon(Icons.Outlined.AccountCircle, contentDescription = null) }
                    )
                }
                is ActiveContext.Standalone -> {
                    ListItem(
                        headlineContent = { Text("Offline / Standalone") },
                        supportingContent = { Text("Not connected to a server.") },
                        leadingContent = { Icon(Icons.Outlined.CloudOff, contentDescription = null) }
                    )
                }
                is ActiveContext.Restored -> {
                    ListItem(
                        headlineContent = { Text(ctx.notebook.label) },
                        supportingContent = {
                            Column {
                                Text("Restored offline notebook (no server sync)")
                                ctx.notebook.sourceBaseUrl?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        },
                        leadingContent = { Icon(Icons.Outlined.Lock, contentDescription = null) }
                    )
                }
                is ActiveContext.Tutorial -> {
                    ListItem(
                        headlineContent = { Text("Tutorial Notebook") },
                        supportingContent = { Text("Offline tutorial notebook (no server sync)") },
                        leadingContent = { Icon(Icons.Outlined.MenuBook, contentDescription = null) }
                    )
                }
                ActiveContext.None -> {
                    ListItem(
                        headlineContent = { Text("No active instance") },
                        leadingContent = { Icon(Icons.Outlined.CloudOff, contentDescription = null) }
                    )
                }
            }

            val notificationCount = unreadNotifications
            if (isInstance && notificationCount != null) {
                SettingsRow(
                    Icons.Outlined.Notifications,
                    "Notifications",
                    subtitle = if (notificationCount > 0) "$notificationCount unread" else "No unread alerts",
                    modifier = Modifier.testTag("notificationsRow"),
                    onClick = onOpenNotifications
                )
            }

            HorizontalDivider()

            if (showWorkspaceShortcuts) {
                SectionHeader("Workspace")
                SettingsRow(Icons.Outlined.ListAlt, "Protocols", onClick = onOpenProtocols)
                SettingsRow(Icons.Outlined.Schedule, "Sessions", onClick = onOpenSessions)
                SettingsRow(Icons.Outlined.Assignment, "Jobs", onClick = onOpenJobs)
                if (hasLabData) {
                    SettingsRow(Icons.Outlined.Inventory2, "Storage", onClick = onOpenStorage)
                }
            }

            if (hasLabData) {
                SectionHeader("Lab")
                SettingsRow(
                    Icons.Outlined.Folder,
                    "Projects",
                    modifier = Modifier.tutorialAnchor("more.projects"),
                    onClick = onOpenProjects
                )
                SettingsRow(Icons.Outlined.Group, "Lab Groups", onClick = onOpenLabGroups)
                SettingsRow(
                    Icons.Outlined.Biotech,
                    "Instruments",
                    modifier = Modifier.tutorialAnchor("more.instruments"),
                    onClick = onOpenInstruments
                )
                SettingsRow(Icons.Outlined.Star, "My Favourites", onClick = onOpenFavouritesManagement)
            }

            SectionHeader("Settings")
            SettingsRow(Icons.Outlined.Lock, "Backup & Restore", onClick = onOpenBackupSettings)
            SettingsRow(Icons.Outlined.Contrast, "Appearance", onClick = onOpenAppearance)
            SettingsRow(Icons.Outlined.AccessibilityNew, "Accessibility", onClick = onOpenAccessibility)
            SettingsRow(Icons.Outlined.Biotech, "Ontology Browser", onClick = onOpenOntologyBrowser)
            SettingsRow(Icons.Outlined.Dataset, "Metadata", onClick = onOpenMetadataSettings)
            SettingsRow(Icons.Outlined.GraphicEq, "Transcription", onClick = onOpenTranscription)
            if (isInstance) {
                SettingsRow(Icons.Outlined.AccountCircle, "Account", onClick = onOpenAccountSettings)
                SettingsRow(Icons.Outlined.Key, "API Tokens", onClick = onOpenApiTokens)
                SettingsRow(Icons.Outlined.Link, "protocols.io", onClick = onOpenProtocolsIOAccount)
                SettingsRow(Icons.Outlined.MenuBook, "Vocabularies", onClick = onOpenVocabularyBrowser)
            }
            SettingsRow(Icons.Outlined.HelpOutline, "Help", onClick = onOpenHelp)

            if (isInstance) {
                SectionHeader("Connection")
                SettingsRow(Icons.Outlined.CloudSync, "Sync Issues", onClick = onOpenSyncIssues)
                SettingsRow(Icons.Outlined.Bolt, "Async Tasks", onClick = onOpenAsyncTasks)
                ListItem(
                    headlineContent = { Text("Force Offline") },
                    supportingContent = { Text("Queue changes instead of sending them.") },
                    leadingContent = { Icon(Icons.Outlined.CloudOff, contentDescription = null) },
                    trailingContent = {
                        Switch(checked = isForceOffline, onCheckedChange = viewModel::setForceOffline)
                    }
                )
            }

            HorizontalDivider(modifier = Modifier.padding(top = 12.dp))
            SettingsRow(Icons.Outlined.SwapHoriz, "Switch Notebook", onClick = onSwitchInstance)
            ListItem(
                headlineContent = {
                    Text(
                        if (isInstance) "Sign Out" else if (isRestored) "Leave Restored Notebook" else "Exit Offline Mode",
                        color = MaterialTheme.colorScheme.error
                    )
                },
                leadingContent = {
                    Icon(
                        Icons.Outlined.Logout,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.signOut(onSignedOut) }
            )
            Spacer(modifier = Modifier.padding(bottom = 24.dp))
        }
    }
}
