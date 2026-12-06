package info.proteo.cupcakelims.ui.adaptive

import androidx.activity.compose.BackHandler
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun <T : Any> TwoPaneListDetail(
    selected: T?,
    onSelectedChange: (T?) -> Unit,
    listPane: @Composable (onSelect: (T) -> Unit) -> Unit,
    detailPane: @Composable (T) -> Unit,
    emptyDetailPane: @Composable () -> Unit = {}
) {
    val navigator = rememberListDetailPaneScaffoldNavigator<T>()
    val scope = rememberCoroutineScope()

    BackHandler(enabled = navigator.canNavigateBack()) {
        scope.launch {
            navigator.navigateBack()
            onSelectedChange(null)
        }
    }

    LaunchedEffect(selected) {
        if (selected == null) {
            if (navigator.canNavigateBack()) {
                navigator.navigateBack()
            }
        } else if (navigator.currentDestination?.pane != ListDetailPaneScaffoldRole.Detail) {
            navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, selected)
        }
    }

    ListDetailPaneScaffold(
        directive = navigator.scaffoldDirective,
        value = navigator.scaffoldValue,
        listPane = {
            AnimatedPane {
                listPane { item ->
                    onSelectedChange(item)
                    scope.launch {
                        navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, item)
                    }
                }
            }
        },
        detailPane = {
            AnimatedPane {
                if (selected != null) detailPane(selected) else emptyDetailPane()
            }
        }
    )
}
