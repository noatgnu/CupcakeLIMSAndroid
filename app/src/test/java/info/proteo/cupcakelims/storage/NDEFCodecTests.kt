package info.proteo.cupcakelims.storage

import info.proteo.cupcakelims.storage.data.CupcakeBenchAction
import info.proteo.cupcakelims.storage.data.CupcakeNDEFCodec
import info.proteo.cupcakelims.storage.data.CupcakeNDEFRecord
import info.proteo.cupcakelims.storage.data.CupcakeQRLabelEncodingMode
import info.proteo.cupcakelims.storage.data.CupcakeScanPayload
import info.proteo.cupcakelims.storage.data.CupcakeScanPayloadParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NDEFCodecTests {
    @Test
    fun encodesAndDecodesStandardUriPrefixesAndCupcakeScheme() {
        val httpsUri = "https://lab.example.org/storage/12?reagentId=77"
        val httpsPayload = CupcakeNDEFCodec.encodeUriPayload(httpsUri)
        assertNotNull(httpsPayload)
        assertEquals(0x04.toByte(), httpsPayload!![0])
        assertEquals(httpsUri, CupcakeNDEFCodec.decodeUriPayload(httpsPayload))

        val httpUri = "http://127.0.0.1:8003/instruments/5"
        val httpPayload = CupcakeNDEFCodec.encodeUriPayload(httpUri)
        assertNotNull(httpPayload)
        assertEquals(0x03.toByte(), httpPayload!![0])
        assertEquals(httpUri, CupcakeNDEFCodec.decodeUriPayload(httpPayload))

        val httpsWwwUri = "https://www.example.org/storage/9"
        val httpsWwwPayload = CupcakeNDEFCodec.encodeUriPayload(httpsWwwUri)
        assertNotNull(httpsWwwPayload)
        assertEquals(0x02.toByte(), httpsWwwPayload!![0])
        assertEquals(httpsWwwUri, CupcakeNDEFCodec.decodeUriPayload(httpsWwwPayload))

        val cupcakeUri = "cupcake://reagent/77?storage=12"
        val cupcakePayload = CupcakeNDEFCodec.encodeUriPayload(cupcakeUri)
        assertNotNull(cupcakePayload)
        assertEquals(0x00.toByte(), cupcakePayload!![0])
        assertEquals(cupcakeUri, CupcakeNDEFCodec.decodeUriPayload(cupcakePayload))
    }

    @Test
    fun roundTripsScanPayloadsThroughNdefRecords() {
        val reagentUri = CupcakeNDEFCodec.uriForStoredReagent(
            serverId = 77L,
            storageObjectServerId = 12L,
            serverBaseUrl = "https://lab.example.org/api/v1/",
            mode = CupcakeQRLabelEncodingMode.WEB_SHARE_URL
        )
        val reagentRecord = CupcakeNDEFCodec.makeUriRecord(reagentUri)!!
        assertEquals(
            CupcakeScanPayload.StoredReagent(77L, 12L),
            CupcakeNDEFCodec.parseScanPayload(listOf(reagentRecord))
        )

        val offlineReagentUri = CupcakeNDEFCodec.uriForStoredReagent(
            serverId = 77L,
            storageObjectServerId = 12L,
            serverBaseUrl = "https://lab.example.org/api/v1/",
            mode = CupcakeQRLabelEncodingMode.OFFLINE_CUPCAKE_URI
        )
        val offlineRecord = CupcakeNDEFCodec.makeUriRecord(offlineReagentUri)!!
        assertEquals(
            CupcakeScanPayload.StoredReagent(77L, 12L),
            CupcakeNDEFCodec.parseScanPayload(listOf(offlineRecord))
        )

        val storageUri = CupcakeNDEFCodec.uriForStorageObject(
            serverId = 19L,
            serverBaseUrl = null,
            mode = CupcakeQRLabelEncodingMode.WEB_SHARE_URL
        )
        assertEquals("cupcake://storage/19", storageUri)
        val storageRecord = CupcakeNDEFCodec.makeUriRecord(storageUri)!!
        assertEquals(
            CupcakeScanPayload.StorageObject(19L),
            CupcakeNDEFCodec.parseScanPayload(listOf(storageRecord))
        )

        val instrumentUri = CupcakeNDEFCodec.uriForInstrument(
            serverId = 5L,
            serverBaseUrl = "https://lab.example.org/api/v1/",
            mode = CupcakeQRLabelEncodingMode.WEB_SHARE_URL
        )
        val instrumentRecord = CupcakeNDEFCodec.makeUriRecord(instrumentUri)!!
        assertEquals(
            CupcakeScanPayload.Instrument(5L),
            CupcakeNDEFCodec.parseScanPayload(listOf(instrumentRecord))
        )

        val actionRecord = CupcakeNDEFCodec.makeUriRecord(
            CupcakeScanPayloadParser.actionUri(CupcakeBenchAction.TIMER_TOGGLE)
        )!!
        assertEquals(
            CupcakeScanPayload.BenchAction(CupcakeBenchAction.TIMER_TOGGLE),
            CupcakeNDEFCodec.parseScanPayload(listOf(actionRecord))
        )
    }

    @Test
    fun decodesTextRecordFallbackAndRejectsInvalidPayloads() {
        val lang = "en".toByteArray(Charsets.UTF_8)
        val text = "7901234567890".toByteArray(Charsets.UTF_8)
        val textPayload = byteArrayOf(lang.size.toByte()) + lang + text
        val textRecord = CupcakeNDEFRecord(
            tnf = CupcakeNDEFRecord.TNF_WELL_KNOWN,
            type = CupcakeNDEFRecord.TEXT_TYPE,
            payload = textPayload
        )
        assertEquals("7901234567890", CupcakeNDEFCodec.decodeTextPayload(textPayload))
        assertEquals(
            CupcakeScanPayload.Barcode("7901234567890"),
            CupcakeNDEFCodec.parseScanPayload(listOf(textRecord))
        )

        assertNull(CupcakeNDEFCodec.encodeUriPayload("   "))
        assertNull(CupcakeNDEFCodec.decodeUriPayload(ByteArray(0)))
        assertNull(CupcakeNDEFCodec.decodeUriPayload(byteArrayOf(0xFF.toByte(), 0x41)))
        val estimated = CupcakeNDEFCodec.estimatedNdefMessageByteSize("cupcake://reagent/77")
        assertTrue(estimated in 11..136)
    }
}
