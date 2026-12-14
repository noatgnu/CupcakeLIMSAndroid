package info.proteo.cupcakelims.core.network

import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.backup.TutorialNotebook
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.ExperimentalCoroutinesApi
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

sealed class TranscriptionEvent {
    abstract val annotationServerId: Long

    data class Started(override val annotationServerId: Long) : TranscriptionEvent()
    data class Completed(override val annotationServerId: Long) : TranscriptionEvent()
    data class Failed(override val annotationServerId: Long, val error: String?) : TranscriptionEvent()
}

data class AsyncTaskEvent(
    val taskId: String,
    val taskType: String?,
    val status: String,
    val progressPercentage: Double?,
    val progressDescription: String?,
    val errorMessage: String?,
    val downloadUrl: String?
)

sealed class TimeKeeperEvent {
    abstract val timeKeeperServerId: Long
    abstract val sessionServerId: Long?
    abstract val stepServerId: Long?

    data class Started(
        override val timeKeeperServerId: Long,
        override val sessionServerId: Long?,
        override val stepServerId: Long?,
        val startTime: String?
    ) : TimeKeeperEvent()

    data class Stopped(
        override val timeKeeperServerId: Long,
        override val sessionServerId: Long?,
        override val stepServerId: Long?,
        val duration: Long?
    ) : TimeKeeperEvent()

    data class Updated(
        override val timeKeeperServerId: Long,
        override val sessionServerId: Long?,
        override val stepServerId: Long?,
        val started: Boolean?,
        val duration: Long?
    ) : TimeKeeperEvent()
}

private fun JsonObject.long(key: String): Long? = this[key]?.jsonPrimitive?.let {
    it.longOrNull ?: it.contentOrNullSafe()?.toLongOrNull()
}

private fun JsonObject.string(key: String): String? = this[key]?.jsonPrimitive?.contentOrNullSafe()

internal fun parseAsyncTaskEvent(json: Json, raw: String): AsyncTaskEvent? {
    val element = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
    if (element.string("type") != "async_task.update") return null
    val taskId = element.string("task_id") ?: return null
    val status = element.string("status") ?: return null
    return AsyncTaskEvent(
        taskId = taskId,
        taskType = element.string("task_type"),
        status = status,
        progressPercentage = element["progress_percentage"]?.jsonPrimitive?.let {
            it.doubleOrNull ?: it.contentOrNullSafe()?.toDoubleOrNull()
        },
        progressDescription = element.string("progress_description"),
        errorMessage = element.string("error_message"),
        downloadUrl = element.string("download_url")
    )
}

internal fun parseTimeKeeperEvent(json: Json, raw: String): TimeKeeperEvent? {
    val element = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
    val type = element.string("type") ?: return null
    val timeKeeperId = element.long("timekeeperId") ?: return null
    val sessionId = element.long("sessionId")
    val stepId = element.long("stepId")

    return when (type) {
        "timekeeper.started" -> TimeKeeperEvent.Started(
            timeKeeperId, sessionId, stepId, element.string("startTime")
        )
        "timekeeper.stopped" -> TimeKeeperEvent.Stopped(
            timeKeeperId, sessionId, stepId, element.long("duration")
        )
        "timekeeper.updated" -> TimeKeeperEvent.Updated(
            timeKeeperId, sessionId, stepId,
            element["started"]?.jsonPrimitive?.let { runCatching { it.boolean }.getOrNull() },
            element.long("duration")
        )
        else -> null
    }
}

internal fun parseTranscriptionEvent(json: Json, raw: String): TranscriptionEvent? {
    val element = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
    val type = element["type"]?.jsonPrimitive?.contentOrNullSafe() ?: return null
    val annotationId = element["annotation_id"]?.jsonPrimitive?.let {
        it.longOrNull ?: it.contentOrNullSafe()?.toLongOrNull()
    } ?: return null

    return when (type) {
        "transcription.started" -> TranscriptionEvent.Started(annotationId)
        "transcription.completed" -> TranscriptionEvent.Completed(annotationId)
        "transcription.failed" -> TranscriptionEvent.Failed(
            annotationId,
            element["error"]?.jsonPrimitive?.contentOrNullSafe()
        )
        else -> null
    }
}

private fun kotlinx.serialization.json.JsonPrimitive.contentOrNullSafe(): String? =
    runCatching { content }.getOrNull()?.takeIf { it != "null" }

internal fun socketUrl(baseUrl: String, token: String, path: String): String? {
    val trimmed = baseUrl.trim().ifEmpty { return null }
    val withoutApi = trimmed.substringBefore("/api/")
    val scheme = when {
        withoutApi.startsWith("https://") -> "wss://"
        withoutApi.startsWith("http://") -> "ws://"
        else -> return null
    }
    val host = withoutApi.removePrefix("https://").removePrefix("http://").trimEnd('/')
    if (host.isEmpty()) return null
    return "$scheme$host$path?token=$token"
}

internal fun notificationSocketUrl(baseUrl: String, token: String): String? =
    socketUrl(baseUrl, token, "/ws/ccc/notifications/")

internal fun timeKeeperSocketUrl(baseUrl: String, token: String): String? =
    socketUrl(baseUrl, token, "/ws/ccrv/timekeepers/")

internal fun originHeaderFor(baseUrl: String): String =
    baseUrl.trim().substringBefore("/api/").trimEnd('/')

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class NotificationSocket @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val knownInstanceStore: KnownInstanceStore,
    private val secureTokenStore: SecureTokenStore,
    private val json: Json
) {
    fun transcriptionEvents(instanceId: String?): Flow<TranscriptionEvent> =
        frames(instanceId, NOTIFICATIONS_PATH).mapNotNull { parseTranscriptionEvent(json, it) }

    fun asyncTaskEvents(instanceId: String?): Flow<AsyncTaskEvent> =
        frames(instanceId, NOTIFICATIONS_PATH, ASYNC_TASK_SUBSCRIBE)
            .mapNotNull { parseAsyncTaskEvent(json, it) }

    fun timeKeeperEvents(instanceId: String?): Flow<TimeKeeperEvent> =
        frames(instanceId, TIMEKEEPERS_PATH).mapNotNull { parseTimeKeeperEvent(json, it) }

    private fun frames(instanceId: String?, path: String, handshake: String? = null): Flow<String> =
        flow { emit(resolveTarget(instanceId, path)) }
            .flatMapLatest { target ->
                if (target == null) flowOf() else connect(target.first, target.second, handshake)
            }
            .retryWhen { cause, _ ->
                if (cause is IOException) {
                    delay(RETRY_DELAY_MS)
                    true
                } else {
                    false
                }
            }

    private suspend fun resolveTarget(instanceId: String?, path: String): Pair<String, String>? {
        val id = instanceId ?: return null
        if (TutorialNotebook.isTutorialKey(id)) return null
        val baseUrl = knownInstanceStore.instances.first().firstOrNull { it.id == id }?.baseUrl ?: return null
        val token = secureTokenStore.deviceToken(id) ?: return null
        val url = socketUrl(baseUrl, token, path) ?: return null
        return url to originHeaderFor(baseUrl)
    }

    private fun connect(url: String, origin: String, handshake: String?): Flow<String> = callbackFlow {
        val request = Request.Builder().url(url).addHeader("Origin", origin).build()
        val socket = okHttpClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    handshake?.let { webSocket.send(it) }
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    trySend(text)
                }

                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    trySend(bytes.utf8())
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    close(IOException("Notification socket failed: ${t.message}", t))
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    close(IOException("Notification socket closed: $code"))
                }
            }
        )
        awaitClose { socket.close(NORMAL_CLOSURE, "goingAway") }
    }

    private companion object {
        const val RETRY_DELAY_MS = 3_000L
        const val NORMAL_CLOSURE = 1000
        const val NOTIFICATIONS_PATH = "/ws/ccc/notifications/"
        const val TIMEKEEPERS_PATH = "/ws/ccrv/timekeepers/"
        const val ASYNC_TASK_SUBSCRIBE =
            """{"type":"subscribe","subscription_type":"async_task_updates"}"""
    }
}
