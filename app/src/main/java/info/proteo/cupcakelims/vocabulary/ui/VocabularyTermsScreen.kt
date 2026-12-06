package info.proteo.cupcakelims.vocabulary.ui

import androidx.compose.foundation.layout.Column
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
import info.proteo.cupcakelims.vocabulary.data.VocabularyTermDto

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VocabularyTermsScreen(
    vocabularyKey: String,
    vocabularyLabel: String,
    onBack: () -> Unit,
    viewModel: VocabularyTermsViewModel = hiltViewModel<VocabularyTermsViewModel, VocabularyTermsViewModel.Factory>(
        key = vocabularyKey,
        creationCallback = { factory -> factory.create(vocabularyKey) }
    )
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(vocabularyLabel) },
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
                placeholder = "Search terms",
                testTag = "vocabularyTermSearchField"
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
            if (!viewModel.isLoading && viewModel.terms.isEmpty()) {
                Text(
                    "No terms found.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(viewModel.terms, key = { it.id }) { term ->
                    TermRow(term)
                }
            }
        }
    }
}

@Composable
private fun TermRow(term: VocabularyTermDto) {
    ListItem(
        headlineContent = { Text(term.name) },
        supportingContent = {
            if (term.description.isNotBlank() || term.synonyms.isNotEmpty()) {
                Column {
                    if (term.description.isNotBlank()) Text(term.description)
                    if (term.synonyms.isNotEmpty()) {
                        Text(
                            term.synonyms.joinToString(", "),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    )
}
