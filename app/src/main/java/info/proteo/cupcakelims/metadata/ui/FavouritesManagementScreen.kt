package info.proteo.cupcakelims.metadata.ui

import info.proteo.cupcakelims.ui.restored.isEditableInContext
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.metadata.data.FavouriteMetadataOptionDto

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavouritesManagementScreen(
    onBack: () -> Unit,
    viewModel: FavouritesManagementViewModel = hiltViewModel()
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("My Favourites") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            if (viewModel.isLoading) {
                CircularProgressIndicator(modifier = Modifier.padding(bottom = 16.dp))
            }
            viewModel.errorMessage?.let { message ->
                Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 16.dp))
            }

            FavouriteGroup(
                title = "Personal (${viewModel.personalFavourites.size})",
                favourites = viewModel.personalFavourites,
                onDelete = viewModel::delete
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

            Row(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                Text(
                    "Lab Group (${viewModel.labGroupFavourites.size})",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).padding(top = 6.dp)
                )
                if (viewModel.labGroups.size > 1) {
                    var labGroupMenuOpen by remember { mutableStateOf(false) }
                    val selectedName = viewModel.labGroups.firstOrNull { it.serverId == viewModel.selectedLabGroupId }?.name
                        ?: "Choose a lab group"
                    Box {
                        TextButton(
                            onClick = { labGroupMenuOpen = true },
                            modifier = Modifier.semantics { contentDescription = "favouritesLabGroupFilter" }
                        ) {
                            Text(selectedName)
                        }
                        DropdownMenu(expanded = labGroupMenuOpen, onDismissRequest = { labGroupMenuOpen = false }) {
                            viewModel.labGroups.forEach { labGroup ->
                                DropdownMenuItem(
                                    text = { Text(labGroup.name) },
                                    onClick = { labGroupMenuOpen = false; viewModel.onLabGroupChange(labGroup.serverId) }
                                )
                            }
                        }
                    }
                }
            }
            if (viewModel.labGroups.isEmpty()) {
                Text("Not a member of any lab group.", color = MaterialTheme.colorScheme.secondary)
            } else {
                FavouriteGroup(
                    title = null,
                    favourites = viewModel.labGroupFavourites,
                    onDelete = viewModel::delete
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

            FavouriteGroup(
                title = "Global (${viewModel.globalFavourites.size})",
                favourites = viewModel.globalFavourites,
                onDelete = viewModel::delete
            )

            if (!viewModel.isLoading &&
                viewModel.personalFavourites.isEmpty() &&
                viewModel.labGroupFavourites.isEmpty() &&
                viewModel.globalFavourites.isEmpty()
            ) {
                Text("No favourites yet.", color = MaterialTheme.colorScheme.secondary)
            }
        }
        }
    }
}

@Composable
private fun FavouriteGroup(
    title: String?,
    favourites: List<FavouriteMetadataOptionDto>,
    onDelete: (FavouriteMetadataOptionDto) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        title?.let {
            Text(it, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
        }
        if (favourites.isEmpty()) {
            Text("None yet", color = MaterialTheme.colorScheme.secondary)
        } else {
            favourites.forEach { favourite ->
                ListItem(
                    headlineContent = { Text(favourite.displayValue ?: favourite.value ?: "") },
                    supportingContent = {
                        val subtitle = listOfNotNull(favourite.name, favourite.labGroupName).joinToString(" · ")
                        Text(subtitle)
                    },
                    trailingContent = {
                        if (isEditableInContext(favourite.id)) IconButton(
                            onClick = { onDelete(favourite) },
                            modifier = Modifier.semantics { contentDescription = "deleteFavourite_${favourite.id}" }
                        ) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Delete")
                        }
                    },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "favouriteRow_${favourite.id}" }
                )
                HorizontalDivider()
            }
        }
    }
}
