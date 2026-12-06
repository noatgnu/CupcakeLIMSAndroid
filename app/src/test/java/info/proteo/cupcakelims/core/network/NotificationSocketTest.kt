package info.proteo.cupcakelims.core.network

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotificationSocketTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `parses the three transcription message types`() {
        assertEquals(
            TranscriptionEvent.Started(42),
            parseTranscriptionEvent(json, """{"type":"transcription.started","annotation_id":42}""")
        )
        assertEquals(
            TranscriptionEvent.Completed(42),
            parseTranscriptionEvent(json, """{"type":"transcription.completed","annotation_id":42}""")
        )
        assertEquals(
            TranscriptionEvent.Failed(42, "engine exploded"),
            parseTranscriptionEvent(json, """{"type":"transcription.failed","annotation_id":42,"error":"engine exploded"}""")
        )
    }

    @Test
    fun `parses frames captured verbatim from the real Django Channels server`() {
        val started = """{"type": "transcription.started", "message": "Transcription started", """ +
            """"timestamp": "2026-08-11T16:48:05.380087", "user_id": 1, "annotation_id": 4242}"""
        val completed = """{"type": "transcription.completed", """ +
            """"message": "Transcription completed (detected language: en)", """ +
            """"timestamp": "2026-08-11T16:48:05.385588", "user_id": 1, "annotation_id": 4242, "language": "en"}"""

        assertEquals(TranscriptionEvent.Started(4242), parseTranscriptionEvent(json, started))
        assertEquals(TranscriptionEvent.Completed(4242), parseTranscriptionEvent(json, completed))
    }

    @Test
    fun `the connection established greeting is ignored`() {
        val greeting = """{"type": "connection.established", "message": "WebSocket connection established", """ +
            """"user_id": 1, "username": "testuser", "lab_groups": [1, 2, 3]}"""
        assertNull(parseTranscriptionEvent(json, greeting))
    }

    @Test
    fun `an annotation id sent as a string is still parsed`() {
        assertEquals(
            TranscriptionEvent.Started(7),
            parseTranscriptionEvent(json, """{"type":"transcription.started","annotation_id":"7"}""")
        )
    }

    @Test
    fun `a failed event without an error field is still parsed`() {
        assertEquals(
            TranscriptionEvent.Failed(9, null),
            parseTranscriptionEvent(json, """{"type":"transcription.failed","annotation_id":9}""")
        )
    }

    @Test
    fun `async task updates sharing the socket are ignored`() {
        assertNull(
            parseTranscriptionEvent(
                json,
                """{"type":"async_task.update","task_id":"abc","status":"running"}"""
            )
        )
    }

    @Test
    fun `malformed or irrelevant frames are ignored rather than throwing`() {
        assertNull(parseTranscriptionEvent(json, "not json at all"))
        assertNull(parseTranscriptionEvent(json, """{"type":"transcription.started"}"""))
        assertNull(parseTranscriptionEvent(json, """{"annotation_id":1}"""))
        assertNull(parseTranscriptionEvent(json, """[1,2,3]"""))
    }

    @Test
    fun `parses timekeeper frames captured verbatim from the real server`() {
        val started = """{"type": "timekeeper.started", "timekeeperId": 5, "name": "probe", """ +
            """"sessionId": 3, "stepId": 6, "startTime": "2026-08-11T17:02:54.376647", """ +
            """"timestamp": "2026-08-11T17:02:54.376647"}"""
        val stopped = """{"type": "timekeeper.stopped", "timekeeperId": 5, "name": "probe", """ +
            """"sessionId": 3, "stepId": 6, "duration": 125, "durationFormatted": "2m 5s", """ +
            """"timestamp": "2026-08-11T17:02:54.376647"}"""

        assertEquals(
            TimeKeeperEvent.Started(5, 3, 6, "2026-08-11T17:02:54.376647"),
            parseTimeKeeperEvent(json, started)
        )
        assertEquals(TimeKeeperEvent.Stopped(5, 3, 6, 125), parseTimeKeeperEvent(json, stopped))
    }

    @Test
    fun `the ccrv greeting is ignored`() {
        val greeting = """{"type": "ccrv.connection.established", """ +
            """"message": "CCRV WebSocket connection established", "userId": 1, "username": "testuser"}"""
        assertNull(parseTimeKeeperEvent(json, greeting))
    }

    @Test
    fun `timekeeper ids are tolerated as numbers or strings`() {
        assertEquals(
            TimeKeeperEvent.Updated(5, 3, 6, true, 42),
            parseTimeKeeperEvent(
                json,
                """{"type":"timekeeper.updated","timekeeperId":"5","sessionId":"3","stepId":"6","started":true,"duration":"42"}"""
            )
        )
    }

    @Test
    fun `timekeeper keys are camelCase not snake_case`() {
        assertNull(
            parseTimeKeeperEvent(
                json,
                """{"type":"timekeeper.started","timekeeper_id":5,"session_id":3}"""
            )
        )
    }

    @Test
    fun `parses an async task update`() {
        val frame = """{"type":"async_task.update","task_id":"abc-123","task_type":"EXPORT",""" +
            """"status":"running","progress_percentage":42.5,"progress_description":"Exporting",""" +
            """"error_message":null,"download_url":null}"""
        val event = parseAsyncTaskEvent(json, frame)!!
        assertEquals("abc-123", event.taskId)
        assertEquals("EXPORT", event.taskType)
        assertEquals("running", event.status)
        assertEquals(42.5, event.progressPercentage!!, 1e-9)
        assertEquals("Exporting", event.progressDescription)
        assertNull(event.errorMessage)
        assertNull(event.downloadUrl)
    }

    @Test
    fun `transcription frames are not mistaken for async task updates`() {
        assertNull(
            parseAsyncTaskEvent(json, """{"type":"transcription.started","annotation_id":1}""")
        )
    }

    @Test
    fun `timekeeper socket uses the ccrv path not ccc`() {
        assertEquals(
            "wss://h/ws/ccrv/timekeepers/?token=t",
            timeKeeperSocketUrl("https://h/api/v1/", "t")
        )
    }

    @Test
    fun `socket url is derived from the rest base url`() {
        assertEquals(
            "wss://cupcake.example.org/ws/ccc/notifications/?token=abc",
            notificationSocketUrl("https://cupcake.example.org/api/v1/", "abc")
        )
        assertEquals(
            "ws://10.0.2.2:8002/ws/ccc/notifications/?token=t0k",
            notificationSocketUrl("http://10.0.2.2:8002/api/v1/", "t0k")
        )
    }

    @Test
    fun `https maps to wss and http maps to ws`() {
        assertEquals(true, notificationSocketUrl("https://h/api/v1/", "t")!!.startsWith("wss://"))
        assertEquals(true, notificationSocketUrl("http://h/api/v1/", "t")!!.startsWith("ws://"))
    }

    @Test
    fun `an unusable base url yields no socket url`() {
        assertNull(notificationSocketUrl("", "t"))
        assertNull(notificationSocketUrl("ftp://h/api/v1/", "t"))
        assertNull(notificationSocketUrl("https:///api/v1/", "t"))
    }

    @Test
    fun `origin header drops the api path and trailing slash`() {
        assertEquals("https://cupcake.example.org", originHeaderFor("https://cupcake.example.org/api/v1/"))
        assertEquals("http://10.0.2.2:8443", originHeaderFor("http://10.0.2.2:8443/api/v1/"))
    }
}
