package info.proteo.cupcakelims.ui.theme

import android.animation.ValueAnimator
import android.app.UiModeManager
import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import info.proteo.cupcakelims.R
import info.proteo.cupcakelims.bench.data.BenchInputConfiguration
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

enum class ProtocolLineSpacing(
    val key: String,
    val label: String,
    val lineHeightMultiplier: Float
) {
    NORMAL("normal", "Normal", 1.0f),
    RELAXED("relaxed", "Relaxed", 1.35f),
    WIDE("wide", "Wide", 1.7f);

    companion object {
        fun fromKey(key: String?): ProtocolLineSpacing =
            entries.firstOrNull { it.key == key } ?: NORMAL
    }
}

val AtkinsonHyperlegibleFontFamily: FontFamily = FontFamily(
    Font(R.font.atkinson_hyperlegible_regular, FontWeight.Normal, FontStyle.Normal),
    Font(R.font.atkinson_hyperlegible_bold, FontWeight.Bold, FontStyle.Normal),
    Font(R.font.atkinson_hyperlegible_italic, FontWeight.Normal, FontStyle.Italic),
    Font(R.font.atkinson_hyperlegible_bold_italic, FontWeight.Bold, FontStyle.Italic)
)

data class ReadingComfortConfig(
    val lineSpacing: ProtocolLineSpacing = ProtocolLineSpacing.NORMAL,
    val useAtkinsonHyperlegible: Boolean = false,
    val useFixedStepTextSize: Boolean = false,
    val fixedStepTextSizeSp: Int = 16,
    val isHighContrast: Boolean = false,
    val animatorsEnabled: Boolean = true,
    val largerTapTargets: Boolean = false
) {
    fun applyToProtocolStyle(
        base: TextStyle,
        overrideFontFamily: FontFamily? = null,
        applyFixedTextSize: Boolean = true
    ): TextStyle {
        val resolvedFontFamily = when {
            overrideFontFamily != null -> overrideFontFamily
            useAtkinsonHyperlegible -> AtkinsonHyperlegibleFontFamily
            else -> base.fontFamily
        }
        val effectiveFixedSize = applyFixedTextSize && useFixedStepTextSize
        val resolvedFontSize = if (effectiveFixedSize) {
            fixedStepTextSizeSp.sp
        } else {
            base.fontSize
        }
        val baseLineHeightSp = when {
            effectiveFixedSize -> fixedStepTextSizeSp * 1.4f
            base.lineHeight.isSpecified -> base.lineHeight.value
            base.fontSize.isSpecified -> base.fontSize.value * 1.4f
            else -> 22.4f
        }
        val resolvedLineHeight = if (lineSpacing == ProtocolLineSpacing.NORMAL && !effectiveFixedSize) {
            base.lineHeight
        } else {
            (baseLineHeightSp * lineSpacing.lineHeightMultiplier).sp
        }
        return base.copy(
            fontFamily = resolvedFontFamily,
            fontSize = resolvedFontSize,
            lineHeight = resolvedLineHeight
        )
    }
}

val LocalReadingComfort = compositionLocalOf { ReadingComfortConfig() }

val LocalBenchInputConfig = compositionLocalOf { BenchInputConfiguration.DEFAULT }

object HighContrastColors {
    val LightPrimary = Color(0xFF003B8E)
    val LightOnPrimary = Color(0xFFFFFFFF)
    val LightPrimaryContainer = Color(0xFFD6E7FF)
    val LightOnPrimaryContainer = Color(0xFF001C47)
    val LightSecondary = Color(0xFF262626)
    val LightOnSecondary = Color(0xFFFFFFFF)
    val LightSecondaryContainer = Color(0xFFE0E0E0)
    val LightOnSecondaryContainer = Color(0xFF000000)
    val LightTertiary = Color(0xFF1F3B4D)
    val LightOnTertiary = Color(0xFFFFFFFF)
    val LightTertiaryContainer = Color(0xFFD6E4EC)
    val LightOnTertiaryContainer = Color(0xFF000000)
    val LightBackground = Color(0xFFFFFFFF)
    val LightSurface = Color(0xFFFFFFFF)
    val LightOnSurface = Color(0xFF000000)
    val LightSurfaceVariant = Color(0xFFEDEDED)
    val LightOnSurfaceVariant = Color(0xFF1A1A1A)
    val LightSurfaceContainerLowest = Color(0xFFFFFFFF)
    val LightSurfaceContainerLow = Color(0xFFF7F7F7)
    val LightSurfaceContainer = Color(0xFFF0F0F0)
    val LightSurfaceContainerHigh = Color(0xFFE8E8E8)
    val LightSurfaceContainerHighest = Color(0xFFE0E0E0)
    val LightError = Color(0xFF9E0B0F)
    val LightOnError = Color(0xFFFFFFFF)
    val LightErrorContainer = Color(0xFFFFDAD6)
    val LightOnErrorContainer = Color(0xFF410002)
    val LightOutline = Color(0xFF000000)
    val LightOutlineVariant = Color(0xFF525252)
    val LightInverseSurface = Color(0xFF121212)
    val LightInverseOnSurface = Color(0xFFFFFFFF)
    val LightInversePrimary = Color(0xFF7CC2FF)
    val LightScrim = Color(0xFF000000)

    val DarkPrimary = Color(0xFF7CC2FF)
    val DarkOnPrimary = Color(0xFF000000)
    val DarkPrimaryContainer = Color(0xFF002E66)
    val DarkOnPrimaryContainer = Color(0xFFFFFFFF)
    val DarkSecondary = Color(0xFFD6D6D6)
    val DarkOnSecondary = Color(0xFF000000)
    val DarkSecondaryContainer = Color(0xFF2B2B2B)
    val DarkOnSecondaryContainer = Color(0xFFFFFFFF)
    val DarkTertiary = Color(0xFF9CD4F0)
    val DarkOnTertiary = Color(0xFF000000)
    val DarkTertiaryContainer = Color(0xFF163242)
    val DarkOnTertiaryContainer = Color(0xFFFFFFFF)
    val DarkBackground = Color(0xFF000000)
    val DarkSurface = Color(0xFF000000)
    val DarkOnSurface = Color(0xFFFFFFFF)
    val DarkSurfaceVariant = Color(0xFF1A1A1A)
    val DarkOnSurfaceVariant = Color(0xFFE8E8E8)
    val DarkSurfaceContainerLowest = Color(0xFF000000)
    val DarkSurfaceContainerLow = Color(0xFF0D0D0D)
    val DarkSurfaceContainer = Color(0xFF141414)
    val DarkSurfaceContainerHigh = Color(0xFF1F1F1F)
    val DarkSurfaceContainerHighest = Color(0xFF2B2B2B)
    val DarkError = Color(0xFFFF7A73)
    val DarkOnError = Color(0xFF000000)
    val DarkErrorContainer = Color(0xFF690005)
    val DarkOnErrorContainer = Color(0xFFFFFFFF)
    val DarkOutline = Color(0xFFFFFFFF)
    val DarkOutlineVariant = Color(0xFFA8A8A8)
    val DarkInverseSurface = Color(0xFFFFFFFF)
    val DarkInverseOnSurface = Color(0xFF000000)
    val DarkInversePrimary = Color(0xFF003B8E)
    val DarkScrim = Color(0xFF000000)

    fun relativeLuminance(color: Color): Double {
        fun linearize(channel: Float): Double {
            val c = channel.toDouble()
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linearize(color.red) + 0.7152 * linearize(color.green) + 0.0722 * linearize(color.blue)
    }

    fun contrastRatio(first: Color, second: Color): Double {
        val l1 = max(relativeLuminance(first), relativeLuminance(second))
        val l2 = min(relativeLuminance(first), relativeLuminance(second))
        return (l1 + 0.05) / (l2 + 0.05)
    }
}

fun isSystemHighContrastEnabled(context: Context): Boolean {
    val highTextContrast = runCatching {
        Settings.Secure.getInt(context.contentResolver, "high_text_contrast_enabled", 0) == 1
    }.getOrDefault(false)
    if (highTextContrast) return true
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        val uiMode = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        val contrast = runCatching { uiMode?.contrast ?: 0f }.getOrDefault(0f)
        if (contrast >= 0.5f) return true
    }
    return false
}

fun areSystemAnimatorsEnabled(context: Context): Boolean {
    val scale = runCatching {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }.getOrDefault(1f)
    return scale > 0f && ValueAnimator.areAnimatorsEnabled()
}
