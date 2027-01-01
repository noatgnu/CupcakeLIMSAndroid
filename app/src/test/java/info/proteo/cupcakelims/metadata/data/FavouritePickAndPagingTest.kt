package info.proteo.cupcakelims.metadata.data

import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class FavouritePickAndPagingTest {
    private fun favourite(id: Long, value: String?, displayValue: String?) =
        FavouriteMetadataOptionDto(id = id, name = "characteristics[organism]", type = "characteristics", value = value, displayValue = displayValue)

    @Test
    fun `picking a favourite writes its value not its display name`() {
        assertEquals("homo sapiens", favourite(1, "homo sapiens", "Human").valueWrittenWhenPicked())
        assertEquals("Human", favourite(1, null, "Human").valueWrittenWhenPicked())
    }

    @Test
    fun `every page of favourites is read`() = runBlocking {
        val requested = mutableListOf<String>()
        val all = readAllFavouritePages(
            first = { PaginatedResponse(count = 3, next = "page-2", results = listOf(favourite(1, "a", null))) },
            next = { url ->
                requested += url
                if (url == "page-2") {
                    PaginatedResponse(count = 3, next = "page-3", results = listOf(favourite(2, "b", null)))
                } else {
                    PaginatedResponse(count = 3, next = null, results = listOf(favourite(3, "c", null)))
                }
            }
        )
        assertEquals(listOf(1L, 2L, 3L), all.map { it.id })
        assertEquals(listOf("page-2", "page-3"), requested)
    }

    @Test
    fun `a page that points back to itself stops the read`() = runBlocking {
        var calls = 0
        val all = readAllFavouritePages(
            first = { PaginatedResponse(count = 9, next = "loop", results = listOf(favourite(1, "a", null))) },
            next = {
                calls += 1
                PaginatedResponse(count = 9, next = "loop", results = listOf(favourite(2, "b", null)))
            }
        )
        assertEquals(1, calls)
        assertEquals(listOf(1L, 2L), all.map { it.id })
    }
}
