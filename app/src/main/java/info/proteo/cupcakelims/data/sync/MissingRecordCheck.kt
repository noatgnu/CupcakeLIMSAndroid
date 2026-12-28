package info.proteo.cupcakelims.data.sync

import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import retrofit2.HttpException

object MissingRecordCheck {
    suspend fun <T> confirmMissing(
        candidates: Collection<Long>,
        fetch: suspend (Long) -> T,
        refresh: suspend (T) -> Unit
    ): Set<Long> {
        val missing = mutableSetOf<Long>()
        for (serverId in candidates) {
            try {
                refresh(fetch(serverId))
            } catch (error: CancellationException) {
                throw error
            } catch (error: HttpException) {
                if (error.code() == 404) missing += serverId
            } catch (error: IOException) {
                break
            } catch (error: Exception) {
                continue
            }
        }
        return missing
    }
}
