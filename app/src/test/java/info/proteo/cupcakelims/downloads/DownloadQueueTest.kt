package info.proteo.cupcakelims.downloads

import androidx.work.WorkInfo
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.security.MessageDigest

class DownloadQueueTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private val payload = ByteArray(200_000) { (it % 251).toByte() }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun request(key: String, bytes: Long = 0) = DownloadRequest(key, DownloadKind.WHISPER_MODEL, key, "https://example.org/$key", key, bytes)

    @Test
    fun `a fresh download writes the whole file`() = runBlocking {
        server.enqueue(MockResponse().setBody(Buffer().write(payload)))
        val partial = folder.newFile("model.part").apply { delete() }

        val received = RangeDownloader(OkHttpClient()).fetch(server.url("/model").toString(), partial, 0) { _, _ -> }

        assertEquals(payload.size.toLong(), received)
        assertArrayEquals(payload, partial.readBytes())
        assertNull(server.takeRequest().getHeader("Range"))
    }

    @Test
    fun `an interrupted download resumes from the saved bytes`() = runBlocking {
        val partial = folder.newFile("model.part")
        partial.writeBytes(payload.copyOfRange(0, 50_000))
        server.enqueue(
            MockResponse()
                .setResponseCode(206)
                .setHeader("Content-Range", "bytes 50000-${payload.size - 1}/${payload.size}")
                .setBody(Buffer().write(payload.copyOfRange(50_000, payload.size)))
        )

        RangeDownloader(OkHttpClient()).fetch(server.url("/model").toString(), partial, 0) { _, _ -> }

        assertEquals("bytes=50000-", server.takeRequest().getHeader("Range"))
        assertArrayEquals(payload, partial.readBytes())
    }

    @Test
    fun `a server that ignores the range restarts the file instead of appending`() = runBlocking {
        val partial = folder.newFile("model.part")
        partial.writeBytes(ByteArray(10_000) { 7 })
        server.enqueue(MockResponse().setBody(Buffer().write(payload)))

        RangeDownloader(OkHttpClient()).fetch(server.url("/model").toString(), partial, 0) { _, _ -> }

        assertArrayEquals(payload, partial.readBytes())
    }

    @Test
    fun `a download cut short fails so it can be retried`() {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Length", payload.size.toString())
                .setBody(Buffer().write(payload.copyOfRange(0, 1_000)))
                .setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
        )
        val partial = folder.newFile("model.part").apply { delete() }
        try {
            runBlocking { RangeDownloader(OkHttpClient()).fetch(server.url("/model").toString(), partial, 0) { _, _ -> } }
            fail("expected an IOException")
        } catch (expected: IOException) {
            assertTrue(DownloadRetryPolicy.shouldRetry(0, expected))
        }
    }

    @Test
    fun `retries stop after three attempts and never retry a bad file`() {
        assertTrue(DownloadRetryPolicy.shouldRetry(0, IOException()))
        assertTrue(DownloadRetryPolicy.shouldRetry(1, IOException()))
        assertFalse(DownloadRetryPolicy.shouldRetry(2, IOException()))
        assertFalse(DownloadRetryPolicy.shouldRetry(0, DownloadVerificationException("bad")))
    }

    @Test
    fun `a wrong checksum is rejected and a right one passes`() {
        val file = folder.newFile("model.bin").apply { writeBytes(payload) }
        val sha = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }

        RangeDownloader.verify(file, sha)
        try {
            RangeDownloader.verify(file, "0".repeat(64))
            fail("expected a verification failure")
        } catch (_: DownloadVerificationException) {
        }
    }

    @Test
    fun `large downloads default to wifi only`() {
        assertFalse(request("small", 50_000_000).wifiOnly)
        assertTrue(request("big", 488_000_000).wifiOnly)
    }

    @Test
    fun `work states map to one download per key and finished work disappears`() {
        val requests = (listOf(request("a"), request("b"), request("c"), request("d"), request("e")) +
            request("f").copy(paused = true)).associateBy { it.key }
        val snapshots = listOf(
            DownloadWorkSnapshot("a", WorkInfo.State.FAILED, 0, 0, "old"),
            DownloadWorkSnapshot("a", WorkInfo.State.RUNNING, 40, 100, null),
            DownloadWorkSnapshot("b", WorkInfo.State.ENQUEUED, 0, 0, null),
            DownloadWorkSnapshot("c", WorkInfo.State.SUCCEEDED, 100, 100, null),
            DownloadWorkSnapshot("d", WorkInfo.State.FAILED, 0, 0, "HTTP 404"),
            DownloadWorkSnapshot("unknown", WorkInfo.State.RUNNING, 0, 0, null),
            DownloadWorkSnapshot("e", WorkInfo.State.RUNNING, 0, 0, null, waitingForSlot = true),
            DownloadWorkSnapshot("f", WorkInfo.State.CANCELLED, 0, 0, null)
        )

        val pausedOnly = request("g").copy(paused = true)
        val downloads = DownloadQueue.mergeDownloads(snapshots, { requests[it] }, listOf(pausedOnly)).associateBy { it.key }

        assertEquals(setOf("a", "b", "d", "e", "f", "g"), downloads.keys)
        assertEquals(DeviceDownloadState.QUEUED, downloads.getValue("e").state)
        assertEquals(DeviceDownloadState.PAUSED, downloads.getValue("f").state)
        assertEquals(DeviceDownloadState.PAUSED, downloads.getValue("g").state)
        assertFalse(downloads.getValue("f").isActive)
        assertEquals(DeviceDownloadState.RUNNING, downloads.getValue("a").state)
        assertEquals(0.4f, downloads.getValue("a").fraction!!, 0.001f)
        assertEquals(DeviceDownloadState.QUEUED, downloads.getValue("b").state)
        assertEquals("HTTP 404", downloads.getValue("d").error)
        assertFalse(downloads.getValue("d").isActive)
    }

    @Test
    fun `content range totals are parsed`() {
        assertEquals(200_000L, RangeDownloader.totalFromContentRange("bytes 50000-199999/200000"))
        assertNull(RangeDownloader.totalFromContentRange("bytes 0-10/*"))
    }
}
