package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

private val DarkProStudioColorScheme = darkColorScheme(
    primary = OpticalCyan,
    onPrimary = OnOpticalCyan,
    primaryContainer = OpticalCyanContainer,
    onPrimaryContainer = OpticalCyan,
    secondary = StudioAmber,
    onSecondary = OnStudioAmber,
    secondaryContainer = StudioAmberContainer,
    onSecondaryContainer = StudioAmber,
    tertiary = EmeraldLock,
    onTertiary = OnEmerald,
    tertiaryContainer = EmeraldContainer,
    onTertiaryContainer = EmeraldLock,
    background = ObsidianCanvas,
    onBackground = StudioWhite,
    surface = SlateGraphite,
    onSurface = StudioWhite,
    surfaceVariant = ElevatedCarbon,
    onSurfaceVariant = CoolSteel,
    surfaceContainerLowest = ObsidianCanvas,
    surfaceContainerLow = SlateGraphite,
    surfaceContainer = ElevatedCarbon,
    surfaceContainerHigh = HighGraphite,
    surfaceContainerHighest = HighGraphite,
    outline = StudioOutline,
    outlineVariant = StudioOutlineSubtle,
    error = OpticalCrimson,
    onError = StudioWhite,
    errorContainer = CrimsonContainer,
    onErrorContainer = OpticalCrimson
)

val StudioShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun PdfScannerTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = DarkProStudioColorScheme,
        typography = Typography,
        shapes = StudioShapes,
        content = content
    )
}
