package info.proteo.cupcakelims.ui.restored

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.ActiveContext
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

val ActiveContext.locksServerRecords: Boolean
    get() = this is ActiveContext.Restored

fun ActiveContext.isEditableInContext(serverId: Long?): Boolean = serverId == null || !locksServerRecords

val LocalLocksServerRecords = compositionLocalOf { false }

@Composable
@ReadOnlyComposable
fun isEditableInContext(serverId: Long?): Boolean = serverId == null || !LocalLocksServerRecords.current

@HiltViewModel
class RecordLockViewModel @Inject constructor(instanceRepository: InstanceRepository) : ViewModel() {
    val activeContext: StateFlow<ActiveContext> = instanceRepository.activeContext
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), instanceRepository.currentContext())
}

@Composable
fun RestoredReadOnlyNotice(kind: String, modifier: Modifier = Modifier) {
    if (!LocalLocksServerRecords.current) return
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .testTag("restoredReadOnlyNotice")
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("From backup", style = MaterialTheme.typography.titleSmall)
                Text(
                    "This $kind came from the server, so it is read-only in this restored copy. Anything you add here stays editable and can be sent to the server from Backups.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
