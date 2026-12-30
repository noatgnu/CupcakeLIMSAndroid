package info.proteo.cupcakelims.session.ui

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.StrikethroughS
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

enum class SessionShortcut(val label: String, val keyCode: Int, val metaState: Int) {
    HIDE_SCRATCHED("Toggle hide scratched", AndroidKeyEvent.KEYCODE_H, AndroidKeyEvent.META_CTRL_ON or AndroidKeyEvent.META_SHIFT_ON),
    BENCH_MODE("Bench Mode", AndroidKeyEvent.KEYCODE_M, AndroidKeyEvent.META_CTRL_ON or AndroidKeyEvent.META_SHIFT_ON),
    VIEW_OPTIONS("View options", AndroidKeyEvent.KEYCODE_V, AndroidKeyEvent.META_CTRL_ON or AndroidKeyEvent.META_ALT_ON)
}

fun sessionShortcutFor(event: AndroidKeyEvent): SessionShortcut? {
    if (event.action != AndroidKeyEvent.ACTION_DOWN || event.repeatCount != 0 || !event.isCtrlPressed) return null
    return SessionShortcut.entries.firstOrNull { shortcut ->
        val wantsShift = (shortcut.metaState and AndroidKeyEvent.META_SHIFT_ON) != 0
        val wantsAlt = (shortcut.metaState and AndroidKeyEvent.META_ALT_ON) != 0
        event.keyCode == shortcut.keyCode && event.isShiftPressed == wantsShift && event.isAltPressed == wantsAlt
    }
}

object ActivityKeyShortcuts {
    private val handlers = mutableListOf<(AndroidKeyEvent) -> Boolean>()

    fun register(handler: (AndroidKeyEvent) -> Boolean) {
        handlers.add(handler)
    }

    fun unregister(handler: (AndroidKeyEvent) -> Boolean) {
        handlers.remove(handler)
    }

    fun dispatch(event: AndroidKeyEvent): Boolean = handlers.lastOrNull()?.invoke(event) ?: false
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionViewOptionsSheet(
    hideScratched: Boolean,
    onToggleHideScratched: () -> Unit,
    isPinnedToWear: Boolean,
    onTogglePinnedToWear: () -> Unit,
    onDismiss: () -> Unit,
    watchSyncAvailable: Boolean = true
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(),
        dragHandle = {
            Box(modifier = Modifier.widthIn(min = 48.dp), contentAlignment = Alignment.Center) {
                BottomSheetDefaults.DragHandle()
            }
        },
        modifier = Modifier.testTag("sessionViewOptionsSheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            Text(
                "View options",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .padding(horizontal = 24.dp, vertical = 8.dp)
                    .semantics { heading() }
            )
            ViewOptionSwitchRow(
                label = "Hide scratched",
                icon = Icons.Outlined.StrikethroughS,
                checked = hideScratched,
                onToggle = onToggleHideScratched,
                tag = "hideScratchedToggle"
            )
            if (watchSyncAvailable) {
                ViewOptionSwitchRow(
                    label = "Pin to Wear OS watch",
                    icon = Icons.Outlined.Watch,
                    checked = isPinnedToWear,
                    onToggle = onTogglePinnedToWear,
                    tag = "pinSessionToWearToggle"
                )
            }
        }
    }
}

@Composable
private fun ViewOptionSwitchRow(
    label: String,
    icon: ImageVector,
    checked: Boolean,
    onToggle: () -> Unit,
    tag: String
) {
    ListItem(
        headlineContent = { Text(label) },
        leadingContent = { Icon(icon, contentDescription = null) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        modifier = Modifier
            .testTag(tag)
            .toggleable(value = checked, role = Role.Switch, onValueChange = { onToggle() })
    )
}
