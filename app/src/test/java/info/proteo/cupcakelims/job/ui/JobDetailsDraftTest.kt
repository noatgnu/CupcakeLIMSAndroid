package info.proteo.cupcakelims.job.ui

import info.proteo.cupcakelims.core.network.NetworkModule
import info.proteo.cupcakelims.job.data.JobAutocompleteFields
import info.proteo.cupcakelims.job.data.JobDetailsDto
import info.proteo.cupcakelims.job.data.fundingJson
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JobDetailsDraftTest {
    private val json = NetworkModule.provideJson()

    @Test
    fun updateNeedsANameAndAPositiveSampleCount() {
        assertNull(JobDetailsDraft(jobName = " ", sampleNumber = "3").toUpdate())
        assertNull(JobDetailsDraft(jobName = "HEp-3", sampleNumber = "0").toUpdate())
        assertNull(JobDetailsDraft(jobName = "HEp-3", sampleNumber = "").toUpdate())
        assertEquals(6, JobDetailsDraft(jobName = " HEp-3 ", sampleNumber = "6").toUpdate()?.sampleNumber)
    }

    @Test
    fun clearedFieldsAreSentAsExplicitNulls() {
        val body = JobDetailsDraft(
            jobName = "HEp-3 D14",
            sampleNumber = "6",
            searchEngine = "MaxQuant",
            searchEngineVersion = " ",
            method = "",
            location = "Orbitrap room"
        ).toUpdate()!!.toJson()
        assertEquals("HEp-3 D14", body["job_name"]!!.jsonPrimitive.content)
        assertEquals(6, body["sample_number"]!!.jsonPrimitive.int)
        assertEquals("MaxQuant", body["search_engine"]!!.jsonPrimitive.content)
        assertEquals(JsonNull, body["search_engine_version"])
        assertEquals(JsonNull, body["method"])
        assertEquals("Orbitrap room", body["location"]!!.jsonPrimitive.content)
    }

    @Test
    fun clearingFundingSendsNulls() {
        val body = fundingJson(null, "CC-12")
        assertEquals(JsonNull, body["funder"])
        assertEquals("CC-12", body["cost_center"]!!.jsonPrimitive.content)
    }

    @Test
    fun autocompleteKeepsSearchEngineNamesWithUnderscores() {
        val fields = json.decodeFromString(
            JobAutocompleteFields.serializer(),
            """{"funders": ["NIH"], "cost_centers": ["CC-12"], "search_engines": {"MS_Fragger": ["4.1", "4.0"], "DIA-NN": []}}"""
        )
        assertEquals(listOf("CC-12"), fields.costCenters)
        assertEquals(listOf("DIA-NN", "MS_Fragger"), fields.searchEngineNames)
        assertEquals(listOf("4.1", "4.0"), fields.versionsFor(" ms_fragger"))
        assertTrue(fields.versionsFor("Unknown").isEmpty())
    }

    @Test
    fun detailsSeedTheDraft() {
        val details = json.decodeFromString(
            JobDetailsDto.serializer(),
            """{"id": 42, "job_name": "HEp-3 D14", "sample_number": 6, "search_engine": "MaxQuant", "search_engine_version": null, "method": "DDA", "location": null, "can_edit": true, "status": "draft"}"""
        )
        val draft = JobDetailsDraft.from(details)
        assertEquals("6", draft.sampleNumber)
        assertEquals("", draft.searchEngineVersion)
        assertTrue(details.canEdit)
        assertEquals(draft.toUpdate(), JobDetailsDraft.from(details).toUpdate())
    }
}
