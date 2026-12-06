package info.proteo.cupcakelims.vocabulary.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.ui.search.ListSearchField
import info.proteo.cupcakelims.vocabulary.data.VocabularyDto

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VocabularyBrowserScreen(
    onBack: () -> Unit,
    onOpenVocabulary: (String, String) -> Unit,
    viewModel: VocabularyBrowserViewModel = hiltViewModel()
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Vocabularies") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            ListSearchField(
                value = viewModel.searchText,
                onValueChange = viewModel::onSearchTextChange,
                placeholder = "Search vocabularies",
                testTag = "vocabularySearchField"
            )
            if (viewModel.isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            viewModel.errorMessage?.let { message ->
                Text(
                    message,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(16.dp)
                )
            }
            if (!viewModel.isLoading && viewModel.vocabularies.isEmpty()) {
                Text(
                    "No vocabularies found.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(viewModel.vocabularies, key = { it.key }) { vocabulary ->
                    VocabularyRow(vocabulary, onClick = { onOpenVocabulary(vocabulary.key, vocabulary.label) })
                }
            }
        }
    }
}

@Composable
private fun VocabularyRow(vocabulary: VocabularyDto, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(vocabulary.label) },
        supportingContent = {
            Row {
                Text(vocabulary.provider.replaceFirstChar { it.uppercase() })
                Text(" · ${vocabulary.termCount} terms")
                vocabulary.labGroupName?.let { Text(" · $it") }
            }
        },
        modifier = Modifier.clickable(onClick = onClick)
    )
}
