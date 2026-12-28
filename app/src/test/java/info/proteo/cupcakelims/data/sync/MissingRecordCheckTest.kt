package info.proteo.cupcakelims.data.sync

import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class MissingRecordCheckTest {
    private fun httpError(code: Int) = HttpException(Response.error<Any>(code, "{}".toResponseBody()))

    @Test
    fun onlyA404MarksARecordMissingAndASuccessRefreshesIt() = runBlocking {
        val refreshed = mutableListOf<Long>()
        val missing = MissingRecordCheck.confirmMissing(
            candidates = listOf(1L, 2L, 3L, 4L),
            fetch = { id ->
                when (id) {
                    1L -> throw httpError(404)
                    2L -> throw httpError(500)
                    3L -> throw httpError(403)
                    else -> "record-$id"
                }
            },
            refresh = { value -> refreshed += value.removePrefix("record-").toLong() }
        )
        assertEquals(setOf(1L), missing)
        assertEquals(listOf(4L), refreshed)
    }

    @Test
    fun losingTheConnectionStopsCheckingAndKeepsWhatWasConfirmed() = runBlocking {
        val asked = mutableListOf<Long>()
        val missing = MissingRecordCheck.confirmMissing(
            candidates = listOf(1L, 2L, 3L),
            fetch = { id ->
                asked += id
                when (id) {
                    1L -> throw httpError(404)
                    else -> throw IOException("offline")
                }
            },
            refresh = { _: String -> }
        )
        assertEquals(setOf(1L), missing)
        assertEquals(listOf(1L, 2L), asked)
    }

    @Test
    fun aRecordThatFailsToDecodeIsSkipped() = runBlocking {
        val missing = MissingRecordCheck.confirmMissing(
            candidates = listOf(1L, 2L),
            fetch = { id -> if (id == 1L) throw IllegalArgumentException("bad json") else throw httpError(404) },
            refresh = { _: String -> }
        )
        assertEquals(setOf(2L), missing)
    }
}
