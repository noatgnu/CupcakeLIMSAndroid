package info.proteo.cupcakelims.tutorial.ui

import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.settings.ui.SectionHeader
import info.proteo.cupcakelims.settings.ui.SettingsRow
import info.proteo.cupcakelims.tutorial.data.TutorialDefinition
import info.proteo.cupcakelims.tutorial.data.TutorialEngine
import info.proteo.cupcakelims.tutorial.data.TutorialStatus
import info.proteo.cupcakelims.tutorial.data.TutorialTopicGroup
import info.proteo.cupcakelims.ui.search.ListSearchField
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class TutorialListViewModel @Inject constructor(
    private val tutorialEngine: TutorialEngine
) : ViewModel() {
    val uiState = tutorialEngine.uiState
    var isBusy by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    fun startTutorial(tutorialId: String, onStarted: () -> Unit) {
        if (isBusy) return
        isBusy = true
        errorMessage = null
        viewModelScope.launch {
            try {
                tutorialEngine.startOrResume(tutorialId)
                onStarted()
            } catch (error: Exception) {
                errorMessage = error.message ?: "Couldn't start tutorial."
            } finally {
                isBusy = false
            }
        }
    }

    fun resetTutorial() {
        if (isBusy) return
        isBusy = true
        errorMessage = null
        viewModelScope.launch {
            try {
                tutorialEngine.resetAll()
            } catch (error: Exception) {
                errorMessage = error.message ?: "Couldn't reset tutorial."
            } finally {
                isBusy = false
            }
        }
    }

    fun refreshCatalog() {
        tutorialEngine.refreshCatalog()
    }

    fun dismissError() {
        errorMessage = null
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TutorialListScreen(
    onBack: () -> Unit,
    onStartedTutorial: () -> Unit,
    viewModel: TutorialListViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    LaunchedEffect(Unit) {
        viewModel.refreshCatalog()
    }
    var showResetConfirm by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf<TutorialStatus?>(null) }
    val statusOf = { tutorial: TutorialDefinition ->
        when {
            uiState.isCompleted(tutorial.id) -> TutorialStatus.Completed
            uiState.savedStepIndex(tutorial.id) != null -> TutorialStatus.InProgress
            else -> TutorialStatus.NotStarted
        }
    }
    val visibleGroups = TutorialTopicGroup.grouping(
        uiState.tutorials.filter { tutorial ->
            tutorial.matchesSearch(searchQuery) && (statusFilter == null || statusOf(tutorial) == statusFilter)
        }
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Tutorials") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            item(key = "intro") {
                Text(
                    text = "Tutorials run in a separate practice notebook using sample data. Nothing you do in a tutorial affects your own notebooks or server.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
            item(key = "search") {
                ListSearchField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "Search tutorials",
                    testTag = "tutorialSearchField",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                )
            }
            item(key = "statusFilter") {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = statusFilter == null,
                        onClick = { statusFilter = null },
                        label = { Text("All") },
                        modifier = Modifier.testTag("tutorialStatusFilter_all")
                    )
                    TutorialStatus.entries.forEach { status ->
                        FilterChip(
                            selected = statusFilter == status,
                            onClick = { statusFilter = status },
                            label = { Text(status.label) },
                            modifier = Modifier.testTag("tutorialStatusFilter_${status.name}")
                        )
                    }
                }
            }
            if (visibleGroups.isEmpty()) {
                item(key = "noMatches") {
                    Text(
                        text = statusFilter?.let { "No ${it.label.lowercase()} tutorials match." }
                            ?: "No tutorials match your search.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(16.dp)
                            .testTag("tutorialNoMatches")
                    )
                }
            }
            visibleGroups.forEach { group ->
                item(key = "topic_${group.topic}") {
                    SectionHeader(group.topic)
                }
                items(group.tutorials, key = { it.id }) { tutorial ->
                    val status = statusOf(tutorial)
                    val isCompleted = status == TutorialStatus.Completed
                    val actionLabel = if (status == TutorialStatus.InProgress) "Resume" else "Start"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .testTag("tutorialRow_${tutorial.id}"),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(tutorial.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                tutorial.summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = status.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isCompleted) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.testTag("tutorialStatus_${tutorial.id}")
                                )
                                Text(
                                    text = "${tutorial.estimatedMinutes} min",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Button(
                            onClick = { viewModel.startTutorial(tutorial.id, onStartedTutorial) },
                            enabled = !viewModel.isBusy,
                            modifier = Modifier.testTag("tutorialStartButton_${tutorial.id}")
                        ) {
                            Text(actionLabel)
                        }
                    }
                    HorizontalDivider()
                }
            }
            item(key = "reset") {
                OutlinedButton(
                    onClick = { showResetConfirm = true },
                    enabled = !viewModel.isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .testTag("resetTutorialListButton")
                ) {
                    Text("Reset Tutorial", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Reset the tutorial?") },
            text = {
                Text("This deletes everything you changed in the tutorial notebook and clears tutorial progress. Your own data is not affected.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetConfirm = false
                        viewModel.resetTutorial()
                    },
                    modifier = Modifier.testTag("confirmResetTutorialListButton")
                ) {
                    Text("Reset", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    viewModel.errorMessage?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissError,
            title = { Text("Tutorial Error") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissError) {
                    Text("OK")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpSettingsScreen(
    onBack: () -> Unit,
    onOpenTutorials: () -> Unit,
    onOpenLicenses: () -> Unit = {}
) {
    val context = LocalContext.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Help") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            SectionHeader("Learning")
            SettingsRow(
                icon = Icons.Outlined.MenuBook,
                title = "Tutorial",
                modifier = Modifier.testTag("settingsTutorialButton"),
                onClick = onOpenTutorials
            )
            HorizontalDivider()
            SectionHeader("Documentation")
            SettingsRow(
                icon = Icons.Outlined.HelpOutline,
                title = "Online Manual",
                modifier = Modifier.testTag("onlineManualRow"),
                onClick = {
                    CustomTabsIntent.Builder().build().launchUrl(
                        context,
                        Uri.parse("https://noatgnu.github.io/cupcake-manual/cupcake-android/latest/index.html")
                    )
                }
            )
            HorizontalDivider()
            SectionHeader("Acknowledgements")
            SettingsRow(
                icon = Icons.Outlined.Description,
                title = "Open Source Licenses",
                modifier = Modifier.testTag("openSourceLicensesRow"),
                onClick = onOpenLicenses
            )
        }
    }
}
