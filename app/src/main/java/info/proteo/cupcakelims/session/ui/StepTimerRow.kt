package info.proteo.cupcakelims.session.ui

import androidx.compose.ui.platform.testTag
import androidx.compose.material.icons.outlined.Lock
import info.proteo.cupcakelims.ui.restored.isEditableInContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.text.font.FontWeight
import info.proteo.cupcakelims.bench.data.AccessibleTapTargetMetrics
import info.proteo.cupcakelims.ui.theme.LocalReadingComfort
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import info.proteo.cupcakelims.session.data.TimeKeeperEntity
import kotlinx.coroutines.delay
import java.time.Instant
import java.util.Locale

internal fun remainingSeconds(timeKeeper: TimeKeeperEntity, nowMillis: Long): Int {
    if (!timeKeeper.started) return timeKeeper.currentDuration
    val start = timeKeeper.startTime?.let {
        runCatching { Instant.parse(it).toEpochMilli() }.getOrNull()
    } ?: return timeKeeper.currentDuration
    val elapsed = ((nowMillis - start) / 1000).toInt()
    return (timeKeeper.currentDuration - elapsed).coerceAtLeast(0)
}

internal fun formatTimer(seconds: Int): String =
    String.format(Locale.US, "%02d:%02d", seconds / 60, seconds % 60)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StepTimerRow(
    stepDurationSeconds: Int,
    timeKeeper: TimeKeeperEntity?,
    onStart: () -> Unit,
    onStop: (String) -> Unit,
    onReset: (String) -> Unit
) {
    val readingComfort = LocalReadingComfort.current
    val isHighContrast = readingComfort.isHighContrast
    val minTapDp = AccessibleTapTargetMetrics.minimumTouchDp(readingComfort.largerTapTargets).dp
    val spacingDp = AccessibleTapTargetMetrics.spacingDp(readingComfort.largerTapTargets).dp
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(timeKeeper?.started, timeKeeper?.startTime) {
        while (timeKeeper?.started == true) {
            delay(1000)
            tick++
        }
    }

    val display = if (timeKeeper != null) {
        @Suppress("UNUSED_EXPRESSION") tick
        remainingSeconds(timeKeeper, System.currentTimeMillis())
    } else {
        stepDurationSeconds
    }

    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(start = 8.dp, top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(spacingDp),
        verticalArrangement = Arrangement.Center,
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Timer, contentDescription = null)
            Text(
                "  ${formatTimer(display)}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isHighContrast) FontWeight.Bold else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        if (!isEditableInContext(timeKeeper?.serverId)) {
            Icon(
                Icons.Outlined.Lock,
                contentDescription = "Timer from backup",
                modifier = Modifier.padding(start = 8.dp).testTag("stepTimerLocked")
            )
        } else if (timeKeeper?.started == true) {
            TextButton(
                onClick = { onStop(timeKeeper.clientId) },
                modifier = Modifier.defaultMinSize(minWidth = minTapDp, minHeight = minTapDp)
            ) { Text("Stop") }
        } else {
            TextButton(
                onClick = onStart,
                modifier = Modifier.defaultMinSize(minWidth = minTapDp, minHeight = minTapDp)
            ) {
                Text(if (timeKeeper == null) "Start Timer" else "Resume")
            }
        }
        if (timeKeeper != null && isEditableInContext(timeKeeper.serverId)) {
            TextButton(
                onClick = { onReset(timeKeeper.clientId) },
                modifier = Modifier.defaultMinSize(minWidth = minTapDp, minHeight = minTapDp)
            ) { Text("Reset") }
        }
    }
}
