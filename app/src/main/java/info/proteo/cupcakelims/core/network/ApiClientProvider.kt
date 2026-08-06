package info.proteo.cupcakelims.core.network

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import info.proteo.cupcakelims.auth.data.AuthApi
import info.proteo.cupcakelims.instrument.data.InstrumentApi
import info.proteo.cupcakelims.job.data.JobApi
import info.proteo.cupcakelims.labgroup.data.LabGroupApi
import info.proteo.cupcakelims.metadata.data.MetadataApi
import info.proteo.cupcakelims.protocol.data.ProtocolApi
import info.proteo.cupcakelims.session.data.SessionApi
import info.proteo.cupcakelims.storage.data.ReagentApi
import info.proteo.cupcakelims.storage.data.StorageLocationApi
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The Cupcake backend base URL is per-instance, not fixed for the app's
 * lifetime (a device can be signed into different servers). Retrofit needs a
 * base URL at construction time, so this lazily builds and caches one
 * Retrofit graph per base URL, rebuilding only when the active instance's
 * base URL actually changes — mirrors AppSession.configureClient(baseURL:).
 */
@Singleton
class ApiClientProvider @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json
) {
    private var cachedBaseUrl: String? = null
    private var cachedRetrofit: Retrofit? = null

    private fun retrofitFor(baseUrl: String): Retrofit {
        val normalized = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        val existing = cachedRetrofit
        if (existing != null && normalized == cachedBaseUrl) return existing

        val retrofit = Retrofit.Builder()
            .baseUrl(normalized)
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
        cachedRetrofit = retrofit
        cachedBaseUrl = normalized
        return retrofit
    }

    fun authApi(baseUrl: String): AuthApi = retrofitFor(baseUrl).create(AuthApi::class.java)

    fun protocolApi(baseUrl: String): ProtocolApi = retrofitFor(baseUrl).create(ProtocolApi::class.java)

    fun sessionApi(baseUrl: String): SessionApi = retrofitFor(baseUrl).create(SessionApi::class.java)

    fun jobApi(baseUrl: String): JobApi = retrofitFor(baseUrl).create(JobApi::class.java)

    fun labGroupApi(baseUrl: String): LabGroupApi = retrofitFor(baseUrl).create(LabGroupApi::class.java)

    fun instrumentApi(baseUrl: String): InstrumentApi = retrofitFor(baseUrl).create(InstrumentApi::class.java)

    fun storageLocationApi(baseUrl: String): StorageLocationApi = retrofitFor(baseUrl).create(StorageLocationApi::class.java)

    fun reagentApi(baseUrl: String): ReagentApi = retrofitFor(baseUrl).create(ReagentApi::class.java)

    fun metadataApi(baseUrl: String): MetadataApi = retrofitFor(baseUrl).create(MetadataApi::class.java)
}
