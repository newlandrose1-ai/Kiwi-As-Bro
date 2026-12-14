package nz.kiwivoicepad.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class KiwiVoiceExtendedColors(
    val scrim: Color,
    val transcriptSurface: Color,
    val confidenceUnderline: Color,
    val confidenceHighlight: Color,
    val listeningHalo: Color,
    val waveformInactive: Color,
)

private val LightColorScheme = lightColorScheme(
    primary = LightPrimaryAccent,
    onPrimary = LightOnPrimaryAccent,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightOnSurfaceVariant,
    onSecondary = LightSurface,
    secondaryContainer = LightSurfaceContainer,
    onSecondaryContainer = LightOnSurface,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceContainer,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkPrimaryAccent,
    onPrimary = DarkOnPrimaryAccent,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkOnSurfaceVariant,
    onSecondary = DarkSurface,
    secondaryContainer = DarkSurfaceContainer,
    onSecondaryContainer = DarkOnSurface,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceContainer,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = DarkSurface,
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
)

private val LightExtendedColors = KiwiVoiceExtendedColors(
    scrim = LightScrim,
    transcriptSurface = LightSurfaceContainerLow,
    confidenceUnderline = LightConfidenceUnderline,
    confidenceHighlight = LightConfidenceHighlight,
    listeningHalo = LightListeningHalo,
    waveformInactive = LightWaveformInactive,
)

private val DarkExtendedColors = KiwiVoiceExtendedColors(
    scrim = DarkScrim,
    transcriptSurface = DarkSurfaceContainerLow,
    confidenceUnderline = DarkConfidenceUnderline,
    confidenceHighlight = DarkConfidenceHighlight,
    listeningHalo = DarkListeningHalo,
    waveformInactive = DarkWaveformInactive,
)

private val LocalKiwiVoiceExtendedColors = staticCompositionLocalOf { LightExtendedColors }

object KiwiVoiceTheme {
    val extendedColors: KiwiVoiceExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalKiwiVoiceExtendedColors.current
}

@Composable
fun KiwiVoicePadTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(LocalKiwiVoiceExtendedColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = KiwiVoiceTypography,
            content = content,
        )
    }
}
