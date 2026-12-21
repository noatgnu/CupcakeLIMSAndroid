package info.proteo.cupcakelims.bench.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private const val REPEAT_CLEAR_MILLIS = 400L

@Composable
fun BenchScreenReaderAnnouncer(
    announcement: Pair<Long, String>?,
    modifier: Modifier = Modifier
) {
    val tokenAtEntry = remember { announcement?.first }
    var spoken by remember { mutableStateOf("") }
    LaunchedEffect(announcement?.first) {
        val pending = announcement ?: return@LaunchedEffect
        if (pending.first == tokenAtEntry) return@LaunchedEffect
        if (spoken == pending.second) {
            spoken = ""
            delay(REPEAT_CLEAR_MILLIS)
        }
        spoken = pending.second
    }
    Text(
        text = spoken,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .testTag("benchScreenReaderAnnouncement")
            .semantics { liveRegion = LiveRegionMode.Polite }
    )
}
