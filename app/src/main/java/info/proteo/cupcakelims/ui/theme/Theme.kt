package info.proteo.cupcakelims.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = CupcakeBlueDark,
    onPrimary = CupcakeOnBlueDark,
    primaryContainer = CupcakeBlueDarkContainer,
    secondary = CupcakeGreyDark
)

private val LightColorScheme = lightColorScheme(
    primary = CupcakeBlueLight,
    onPrimary = Color.White,
    primaryContainer = CupcakeBlueLightContainer,
    secondary = CupcakeGreyLight
)

private val HighContrastDarkColorScheme = darkColorScheme(
    primary = HighContrastColors.DarkPrimary,
    onPrimary = HighContrastColors.DarkOnPrimary,
    primaryContainer = HighContrastColors.DarkPrimaryContainer,
    onPrimaryContainer = HighContrastColors.DarkOnPrimaryContainer,
    inversePrimary = HighContrastColors.DarkInversePrimary,
    secondary = HighContrastColors.DarkSecondary,
    onSecondary = HighContrastColors.DarkOnSecondary,
    secondaryContainer = HighContrastColors.DarkSecondaryContainer,
    onSecondaryContainer = HighContrastColors.DarkOnSecondaryContainer,
    tertiary = HighContrastColors.DarkTertiary,
    onTertiary = HighContrastColors.DarkOnTertiary,
    tertiaryContainer = HighContrastColors.DarkTertiaryContainer,
    onTertiaryContainer = HighContrastColors.DarkOnTertiaryContainer,
    background = HighContrastColors.DarkBackground,
    onBackground = HighContrastColors.DarkOnSurface,
    surface = HighContrastColors.DarkSurface,
    onSurface = HighContrastColors.DarkOnSurface,
    surfaceVariant = HighContrastColors.DarkSurfaceVariant,
    onSurfaceVariant = HighContrastColors.DarkOnSurfaceVariant,
    surfaceTint = HighContrastColors.DarkPrimary,
    inverseSurface = HighContrastColors.DarkInverseSurface,
    inverseOnSurface = HighContrastColors.DarkInverseOnSurface,
    error = HighContrastColors.DarkError,
    onError = HighContrastColors.DarkOnError,
    errorContainer = HighContrastColors.DarkErrorContainer,
    onErrorContainer = HighContrastColors.DarkOnErrorContainer,
    outline = HighContrastColors.DarkOutline,
    outlineVariant = HighContrastColors.DarkOutlineVariant,
    scrim = HighContrastColors.DarkScrim,
    surfaceBright = HighContrastColors.DarkSurfaceContainerHighest,
    surfaceDim = HighContrastColors.DarkSurfaceContainerLowest,
    surfaceContainerLowest = HighContrastColors.DarkSurfaceContainerLowest,
    surfaceContainerLow = HighContrastColors.DarkSurfaceContainerLow,
    surfaceContainer = HighContrastColors.DarkSurfaceContainer,
    surfaceContainerHigh = HighContrastColors.DarkSurfaceContainerHigh,
    surfaceContainerHighest = HighContrastColors.DarkSurfaceContainerHighest
)

private val HighContrastLightColorScheme = lightColorScheme(
    primary = HighContrastColors.LightPrimary,
    onPrimary = HighContrastColors.LightOnPrimary,
    primaryContainer = HighContrastColors.LightPrimaryContainer,
    onPrimaryContainer = HighContrastColors.LightOnPrimaryContainer,
    inversePrimary = HighContrastColors.LightInversePrimary,
    secondary = HighContrastColors.LightSecondary,
    onSecondary = HighContrastColors.LightOnSecondary,
    secondaryContainer = HighContrastColors.LightSecondaryContainer,
    onSecondaryContainer = HighContrastColors.LightOnSecondaryContainer,
    tertiary = HighContrastColors.LightTertiary,
    onTertiary = HighContrastColors.LightOnTertiary,
    tertiaryContainer = HighContrastColors.LightTertiaryContainer,
    onTertiaryContainer = HighContrastColors.LightOnTertiaryContainer,
    background = HighContrastColors.LightBackground,
    onBackground = HighContrastColors.LightOnSurface,
    surface = HighContrastColors.LightSurface,
    onSurface = HighContrastColors.LightOnSurface,
    surfaceVariant = HighContrastColors.LightSurfaceVariant,
    onSurfaceVariant = HighContrastColors.LightOnSurfaceVariant,
    surfaceTint = HighContrastColors.LightPrimary,
    inverseSurface = HighContrastColors.LightInverseSurface,
    inverseOnSurface = HighContrastColors.LightInverseOnSurface,
    error = HighContrastColors.LightError,
    onError = HighContrastColors.LightOnError,
    errorContainer = HighContrastColors.LightErrorContainer,
    onErrorContainer = HighContrastColors.LightOnErrorContainer,
    outline = HighContrastColors.LightOutline,
    outlineVariant = HighContrastColors.LightOutlineVariant,
    scrim = HighContrastColors.LightScrim,
    surfaceBright = HighContrastColors.LightSurfaceContainerLowest,
    surfaceDim = HighContrastColors.LightSurfaceContainerHighest,
    surfaceContainerLowest = HighContrastColors.LightSurfaceContainerLowest,
    surfaceContainerLow = HighContrastColors.LightSurfaceContainerLow,
    surfaceContainer = HighContrastColors.LightSurfaceContainer,
    surfaceContainerHigh = HighContrastColors.LightSurfaceContainerHigh,
    surfaceContainerHighest = HighContrastColors.LightSurfaceContainerHighest
)

@Composable
fun CupcakeLIMSTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    highContrast: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        highContrast && darkTheme -> HighContrastDarkColorScheme
        highContrast -> HighContrastLightColorScheme
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}