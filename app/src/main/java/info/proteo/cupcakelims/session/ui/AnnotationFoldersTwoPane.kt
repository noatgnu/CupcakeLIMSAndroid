package info.proteo.cupcakelims.session.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import info.proteo.cupcakelims.ui.adaptive.TwoPaneListDetail

@Composable
fun AnnotationFoldersTwoPane(
    sessionClientId: String,
    initialFolderId: Long? = null,
    onBack: () -> Unit
) {
    var openStack by rememberSaveable { mutableStateOf(listOfNotNull(initialFolderId)) }
    val openFolder = openStack.lastOrNull()

    TwoPaneListDetail(
        selected = openFolder,
        onSelectedChange = { folderId ->
            openStack = if (folderId == null) emptyList() else listOf(folderId)
        },
        listPane = { onSelect ->
            AnnotationFoldersScreen(
                sessionClientId = sessionClientId,
                folderId = null,
                onBack = onBack,
                onOpenFolder = { folderId ->
                    openStack = listOf(folderId)
                    onSelect(folderId)
                }
            )
        },
        detailPane = { folderId ->
            BackHandler(enabled = openStack.size > 1) {
                openStack = openStack.dropLast(1)
            }
            AnnotationFoldersScreen(
                sessionClientId = sessionClientId,
                folderId = folderId,
                onBack = { openStack = openStack.dropLast(1) },
                onOpenFolder = { child -> openStack = openStack + child }
            )
        },
        emptyDetailPane = {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Select a folder",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}
