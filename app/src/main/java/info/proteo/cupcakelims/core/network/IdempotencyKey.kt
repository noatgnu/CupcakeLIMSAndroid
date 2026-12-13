package info.proteo.cupcakelims.core.network

import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

object IdempotencyKey {
    const val HEADER = "Idempotency-Key"

    private val current = ThreadLocal<String?>()

    suspend fun <T> withKey(key: String, block: suspend () -> T): T =
        withContext(current.asContextElement(key.lowercase())) { block() }

    fun apply(request: Request): Request {
        val key = current.get() ?: return request
        if (request.method != "POST" || request.header(HEADER) != null) return request
        return request.newBuilder().header(HEADER, key).build()
    }

    fun callFactory(client: OkHttpClient): Call.Factory = Call.Factory { request -> client.newCall(apply(request)) }

    object Interceptor : okhttp3.Interceptor {
        override fun intercept(chain: okhttp3.Interceptor.Chain): Response = chain.proceed(apply(chain.request()))
    }
}
