package info.proteo.cupcakelims.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingComfortTest {

    @Test
    fun protocolLineSpacingFromKeyAndMultipliers() {
        assertEquals(ProtocolLineSpacing.NORMAL, ProtocolLineSpacing.fromKey(null))
        assertEquals(ProtocolLineSpacing.NORMAL, ProtocolLineSpacing.fromKey("unknown"))
        assertEquals(ProtocolLineSpacing.RELAXED, ProtocolLineSpacing.fromKey("relaxed"))
        assertEquals(ProtocolLineSpacing.WIDE, ProtocolLineSpacing.fromKey("wide"))
        assertTrue(ProtocolLineSpacing.RELAXED.lineHeightMultiplier > ProtocolLineSpacing.NORMAL.lineHeightMultiplier)
        assertTrue(ProtocolLineSpacing.WIDE.lineHeightMultiplier > ProtocolLineSpacing.RELAXED.lineHeightMultiplier)
    }

    @Test
    fun readingComfortAppliesLineSpacingFixedSizeAndFontOverride() {
        val base = TextStyle(fontSize = 16.sp, lineHeight = 22.sp)
        val config = ReadingComfortConfig(
            lineSpacing = ProtocolLineSpacing.WIDE,
            useAtkinsonHyperlegible = true,
            useFixedStepTextSize = true,
            fixedStepTextSizeSp = 20
        )
        val styled = config.applyToProtocolStyle(base, overrideFontFamily = FontFamily.SansSerif)
        assertEquals(FontFamily.SansSerif, styled.fontFamily)
        assertEquals(20.sp, styled.fontSize)
        assertEquals((20f * 1.4f * ProtocolLineSpacing.WIDE.lineHeightMultiplier).sp, styled.lineHeight)
    }

    @Test
    fun benchModePreservesBaseFontSizeWhileApplyingFontAndLineSpacing() {
        val base = TextStyle(fontSize = 24.sp, lineHeight = 32.sp)
        val config = ReadingComfortConfig(
            lineSpacing = ProtocolLineSpacing.RELAXED,
            useAtkinsonHyperlegible = true,
            useFixedStepTextSize = true,
            fixedStepTextSizeSp = 14
        )
        val styled = config.applyToProtocolStyle(
            base = base,
            overrideFontFamily = FontFamily.SansSerif,
            applyFixedTextSize = false
        )
        assertEquals(FontFamily.SansSerif, styled.fontFamily)
        assertEquals(24.sp, styled.fontSize)
        assertEquals((32f * ProtocolLineSpacing.RELAXED.lineHeightMultiplier).sp, styled.lineHeight)
    }

    @Test
    fun highContrastColorPairsReachAtLeastSevenToOne() {
        assertTrue(HighContrastColors.contrastRatio(HighContrastColors.LightOnPrimary, HighContrastColors.LightPrimary) >= 7.0)
        assertTrue(HighContrastColors.contrastRatio(HighContrastColors.DarkOnPrimary, HighContrastColors.DarkPrimary) >= 7.0)
        assertTrue(HighContrastColors.contrastRatio(HighContrastColors.LightOnPrimaryContainer, HighContrastColors.LightPrimaryContainer) >= 7.0)
        assertTrue(HighContrastColors.contrastRatio(HighContrastColors.DarkOnPrimaryContainer, HighContrastColors.DarkPrimaryContainer) >= 7.0)
        assertTrue(HighContrastColors.contrastRatio(HighContrastColors.LightOnSecondary, HighContrastColors.LightSecondary) >= 7.0)
        assertTrue(HighContrastColors.contrastRatio(HighContrastColors.DarkOnSecondary, HighContrastColors.DarkSecondary) >= 7.0)
        assertTrue(HighContrastColors.contrastRatio(HighContrastColors.LightOnSecondaryContainer, HighContrastColors.LightSecondaryContainer) >= 7.0)
        assertTrue(HighContrastColors.contrastRatio(HighContrastColors.DarkOnSecondaryContainer, HighContrastColors.DarkSecondaryContainer) >= 7.0)
        assertTrue(HighContrastColors.contrastRatio(HighContrastColors.LightOnTertiary, HighContrastColors.LightTertiary) >= 7.0)
        assertTrue(HighContrastColors.contrastRatio(HighContrastColors.DarkOnTertiary, HighContrastColors.DarkTertiary) >= 7.0)
        assertTrue(HighContrastColors.contrastRatio(HighContrastColors.LightOnTertiaryContainer, HighContrastColors.LightTertiaryContainer) >= 7.0)
        assertTrue(HighContrastColors.contrastRatio(HighContrastColors.DarkOnTertiaryContainer, HighContrastColors.DarkTertiaryContainer) >= 7.0)
        assertTrue(HighContrastColors.contrastRatio(HighContrastColors.LightOnSurface, HighContrastColors.LightSurface) >= 7.0)
        assertTrue(HighContrastColors.contrastRatio(HighContrastColors.DarkOnSurface, HighContrastColors.DarkSurface) >= 7.0)
        assertTrue(HighContrastColors.contrastRatio(HighContrastColors.LightOnSurface, HighContrastColors.LightSurfaceContainerHighest) >= 7.0)
        assertTrue(HighContrastColors.contrastRatio(HighContrastColors.DarkOnSurface, HighContrastColors.DarkSurfaceContainerHighest) >= 7.0)
        assertTrue(HighContrastColors.contrastRatio(HighContrastColors.LightOnSurfaceVariant, HighContrastColors.LightSurface) >= 7.0)
        assertTrue(HighContrastColors.contrastRatio(HighContrastColors.DarkOnSurfaceVariant, HighContrastColors.DarkSurface) >= 7.0)
        assertTrue(HighContrastColors.contrastRatio(HighContrastColors.LightOnError, HighContrastColors.LightError) >= 7.0)
        assertTrue(HighContrastColors.contrastRatio(HighContrastColors.DarkOnError, HighContrastColors.DarkError) >= 7.0)
        assertTrue(HighContrastColors.contrastRatio(HighContrastColors.LightOnErrorContainer, HighContrastColors.LightErrorContainer) >= 7.0)
        assertTrue(HighContrastColors.contrastRatio(HighContrastColors.DarkOnErrorContainer, HighContrastColors.DarkErrorContainer) >= 7.0)
        assertTrue(HighContrastColors.contrastRatio(HighContrastColors.LightInverseOnSurface, HighContrastColors.LightInverseSurface) >= 7.0)
        assertTrue(HighContrastColors.contrastRatio(HighContrastColors.DarkInverseOnSurface, HighContrastColors.DarkInverseSurface) >= 7.0)
    }
}
