package info.proteo.cupcakelims.auth

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import info.proteo.cupcakelims.auth.data.AuthApi
import info.proteo.cupcakelims.auth.data.revokeDeviceToken
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Retrofit

class DeviceTokenRevokeTest {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        namingStrategy = JsonNamingStrategy.SnakeCase
    }

    private fun tokenJson(id: Int, token: String) =
        """{"id":$id,"token":"$token","label":"Device $id","description":"","permission":"write","enabled":true,"user":1,"username":"testuser","created_at":"2026-12-30T10:00:00Z","last_used_at":null,"expires_at":null,"is_expired":false}"""

    @Test
    fun deletesThisDevicesTokenFoundOnALaterPage() = runBlocking {
        val server = MockWebServer()
        val first = (1..100).joinToString(",") { tokenJson(it, "other-$it") }
        server.enqueue(MockResponse().setBody("""{"count":101,"next":"next-page","previous":null,"results":[$first]}"""))
        server.enqueue(MockResponse().setBody("""{"count":101,"next":null,"previous":null,"results":[${tokenJson(101, "this-device")}]}"""))
        server.enqueue(MockResponse().setResponseCode(204))
        server.start()
        try {
            val api = Retrofit.Builder()
                .baseUrl(server.url("/api/v1/"))
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(AuthApi::class.java)

            api.revokeDeviceToken("this-device")

            val requests = (1..3).map { server.takeRequest() }
            assertEquals(
                listOf(
                    "GET /api/v1/device-tokens/?limit=100&offset=0",
                    "GET /api/v1/device-tokens/?limit=100&offset=100",
                    "DELETE /api/v1/device-tokens/101/"
                ),
                requests.map { "${it.method} ${it.path}" }
            )
            requests.forEach { assertEquals("DeviceToken this-device", it.getHeader("Authorization")) }
        } finally {
            server.shutdown()
        }
    }
}
