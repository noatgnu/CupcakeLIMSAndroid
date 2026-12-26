package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.data.db.InstanceMetadataEntity
import info.proteo.cupcakelims.metadata.data.CachedMetadataTableEntity
import info.proteo.cupcakelims.metadata.data.FavouriteMetadataOptionEntity
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import info.proteo.cupcakelims.metadata.data.MetadataTableDto
import info.proteo.cupcakelims.protocol.data.ProtocolRatingEntity
import info.proteo.cupcakelims.session.data.StepVariationEntity
import java.util.UUID
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class PortableMetadataAndAuxRecordsV1Test {
    @Test
    fun folderNoteAuthorDecodesAndABadAuthorIdIsRejected() {
        val id = UUID.randomUUID().toString()
        val base = """{"id":"$id","sourceServerId":"9","folderServerId":"5","text":"Lane 3 smeared","type":"text","transcribed":false"""
        val authored = PortableFolderAnnotationRecordV1.decode("""$base,"createdByServerId":"4","createdByUsername":"john.doe"}""")
        assertEquals("4", authored.createdByServerId)
        assertEquals("john.doe", authored.createdByUsername)
        assertNull(PortableFolderAnnotationRecordV1.decode("$base}").createdByServerId)
        assertThrows(IllegalArgumentException::class.java) {
            PortableFolderAnnotationRecordV1.decode("""$base,"createdByServerId":"0"}""")
        }
    }


    @Test
    fun metadataTableExportsSyncedAndOfflineNegativeColumnsAndOmitsShareToken() {
        val dto = MetadataTableDto(
            id = 70L,
            name = "Cohort SDRF",
            sampleCount = 12,
            canEdit = true,
            shareToken = "secret-share-token-must-not-export",
            columns = listOf(
                MetadataColumnDto(id = -1L, name = "treatment", type = "factor_value", columnPosition = 1, value = "DMSO"),
                MetadataColumnDto(id = 701L, name = "organism", displayName = "Organism", type = "characteristics", columnPosition = 0, value = "Homo sapiens")
            )
        )
        val record = PortableMetadataTableRecordV1.from(
            CachedMetadataTableEntity(
                cacheKey = "table:70",
                tableId = 70L,
                payloadJson = Json.encodeToString(dto)
            )
        )
        val encoded = Json.encodeToString(record)
        assertFalse(encoded.contains("secret-share-token"))
        val decoded = PortableMetadataTableRecordV1.decode(encoded)
        assertEquals(record, decoded)
        assertEquals(2, decoded.columns.size)
        assertEquals("701", decoded.columns[0].sourceServerId)
        assertNull(decoded.columns[0].localTempColumnId)
        assertNull(decoded.columns[1].sourceServerId)
        assertEquals("-1", decoded.columns[1].localTempColumnId)
    }

    @Test
    fun stepVariationExportsWithTheAppleIdAndRoundTrips() {
        val record = PortableStepVariationRecordV1.from(
            entity = StepVariationEntity(
                serverId = 42,
                stepServerId = 7,
                sessionServerId = 48,
                variationDescription = "Shaken at 200 rpm instead of 180",
                variationDuration = 5_400
            ),
            resolvedStepId = "11111111-0002-4000-8000-000000070002"
        )
        assertEquals("22b3bc4a-7593-3109-9cfa-2b4972c3d206", record.id)
        assertEquals("48", record.sessionServerId)
        assertNull(record.sessionId)
        assertEquals(record, PortableStepVariationRecordV1.decode(Json.encodeToString(record)))
        assertThrows(IllegalArgumentException::class.java) {
            PortableStepVariationRecordV1.from(
                StepVariationEntity(serverId = 43, stepServerId = 7, sessionServerId = null, variationDescription = "x", variationDuration = -1)
            )
        }
    }

    @Test
    fun favouritesRatingsProvenanceAndAppleOnlyMetadataRecordsRoundTrip() {
        val groupId = PortableLabGroupRecordV1.localId(10L)
        val fav = PortableFavouriteMetadataOptionRecordV1.from(
            FavouriteMetadataOptionEntity(
                clientId = UUID.randomUUID().toString(),
                serverId = 81L,
                name = "organism",
                type = "characteristics",
                value = "Homo sapiens",
                labGroupId = 10L,
                labGroupName = "Proteomics",
                isGlobal = false
            ),
            resolvedLabGroupId = groupId
        )
        assertEquals(fav, PortableFavouriteMetadataOptionRecordV1.decode(Json.encodeToString(fav)))

        val protoId = UUID.randomUUID().toString()
        val rating = PortableProtocolRatingRecordV1.from(
            ProtocolRatingEntity(protocolServerId = 12L, serverId = 83L, complexityRating = 4, durationRating = 3),
            resolvedProtocolId = protoId
        )
        assertEquals(rating, PortableProtocolRatingRecordV1.decode(Json.encodeToString(rating)))

        val prov = PortableNotebookProvenanceRecordV1.from(
            InstanceMetadataEntity(
                currentUserId = 5L,
                isStaff = true,
                baseUrlString = "https://cupcake.example.org",
                username = "researcher"
            )
        )
        assertEquals(prov, PortableNotebookProvenanceRecordV1.decode(Json.encodeToString(prov)))

        val pool = PortableSamplePoolRecordV1.decode(
            """{"id":"${UUID.randomUUID()}","sourceServerId":"82","metadataTableServerId":"70","poolName":"Ref Pool","pooledOnlySamples":[1,2],"pooledAndIndependentSamples":[3],"isReference":true,"totalSamples":3}"""
        )
        assertEquals("Ref Pool", pool.poolName)

        val variation = PortableStepVariationRecordV1.decode(
            """{"id":"${UUID.randomUUID()}","sourceServerId":"84","stepServerId":"101","description":"30 min","durationSeconds":1800}"""
        )
        assertEquals(1800, variation.durationSeconds)
    }
}
