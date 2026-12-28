package info.proteo.cupcakelims.metadata.data

import info.proteo.cupcakelims.asynctask.data.MetadataExportRequestDto
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.boolean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SdrfAnnotationToolTest {
    private val json = Json {
        explicitNulls = false
        namingStrategy = JsonNamingStrategy.SnakeCase
    }

    @Test
    fun `exporting with the app named turns the older tool metadata column into the annotation tool`() {
        val raw = javaClass.classLoader!!.getResourceAsStream("PXD019185_PXD018883.sdrf.tsv")!!
            .bufferedReader().use { it.readText() }
        val doc = LocalSdrfTsvCodec.parse(raw, "PXD019185_PXD018883")
        val tool = SdrfAnnotationTool.value("1.1")

        val named = LocalSdrfTsvCodec.parse(LocalSdrfTsvCodec.write(doc, tool), "named")
        val toolColumns = named.columns.filter { it.name.equals(SdrfAnnotationTool.HEADER, ignoreCase = true) }

        assertEquals(1, toolColumns.size)
        assertEquals(setOf(tool), toolColumns[0].resolvedValues(named.sampleCount).values.toSet())
        assertEquals(doc.columns.size, named.columns.size)
        assertFalse(named.columns.any { it.name.equals("comment[tool metadata]", ignoreCase = true) })
        assertTrue(Regex("""^[\w-]+ v[\d.]+[\w.-]*$""").matches(tool))
    }

    @Test
    fun `without a tool column one is added before the factor values`() {
        val doc = LocalSdrfTsvCodec.parse(
            "source name\tcomment[data file]\tfactor value[disease]\ns1\ta.raw\tnormal\n", "Factors"
        )
        assertEquals(
            "source name\tcomment[data file]\tcomment[sdrf annotation tool]\tfactor value[disease]\n" +
                "s1\ta.raw\tcupcake-android v1.1\tnormal\n",
            LocalSdrfTsvCodec.write(doc, "cupcake-android v1.1")
        )
        assertEquals("cupcake-android v0", SdrfAnnotationTool.value("build 7"))
    }

    @Test
    fun `both names leave a single column`() {
        val rows = listOf(
            listOf("source name", "comment[tool metadata]", "comment[sdrf annotation tool]"),
            listOf("s1", "lesSDRF v0.1.0", "manual curation")
        )
        assertEquals(
            listOf(listOf("source name", "comment[sdrf annotation tool]"), listOf("s1", "cupcake-android v1.1")),
            SdrfAnnotationTool.applied("cupcake-android v1.1", rows)
        )
    }

    @Test
    fun `the export request names the app only when asked`() {
        val plain = json.encodeToJsonElement(MetadataExportRequestDto.serializer(), MetadataExportRequestDto(3, listOf(1), 5)).jsonObject
        assertFalse(plain.containsKey("annotation_tool"))
        assertFalse(plain["include_annotation_tool"]?.jsonPrimitive?.boolean ?: false)

        val named = json.encodeToJsonElement(
            MetadataExportRequestDto.serializer(),
            MetadataExportRequestDto(3, listOf(1), 5, includeAnnotationTool = true, annotationTool = "cupcake-android v1.1")
        ).jsonObject
        assertTrue(named["include_annotation_tool"]!!.jsonPrimitive.boolean)
        assertEquals("cupcake-android v1.1", named["annotation_tool"]!!.jsonPrimitive.content)
    }
}
