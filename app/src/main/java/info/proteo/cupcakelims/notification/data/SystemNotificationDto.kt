package info.proteo.cupcakelims.notification.data

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.OffsetDateTime

sealed interface SystemNotificationTarget {
    data class Instrument(val serverId: Long) : SystemNotificationTarget
    data class StoredReagent(val serverId: Long) : SystemNotificationTarget
}

@Serializable
data class SystemNotificationDto(
    val id: String,
    val title: String = "",
    val message: String = "",
    val notificationType: String = "system",
    val priority: String = "normal",
    val sender: Long? = null,
    val isRead: Boolean = false,
    val createdAt: String? = null,
    val relatedObjectType: String? = null,
    val objectId: Long? = null
) {
    val target: SystemNotificationTarget?
        get() {
            val id = objectId ?: return null
            return when (relatedObjectType) {
                "instrument" -> SystemNotificationTarget.Instrument(id)
                "storedreagent" -> SystemNotificationTarget.StoredReagent(id)
                else -> null
            }
        }

    val createdInstant: Instant?
        get() = createdAt?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() }
}
