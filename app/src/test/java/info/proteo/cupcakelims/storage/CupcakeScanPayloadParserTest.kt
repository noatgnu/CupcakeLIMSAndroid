package info.proteo.cupcakelims.storage

import info.proteo.cupcakelims.storage.data.CupcakeBenchAction
import info.proteo.cupcakelims.storage.data.CupcakeScanPayload
import info.proteo.cupcakelims.storage.data.CupcakeScanPayloadParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CupcakeScanPayloadParserTest {

    @Test
    fun parsesWebShareUrlsAndCupcakeUris() {
        assertEquals(
            CupcakeScanPayload.StoredReagent(99L, 42L),
            CupcakeScanPayloadParser.parse("https://lab.example.org/#/storage/42?reagentId=99")
        )
        assertEquals(
            CupcakeScanPayload.StorageObject(42L),
            CupcakeScanPayloadParser.parse("http://127.0.0.1:8003/cupcake/#/storage/42")
        )
        assertEquals(
            CupcakeScanPayload.Instrument(7L),
            CupcakeScanPayloadParser.parse("https://lab.example.org/#/instruments/7")
        )
        assertEquals(
            CupcakeScanPayload.StoredReagent(99L, 42L),
            CupcakeScanPayloadParser.parse("https://lab.example.org/storage/42?reagentId=99")
        )
        assertEquals(
            CupcakeScanPayload.StoredReagent(99L, 42L),
            CupcakeScanPayloadParser.parse("http://127.0.0.1:8003/cupcake/storage/42?reagentId=99")
        )
        assertEquals(
            CupcakeScanPayload.StorageObject(42L),
            CupcakeScanPayloadParser.parse("https://lab.example.org/storage/42")
        )
        assertEquals(
            CupcakeScanPayload.Instrument(7L),
            CupcakeScanPayloadParser.parse("https://lab.example.org/instruments/7")
        )
        assertEquals(
            CupcakeScanPayload.StoredReagent(99L, 42L),
            CupcakeScanPayloadParser.parse("cupcake://reagent/99?storage=42")
        )
        assertEquals(
            CupcakeScanPayload.StorageObject(42L),
            CupcakeScanPayloadParser.parse("cupcake://storage/42")
        )
        assertEquals(
            CupcakeScanPayload.Instrument(7L),
            CupcakeScanPayloadParser.parse("cupcake://instrument/7")
        )
        assertEquals(
            CupcakeScanPayload.BenchAction(CupcakeBenchAction.NEXT_STEP),
            CupcakeScanPayloadParser.parse("cupcake://action/next-step")
        )
        assertEquals(
            CupcakeScanPayload.Barcode("0012345678905"),
            CupcakeScanPayloadParser.parse("0012345678905")
        )
        assertNull(CupcakeScanPayloadParser.parse("   "))
    }

    @Test
    fun buildsCanonicalShareUrlsAndOfflineFallbacks() {
        assertEquals(
            "https://lab.example.org",
            CupcakeScanPayloadParser.webOrigin("https://lab.example.org/api/v1/")
        )
        assertEquals(
            "http://127.0.0.1:8003/#/storage/42?reagentId=99",
            CupcakeScanPayloadParser.shareUrlForStoredReagent("http://127.0.0.1:8003/api/v1/", 99L, 42L)
        )
        assertEquals(
            "cupcake://reagent/99?storage=42",
            CupcakeScanPayloadParser.shareUrlForStoredReagent(null, 99L, 42L)
        )
        assertEquals(
            "https://lab.example.org/#/storage/42",
            CupcakeScanPayloadParser.shareUrlForStorageObject("https://lab.example.org/api/v1", 42L)
        )
        assertEquals(
            "https://lab.example.org/#/instruments/7",
            CupcakeScanPayloadParser.shareUrlForInstrument("https://lab.example.org/api/v1", 7L)
        )
    }

    @Test
    fun formatsAndParsesIdCsvRoundTrip() {
        val csv = CupcakeScanPayloadParser.formatIdCsv(listOf(9L, 2L, 9L, 5L))
        assertEquals("2,5,9", csv)
        assertEquals(listOf(2L, 5L, 9L), CupcakeScanPayloadParser.parseIdCsv(csv))
        assertEquals(emptyList<Long>(), CupcakeScanPayloadParser.parseIdCsv(""))
    }
}
