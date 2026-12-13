package info.proteo.cupcakelims.core.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.POST

class IdempotencyKeyTest {
    private val body = "{}".toRequestBody("application/json".toMediaType())
    private val post = Request.Builder().url("https://example.test/api/v1/sessions/").post(body).build()
    private val patch = Request.Builder().url("https://example.test/api/v1/sessions/1/").patch(body).build()

    @Test
    fun addsKeyToPostsMadeWhileAQueuedChangeIsReplayed() = runBlocking {
        IdempotencyKey.withKey("ABC-123") {
            withContext(Dispatchers.IO) {
                assertEquals("abc-123", IdempotencyKey.apply(post).header(IdempotencyKey.HEADER))
                assertNull(IdempotencyKey.apply(patch).header(IdempotencyKey.HEADER))
            }
        }
        assertNull(IdempotencyKey.apply(post).header(IdempotencyKey.HEADER))
    }

    private interface Api {
        @POST("sessions/")
        suspend fun create(@Body body: okhttp3.RequestBody): ResponseBody
    }

    @Test
    fun retrofitSuspendCallsCarryTheKey() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("{}"))
        server.enqueue(MockResponse().setBody("{}"))
        server.start()
        try {
            val client = OkHttpClient.Builder().addInterceptor(IdempotencyKey.Interceptor).build()
            val api = Retrofit.Builder()
                .baseUrl(server.url("/api/v1/"))
                .callFactory(IdempotencyKey.callFactory(client))
                .build()
                .create(Api::class.java)
            IdempotencyKey.withKey("entry-1") { api.create(body).close() }
            api.create(body).close()
            assertEquals("entry-1", server.takeRequest().getHeader(IdempotencyKey.HEADER))
            assertNull(server.takeRequest().getHeader(IdempotencyKey.HEADER))
        } finally {
            server.shutdown()
        }
    }
}
