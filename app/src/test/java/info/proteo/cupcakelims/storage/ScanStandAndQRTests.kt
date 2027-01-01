package info.proteo.cupcakelims.storage

import info.proteo.cupcakelims.storage.data.BenchScanSuggestionCalculator
import info.proteo.cupcakelims.storage.data.BenchStepReagentInput
import info.proteo.cupcakelims.storage.data.CupcakeBenchAction
import info.proteo.cupcakelims.storage.data.CupcakeQRLabelEncodingMode
import info.proteo.cupcakelims.storage.data.CupcakeQRLabelSpec
import info.proteo.cupcakelims.storage.data.CupcakeScanPayload
import info.proteo.cupcakelims.storage.data.CupcakeScanPayloadParser
import info.proteo.cupcakelims.storage.data.ScanDebounceGate
import info.proteo.cupcakelims.storage.ui.QRCodeMatrixEncoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanStandAndQRTests {
    @Test
    fun debounceGateEnforcesCooldownPerPayloadAndAllowsDistinctPayloads() {
        val gate = ScanDebounceGate(cooldownMillis = 2_500L)
        val t0 = 10_000L

        assertEquals("BC-001", gate.acceptIfReady("  BC-001  ", t0))
        assertNull(gate.acceptIfReady("BC-001", t0 + 1_000L))
        assertNull(gate.acceptIfReady("BC-001", t0 + 2_499L))

        assertEquals("BC-002", gate.acceptIfReady("BC-002", t0 + 1_200L))
        assertNull(gate.acceptIfReady("BC-002", t0 + 2_000L))

        assertEquals("BC-001", gate.acceptIfReady("BC-001", t0 + 2_500L))

        gate.reset()
        assertEquals("BC-001", gate.acceptIfReady("BC-001", t0 + 2_600L))
    }

    @Test
    fun debounceGateRejectsBlankPayloads() {
        val gate = ScanDebounceGate()
        assertNull(gate.acceptIfReady(""))
        assertNull(gate.acceptIfReady("   \n\t "))
    }

    @Test
    fun benchScanSuggestionMatchesActiveStepAndSubtractsAlreadyReserved() {
        val stepReagents = listOf(
            BenchStepReagentInput(
                stepReagentServerId = 501L,
                reagentServerId = 42L,
                reagentName = "Trypsin Gold",
                requiredQuantity = 25.0,
                unit = "ug"
            ),
            BenchStepReagentInput(
                stepReagentServerId = 502L,
                reagentServerId = 43L,
                reagentName = "DTT",
                requiredQuantity = 10.0,
                unit = "uL"
            )
        )

        val full = BenchScanSuggestionCalculator.suggest(
            storedReagentServerId = 42L,
            storedReagentName = "Trypsin Gold",
            storedReagentUnit = "ug",
            stepReagents = stepReagents
        )
        assertTrue(full.matchesActiveStep)
        assertEquals(501L, full.matchedStepReagentServerId)
        assertEquals(25.0, full.quantity, 0.0001)
        assertEquals("ug", full.unit)

        val partial = BenchScanSuggestionCalculator.suggest(
            storedReagentServerId = 42L,
            storedReagentName = "Trypsin Gold",
            storedReagentUnit = "ug",
            stepReagents = stepReagents,
            alreadyReservedByStepReagentId = mapOf(501L to 10.0)
        )
        assertTrue(partial.matchesActiveStep)
        assertEquals(15.0, partial.quantity, 0.0001)
        assertEquals(10.0, partial.alreadyReserved, 0.0001)

        val nameMatch = BenchScanSuggestionCalculator.suggest(
            storedReagentServerId = null,
            storedReagentName = "dtt",
            storedReagentUnit = "uL",
            stepReagents = stepReagents
        )
        assertTrue(nameMatch.matchesActiveStep)
        assertEquals(502L, nameMatch.matchedStepReagentServerId)
        assertEquals(10.0, nameMatch.quantity, 0.0001)

        val unmatched = BenchScanSuggestionCalculator.suggest(
            storedReagentServerId = 99L,
            storedReagentName = "Acetone",
            storedReagentUnit = "mL",
            stepReagents = stepReagents
        )
        assertFalse(unmatched.matchesActiveStep)
        assertNull(unmatched.matchedStepReagentServerId)
        assertEquals(1.0, unmatched.quantity, 0.0001)
        assertEquals("mL", unmatched.unit)
    }

    @Test
    fun qrLabelSpecsRoundTripThroughParserAndEncodeValidQrMatrix() {
        val deck = CupcakeQRLabelSpec.benchActionDeck()
        assertEquals(CupcakeBenchAction.entries.size, deck.size)
        for ((spec, action) in deck.zip(CupcakeBenchAction.entries)) {
            assertEquals("BENCH ACTION", spec.badge)
            assertEquals(CupcakeScanPayload.BenchAction(action), CupcakeScanPayloadParser.parse(spec.payload))
            val matrix = QRCodeMatrixEncoder.encodeMatrix(spec.payload, 128)
            assertEquals(128, matrix.width)
            assertEquals(128, matrix.height)
            var hasDarkModule = false
            for (y in 0 until matrix.height) {
                for (x in 0 until matrix.width) {
                    if (matrix[x, y]) {
                        hasDarkModule = true
                        break
                    }
                }
                if (hasDarkModule) break
            }
            assertTrue(hasDarkModule)
        }

        val reagentWeb = CupcakeQRLabelSpec.forStoredReagent(
            name = "Trypsin Gold",
            serverId = 77L,
            storageObjectServerId = 12L,
            storageLocationName = "Freezer -80C",
            barcode = "TRY-77",
            quantitySummary = "80 ug",
            serverBaseUrl = "https://lab.example.org/api/v1/",
            mode = CupcakeQRLabelEncodingMode.WEB_SHARE_URL
        )
        assertEquals("https://lab.example.org/#/storage/12?reagentId=77", reagentWeb.payload)
        assertEquals(
            CupcakeScanPayload.StoredReagent(77L, 12L),
            CupcakeScanPayloadParser.parse(reagentWeb.payload)
        )

        val reagentOffline = CupcakeQRLabelSpec.forStoredReagent(
            name = "Trypsin Gold",
            serverId = 77L,
            storageObjectServerId = 12L,
            storageLocationName = "Freezer -80C",
            barcode = "TRY-77",
            quantitySummary = "80 ug",
            serverBaseUrl = "https://lab.example.org/api/v1/",
            mode = CupcakeQRLabelEncodingMode.OFFLINE_CUPCAKE_URI
        )
        assertEquals("cupcake://reagent/77?storage=12", reagentOffline.payload)
        assertEquals(
            CupcakeScanPayload.StoredReagent(77L, 12L),
            CupcakeScanPayloadParser.parse(reagentOffline.payload)
        )

        val storageOffline = CupcakeQRLabelSpec.forStorageLocation(
            name = "Shelf A",
            objectType = "shelf",
            serverId = 19L,
            breadcrumb = "Freezer -80C > Shelf A",
            serverBaseUrl = "https://lab.example.org/api/v1/",
            mode = CupcakeQRLabelEncodingMode.OFFLINE_CUPCAKE_URI
        )
        assertEquals(CupcakeScanPayload.StorageObject(19L), CupcakeScanPayloadParser.parse(storageOffline.payload))

        val instrumentWeb = CupcakeQRLabelSpec.forInstrument(
            name = "Orbitrap Exploris 480",
            serverId = 5L,
            description = "MS Lab 2",
            serverBaseUrl = "https://lab.example.org/api/v1/",
            mode = CupcakeQRLabelEncodingMode.WEB_SHARE_URL
        )
        assertEquals(CupcakeScanPayload.Instrument(5L), CupcakeScanPayloadParser.parse(instrumentWeb.payload))
    }
}
