package info.proteo.cupcakelims.instrument

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import info.proteo.cupcakelims.instrument.data.InstrumentManagementApi
import info.proteo.cupcakelims.instrument.data.allInstrumentFiles
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Retrofit

class InstrumentFilesApiTest {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        namingStrategy = JsonNamingStrategy.SnakeCase
    }

    private fun fileJson(id: Int, instrument: Int) =
        """{"id":$id,"instrument":$instrument,"folder":3,"folder_name":"Manuals","annotation_name":"manual-$id.pdf","annotation_type":"file","annotation_text":"","file_url":"https://lims.example.org/d/$id","created_at":"2026-12-30T10:00:00Z"}"""

    @Test
    fun readsEveryPageOfAnInstrumentsFiles() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""{"count":3,"next":"more","previous":null,"results":[${fileJson(1, 1)},${fileJson(9, 2)}]}"""))
        server.enqueue(MockResponse().setBody("""{"count":3,"next":null,"previous":null,"results":[${fileJson(2, 1)}]}"""))
        server.start()
        try {
            val api = Retrofit.Builder()
                .baseUrl(server.url("/api/v1/"))
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(InstrumentManagementApi::class.java)

            val files = api.allInstrumentFiles("DeviceToken device", instrumentId = 1)

            assertEquals(listOf(1L, 2L), files.map { it.id })
            assertEquals("manual-1.pdf", files.first().displayName)
            assertEquals(
                listOf(
                    "/api/v1/instrument-annotations/?instrument=1&limit=200&offset=0",
                    "/api/v1/instrument-annotations/?instrument=1&limit=200&offset=2"
                ),
                listOf(server.takeRequest().path, server.takeRequest().path)
            )
        } finally {
            server.shutdown()
        }
    }
}
