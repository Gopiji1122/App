package com.offlinepdf.studio.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class AppAccentColor(
    val key: String,
    val label: String,
    val lightPrimary: Color,
    val darkPrimary: Color,
    val lightContainer: Color,
    val darkContainer: Color,
    val amoledContainer: Color
) {
    COBALT(
        key = "COBALT",
        label = "Cobalt Blue",
        lightPrimary = Color(0xFF1D6CE0),
        darkPrimary = Color(0xFF2B84F6),
        lightContainer = Color(0xFFDCEAFE),
        darkContainer = Color(0xFF132E57),
        amoledContainer = Color(0xFF112647)
    ),
    CRIMSON(
        key = "CRIMSON",
        label = "Crimson Red",
        lightPrimary = Color(0xFFD32F2F),
        darkPrimary = Color(0xFFEF4444),
        lightContainer = Color(0xFFFFDAD6),
        darkContainer = Color(0xFF5C1519),
        amoledContainer = Color(0xFF3B1214)
    ),
    EMERALD(
        key = "EMERALD",
        label = "Emerald",
        lightPrimary = Color(0xFF059669),
        darkPrimary = Color(0xFF10B981),
        lightContainer = Color(0xFFD1FAE5),
        darkContainer = Color(0xFF0C3B2E),
        amoledContainer = Color(0xFF092B21)
    ),
    VIOLET(
        key = "VIOLET",
        label = "Royal Violet",
        lightPrimary = Color(0xFF7C3AED),
        darkPrimary = Color(0xFF8B5CF6),
        lightContainer = Color(0xFFEDE9FE),
        darkContainer = Color(0xFF2E1A5E),
        amoledContainer = Color(0xFF231447)
    ),
    AMBER(
        key = "AMBER",
        label = "Amber Gold",
        lightPrimary = Color(0xFFD97706),
        darkPrimary = Color(0xFFF59E0B),
        lightContainer = Color(0xFFFEF3C7),
        darkContainer = Color(0xFF4A2E07),
        amoledContainer = Color(0xFF382205)
    );

    companion object {
        fun fromKey(key: String?): AppAccentColor =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: COBALT
    }
}

private fun buildLightColors(accent: AppAccentColor) = lightColorScheme(
    primary = accent.lightPrimary,
    onPrimary = Color.White,
    primaryContainer = accent.lightContainer,
    onPrimaryContainer = Color(0xFF0F172A),
    secondary = Color(0xFF334155),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2E8F0),
    onSecondaryContainer = Color(0xFF0F172A),
    tertiary = accent.lightPrimary,
    onTertiary = Color.White,
    tertiaryContainer = accent.lightContainer,
    onTertiaryContainer = Color(0xFF0F172A),
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0)
)

private fun buildDarkColors(accent: AppAccentColor) = darkColorScheme(
    primary = accent.darkPrimary,
    onPrimary = Color.White,
    primaryContainer = accent.darkContainer,
    onPrimaryContainer = Color(0xFFF1F5F9),
    secondary = Color(0xFFCBD5E1),
    onSecondary = Color(0xFF1E293B),
    secondaryContainer = Color(0xFF1E293B),
    onSecondaryContainer = Color(0xFFF1F5F9),
    tertiary = accent.darkPrimary,
    onTertiary = Color.White,
    tertiaryContainer = accent.darkContainer,
    onTertiaryContainer = Color(0xFFF1F5F9),
    background = Color(0xFF0B1120),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF111827),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF475569),
    outlineVariant = Color(0xFF1E293B)
)

private fun buildAmoledColors(accent: AppAccentColor) = darkColorScheme(
    primary = accent.darkPrimary,
    onPrimary = Color.White,
    primaryContainer = accent.amoledContainer,
    onPrimaryContainer = Color(0xFFF5F6F8),
    secondary = Color(0xFFB8C4D8),
    onSecondary = Color(0xFF121826),
    secondaryContainer = Color(0xFF1B202C),
    onSecondaryContainer = Color(0xFFF5F6F8),
    tertiary = accent.darkPrimary,
    onTertiary = Color.White,
    tertiaryContainer = accent.amoledContainer,
    onTertiaryContainer = Color(0xFFF5F6F8),
    background = Color(0xFF000000),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF0E0F12),
    onSurface = Color(0xFFF5F6F8),
    surfaceVariant = Color(0xFF16171C),
    onSurfaceVariant = Color(0xFF9CA3AF),
    outline = Color(0xFF2D2E36),
    outlineVariant = Color(0xFF202128)
)

val StudioTypography = Typography(
    headlineMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.2).sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 28.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 24.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

val StudioShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp)
)

enum class ThemeMode { AMOLED, DARK, LIGHT, SYSTEM }

@Composable
fun OfflinePdfStudioTheme(
    themeMode: ThemeMode = ThemeMode.AMOLED,
    accentColor: AppAccentColor = AppAccentColor.COBALT,
    content: @Composable () -> Unit
) {
    val scheme = when (themeMode) {
        ThemeMode.AMOLED -> buildAmoledColors(accentColor)
        ThemeMode.DARK -> buildDarkColors(accentColor)
        ThemeMode.LIGHT -> buildLightColors(accentColor)
        ThemeMode.SYSTEM -> if (isSystemInDarkTheme()) buildAmoledColors(accentColor) else buildLightColors(accentColor)
    }

    MaterialTheme(
        colorScheme = scheme,
        typography = StudioTypography,
        shapes = StudioShapes,
        content = content
    )
}
