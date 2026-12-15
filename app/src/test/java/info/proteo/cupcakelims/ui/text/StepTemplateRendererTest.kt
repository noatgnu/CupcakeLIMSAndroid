package info.proteo.cupcakelims.ui.text

import info.proteo.cupcakelims.protocol.data.StepReagentEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun substitutesClientIdTokensOfflineAndScales() {
        val id = "22222222-0002-4000-8000-000000000005"
        val offlineReagent = StepReagentEntity(
            clientId = id,
            serverId = null,
            stepClientId = "s1",
            reagentName = "His-MST3 protein",
            reagentUnit = "mg",
            quantity = 4.0,
            scalable = true,
            scalableFactor = 2.0
        )
        val html = "<p>Mix %$id.scaled_quantity% %$id.unit% of %$id.name% (base %$id.quantity%).</p>"
        val plain = StepTemplateRenderer.renderPlainText(html, listOf(offlineReagent))
        assertEquals("Mix 8 mg of His-MST3 protein (base 4).", plain)
        val annotated = StepTemplateRenderer.renderAnnotated(html, listOf(offlineReagent))
        assertTrue(annotated.text.contains("8"))
        assertTrue(annotated.text.contains("His-MST3 protein"))
        assertTrue(annotated.spanStyles.size >= 4)
    }

    @Test
    fun marksTokensWhoseStepReagentIsGoneAsMissing() {
        val html = "<p>Add %1.quantity% of %1.name% then %77.name% and %0d3e8a52-1c2b-4f5e-9a7b-123456789abc.unit%, keep 50%.</p>"
        assertEquals(
            "Add 200 of RIPA Buffer then [missing reagent] and [missing reagent], keep 50%.",
            StepTemplateRenderer.renderPlainText(html, reagents)
        )
        val annotated = StepTemplateRenderer.renderAnnotated("<p>%77.name% and %78.unit%</p>", emptyList())
        assertEquals("\u00A0Missing reagent\u00A0 and \u00A0Missing reagent\u00A0", annotated.text)
        assertEquals(2, annotated.spanStyles.count { it.item.fontWeight != null })
        assertTrue(StepTemplateRenderer.hasUnresolvedTokens(html, reagents))
        assertFalse(StepTemplateRenderer.hasUnresolvedTokens("<p>Add %1.name% at 50%.</p>", reagents))
        assertFalse(StepTemplateRenderer.hasUnresolvedTokens("Already [missing reagent] text", emptyList()))
        assertEquals(listOf(77L, 88L), StepTemplateRenderer.unresolvedTokenServerIds("$html %88.unit% %77.quantity%", reagents))
    }
}
