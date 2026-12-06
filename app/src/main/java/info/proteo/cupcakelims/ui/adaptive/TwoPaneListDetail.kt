package info.proteo.cupcakelims.ui.adaptive

import androidx.activity.compose.BackHandler
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.runtime.Composable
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
                val current = navigator.currentDestination?.contentKey ?: selected
                if (current != null) detailPane(current) else emptyDetailPane()
            }
        }
    )
}
