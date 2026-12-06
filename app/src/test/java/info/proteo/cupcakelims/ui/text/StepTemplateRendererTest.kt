package info.proteo.cupcakelims.ui.text

import info.proteo.cupcakelims.protocol.data.StepReagentEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StepTemplateRendererTest {
    private val reagents = listOf(
        StepReagentEntity(
            clientId = "r1",
            serverId = 1L,
            stepClientId = "s1",
            reagentName = "RIPA Buffer",
            reagentUnit = "uL",
            quantity = 200.0,
            scalable = true,
            scalableFactor = 1.5
        )
    )

    @Test
    fun substitutesAllWebUiTemplateTokensInPlainText() {
        val html = "<style>p.p1 {margin: 0px;}</style><p>Add %1.quantity% %1.unit% (scaled: %1.scaled_quantity% %1.unit%) of <b>%1.name%</b>.</p>"
        val plain = StepTemplateRenderer.renderPlainText(html, reagents)
        assertEquals("Add 200 uL (scaled: 300 uL) of RIPA Buffer.", plain)
    }

    @Test
    fun appliesScalingFactorAndSemanticSpansInAnnotatedRendering() {
        val html = "<p>Add %1.scaled_quantity% %1.unit% of %1.name% (%1.quantity% base).</p>"
        val annotated = StepTemplateRenderer.renderAnnotated(html, reagents, scalingFactor = 2.0)
        assertTrue(annotated.text.contains("600"))
        assertTrue(annotated.text.contains("uL"))
        assertTrue(annotated.text.contains("RIPA Buffer"))
        assertTrue(annotated.text.contains("200"))
        assertTrue(annotated.spanStyles.size >= 4)
    }
}
