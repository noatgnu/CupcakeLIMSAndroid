package info.proteo.cupcakelims.tutorial.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import info.proteo.cupcakelims.bench.data.AccessibleTapTargetMetrics
import info.proteo.cupcakelims.bench.data.BenchCommandTrigger
import info.proteo.cupcakelims.ui.theme.LocalReadingComfort

private data class SimulatedControllerAction(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val trigger: BenchCommandTrigger
)

@Composable
fun TutorialSimulatedControllerDialog(
    hasPendingConfirmation: Boolean,
    isFocusMode: Boolean,
    onTrigger: (BenchCommandTrigger) -> Unit,
    onDismiss: () -> Unit
) {
    val minTapDp = AccessibleTapTargetMetrics.minimumTouchDp(LocalReadingComfort.current.largerTapTargets).dp
    val actions = buildList {
        if (hasPendingConfirmation) {
            add(
                SimulatedControllerAction(
                    id = "confirm",
                    title = "Confirm Pending Action (F17 / C)",
                    subtitle = "Approve the active confirmation banner",
                    icon = Icons.Outlined.TaskAlt,
                    trigger = BenchCommandTrigger.CONFIRM
                )
            )
            add(
                SimulatedControllerAction(
                    id = "cancel",
                    title = "Cancel Pending Action (F18 / Esc)",
                    subtitle = "Dismiss the active confirmation banner",
                    icon = Icons.Outlined.Cancel,
                    trigger = BenchCommandTrigger.CANCEL
                )
            )
        }
        add(
            SimulatedControllerAction(
                id = "nextStep",
                title = "Next Step (F15 / Page Down)",
                subtitle = "Advance to the next protocol step",
                icon = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                trigger = BenchCommandTrigger.NEXT_STEP
            )
        )
        add(
            SimulatedControllerAction(
                id = "previousStep",
                title = "Previous Step (F13 / Page Up)",
                subtitle = "Return to the previous step",
                icon = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                trigger = BenchCommandTrigger.PREVIOUS_STEP
            )
        )
        add(
            SimulatedControllerAction(
                id = "toggleStepComplete",
                title = "Check Off Step (F21)",
                subtitle = "Mark the current step done or not done",
                icon = Icons.Outlined.CheckCircle,
                trigger = BenchCommandTrigger.TOGGLE_STEP_COMPLETE
            )
        )
        add(
            SimulatedControllerAction(
                id = "markReagentDone",
                title = "Mark Next Reagent Done (F22)",
                subtitle = "Check off the next reagent on this step",
                icon = Icons.Outlined.Science,
                trigger = BenchCommandTrigger.MARK_REAGENT_DONE
            )
        )
        add(
            SimulatedControllerAction(
                id = "toggleTimer",
                title = "Start / Pause Timer (F16 / T)",
                subtitle = "Toggle the timer for the current step",
                icon = Icons.Outlined.Timer,
                trigger = BenchCommandTrigger.TOGGLE_TIMER
            )
        )
        add(
            SimulatedControllerAction(
                id = "toggleFocusMode",
                title = if (isFocusMode) "Exit Focus Mode (F23)" else "Enter Focus Mode (F23)",
                subtitle = "Switch between full Bench Mode and Focus Mode",
                icon = Icons.Outlined.CenterFocusStrong,
                trigger = BenchCommandTrigger.TOGGLE_FOCUS_MODE
            )
        )
        add(
            SimulatedControllerAction(
                id = "takePhoto",
                title = "Simulate Photo Capture",
                subtitle = "Attach a sample bench photo without a camera",
                icon = Icons.Outlined.CameraAlt,
                trigger = BenchCommandTrigger.TAKE_PHOTO
            )
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Simulated Controller") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                item {
                    Text(
                        "The tutorial simulates external controllers and camera capture without requiring physical hardware. Choose an input to send it to Bench Mode.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                items(actions, key = { it.id }) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = minTapDp)
                            .clickable(role = Role.Button) {
                                onTrigger(item.trigger)
                                onDismiss()
                            }
                            .padding(vertical = 8.dp, horizontal = 4.dp)
                            .testTag("tutorialSimulatedController_${item.id}")
                            .semantics(mergeDescendants = true) {
                                contentDescription = "${item.title}. ${item.subtitle}"
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(item.icon, contentDescription = null)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                item.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
