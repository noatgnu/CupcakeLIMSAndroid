package info.proteo.cupcakelims.notification.ui

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.ListAlt
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.notification.data.SystemNotificationDto
import info.proteo.cupcakelims.notification.data.SystemNotificationTarget

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SystemNotificationsScreen(
    onBack: () -> Unit,
    viewModel: SystemNotificationsViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Notifications") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (!state.isUnavailable) {
                        TextButton(
                            onClick = viewModel::markAllRead,
                            enabled = state.unreadCount > 0 && !state.isMarkingAll,
                            modifier = Modifier.testTag("markAllNotificationsReadButton")
                        ) {
                            Text("Mark All Read")
                        }
                    }
                }
            )
        }
    ) { padding ->
        if (state.isUnavailable) {
            Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp).testTag("notificationsUnavailable"),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Outlined.NotificationsOff, contentDescription = null, modifier = Modifier.size(48.dp))
                Text("Notifications Unavailable", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
                Text(
                    "This server doesn't have notifications turned on.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Scaffold
        }
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = !state.unreadOnly,
                            onClick = { viewModel.setUnreadOnly(false) },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            modifier = Modifier.testTag("notificationFilterAll")
                        ) { Text("All") }
                        SegmentedButton(
                            selected = state.unreadOnly,
                            onClick = { viewModel.setUnreadOnly(true) },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            modifier = Modifier.testTag("notificationFilterUnread")
                        ) { Text("Unread") }
                    }
                    Text(
                        "Maintenance, booking and reagent alerts from the server. Messages from other people aren't shown.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    state.errorMessage?.let {
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 8.dp).testTag("notificationsError")
                        )
                    }
                }
            }
            if (state.visible.isEmpty()) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        if (state.isLoading) {
                            CircularProgressIndicator(modifier = Modifier.testTag("notificationsLoading"))
                        } else {
                            Text(
                                if (state.unreadOnly) "No unread notifications." else "No notifications yet.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("notificationsEmptyState")
                            )
                        }
                    }
                }
            }
            items(state.visible, key = { it.id }) { notification ->
                NotificationRow(notification, onClick = { viewModel.open(notification) })
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun NotificationRow(notification: SystemNotificationDto, onClick: () -> Unit) {
    val details = buildList {
        notification.createdInstant?.let {
            add(DateUtils.getRelativeTimeSpanString(it.toEpochMilli(), System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString())
        }
        when (notification.target) {
            is SystemNotificationTarget.Instrument -> add("Opens the instrument")
            is SystemNotificationTarget.StoredReagent -> add("Opens the reagent")
            null -> Unit
        }
    }.joinToString(" · ")
    ListItem(
        headlineContent = {
            Text(notification.title, fontWeight = if (notification.isRead) FontWeight.Normal else FontWeight.SemiBold)
        },
        supportingContent = {
            Column {
                Text(notification.message, maxLines = 3)
                if (details.isNotEmpty()) {
                    Text(details, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                }
            }
        },
        leadingContent = {
            Icon(iconFor(notification), contentDescription = null, tint = tintFor(notification))
        },
        trailingContent = if (notification.isRead) null else {
            {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                        .testTag("notificationUnreadDot")
                )
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("notificationRow_${notification.title}")
    )
}

private fun iconFor(notification: SystemNotificationDto): ImageVector = when (notification.notificationType) {
    "maintenance" -> Icons.Outlined.Build
    "inventory" -> Icons.Outlined.Inventory2
    "billing" -> Icons.Outlined.Payments
    "project" -> Icons.Outlined.Folder
    "protocol" -> Icons.Outlined.ListAlt
    "document" -> Icons.Outlined.Description
    else -> Icons.Outlined.Notifications
}

@Composable
private fun tintFor(notification: SystemNotificationDto): Color = when (notification.priority) {
    "urgent" -> MaterialTheme.colorScheme.error
    "high" -> Color(0xFFE08A00)
    else -> MaterialTheme.colorScheme.primary
}
