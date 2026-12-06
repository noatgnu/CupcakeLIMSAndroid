package info.proteo.cupcakelims.project.ui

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
fun ProjectsTwoPane(
    onBack: (() -> Unit)?,
    onCreateProject: () -> Unit
) {
    var selected by rememberSaveable { mutableStateOf<String?>(null) }

    TwoPaneListDetail(
        selected = selected,
        onSelectedChange = { selected = it },
        listPane = { onSelect ->
            ProjectListScreen(
                onBack = onBack,
                onCreateProject = onCreateProject,
                onOpenProject = onSelect
            )
        },
        detailPane = { clientId ->
            ProjectDetailScreen(
                clientId = clientId,
                onBack = { selected = null },
                onDeleted = { selected = null }
            )
        },
        emptyDetailPane = {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Select a project",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}
