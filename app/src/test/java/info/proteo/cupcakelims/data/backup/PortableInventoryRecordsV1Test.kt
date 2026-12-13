package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.storage.data.ReagentActionEntity
import info.proteo.cupcakelims.storage.data.StorageLocationEntity
import info.proteo.cupcakelims.storage.data.StoredReagentEntity
import java.util.UUID
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PortableInventoryRecordsV1Test {

    @Test
    fun storageObjectParsesCsvAndUsesDeterministicUuidV3() {
        val parentId = PortableStorageObjectRecordV1.localId(100L)
        val expected = UUID.nameUUIDFromBytes("cupcake:portable:v1:storage-object:100".encodeToByteArray()).toString()
        assertEquals(expected, parentId)

        val record = PortableStorageObjectRecordV1.from(
            StorageLocationEntity(
                serverId = 101L,
                name = "Shelf 2",
                objectType = "shelf",
                description = "Top rack",
                parentId = 100L,
                parentName = "Freezer A",
                canDelete = true,
                userUsername = "researcher",
                accessLabGroupsCsv = "10, 11"
            ),
            resolvedParentId = parentId
        )
        val decoded = PortableStorageObjectRecordV1.decode(Json.encodeToString(record))
        assertEquals(record, decoded)
        assertEquals(listOf("10", "11"), decoded.accessLabGroupServerIds)
        assertEquals(parentId, decoded.parentStorageObjectId)

        assertThrows(IllegalArgumentException::class.java) {
            PortableStorageObjectRecordV1.from(
                StorageLocationEntity(serverId = 102L, name = "Bad", accessLabGroupsCsv = "0")
            )
        }
    }

    @Test
    fun storedReagentAndActionRoundTripAndRejectNonFiniteQuantities() {
        val storageId = PortableStorageObjectRecordV1.localId(101L)
        val storedId = UUID.randomUUID().toString()
        val stored = PortableStoredReagentRecordV1.from(
            StoredReagentEntity(
                clientId = storedId,
                serverId = 200L,
                storageLocationServerId = 101L,
                reagentServerId = 20L,
                reagentName = "RIPA Buffer",
                reagentUnit = "mL",
                quantity = 500.0,
                currentQuantity = 450.0,
                molecularWeight = 120.5,
                notes = "Keep cold",
                barcode = "RIPA-001",
                shareable = true,
                accessAll = false,
                accessUsersCsv = "3",
                accessLabGroupsCsv = "10",
                expirationDate = "2027-06-30",
                lowStockThreshold = 50.0,
                notifyOnLowStock = true,
                metadataTableId = 55L,
                createdAt = 1_733_678_400_000L
            ),
            resolvedStorageObjectId = storageId
        )
        val decodedStored = PortableStoredReagentRecordV1.decode(Json.encodeToString(stored))
        assertEquals(stored, decodedStored)
        assertEquals(listOf("3"), decodedStored.accessUserServerIds)
        assertEquals(listOf("10"), decodedStored.accessLabGroupServerIds)

        val action = PortableReagentActionRecordV1.from(
            ReagentActionEntity(
                clientId = UUID.randomUUID().toString(),
                serverId = 300L,
                storedReagentClientId = storedId,
                actionType = "reserve",
                quantity = 50.0,
                notes = "Step 1 lysis",
                sessionServerId = 1L,
                stepServerId = 2L,
                stepReagentServerId = 3L,
                createdAt = 1_733_678_500_000L
            )
        )
        val decodedAction = PortableReagentActionRecordV1.decode(Json.encodeToString(action))
        assertEquals(action, decodedAction)

        assertThrows(IllegalArgumentException::class.java) {
            PortableStoredReagentRecordV1.from(
                StoredReagentEntity(
                    clientId = storedId,
                    storageLocationServerId = 101L,
                    reagentName = "Bad",
                    reagentUnit = "mL",
                    quantity = Double.NaN,
                    createdAt = 1L
                )
            )
        }
    }

    @Test
    fun decodesAppleStoredReagentAnnotationAndSubscriptionRecords() {
        val storedId = UUID.randomUUID().toString()
        val annotationJson = """{"id":"${UUID.randomUUID()}","sourceServerId":"400","storedReagentId":"$storedId","storedReagentServerId":"200","folderServerId":"9","folderName":"MSDS","text":"Safety sheet","type":"text","scratched":false}"""
        val annotation = PortableStoredReagentAnnotationRecordV1.decode(annotationJson)
        assertEquals("MSDS", annotation.folderName)

        val subJson = """{"id":"${UUID.randomUUID()}","sourceServerId":"500","storedReagentId":"$storedId","storedReagentServerId":"200","notifyOnLowStock":true,"notifyOnExpiry":true}"""
        val sub = PortableReagentSubscriptionRecordV1.decode(subJson)
        assertEquals("500", sub.sourceServerId)
    }
}
