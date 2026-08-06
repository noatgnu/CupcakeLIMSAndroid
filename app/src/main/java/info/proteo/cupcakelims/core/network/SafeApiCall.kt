package info.proteo.cupcakelims.core.network

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import retrofit2.HttpException
import java.io.IOException

suspend fun <T> safeApiCall(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: HttpException) {
    val body = e.response()?.errorBody()?.string().orEmpty()
    Result.failure(ApiError.Http(e.code(), body))
} catch (e: SerializationException) {
    Result.failure(ApiError.Decoding(e, ""))
} catch (e: IOException) {
    Result.failure(ApiError.Transport(e))
}
