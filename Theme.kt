package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val VaultDarkColorScheme = darkColorScheme(
    primary = VaultTealBright,
    onPrimary = VaultObsidian,
    primaryContainer = VaultTealContainer,
    onPrimaryContainer = VaultOnTealContainer,
    secondary = VaultAmberBright,
    onSecondary = VaultObsidian,
    secondaryContainer = VaultAmberContainer,
    onSecondaryContainer = VaultOnAmberContainer,
    tertiary = VaultEmeraldSuccess,
    onTertiary = VaultObsidian,
    background = VaultObsidian,
    onBackground = VaultTextPrimary,
    surface = VaultSlateDeep,
    onSurface = VaultTextPrimary,
    surfaceVariant = VaultSlateSurface,
    onSurfaceVariant = VaultTextSecondary,
    surfaceContainerLow = VaultSlateDeep,
    surfaceContainer = VaultSlateSurface,
    surfaceContainerHigh = VaultSlateElevated,
    outline = VaultOutlineDark,
    error = VaultCoralError,
    onError = VaultObsidian,
    errorContainer = VaultCoralContainer,
    onErrorContainer = Color(0xFFFEE2E2)
)

private val VaultLightColorScheme = lightColorScheme(
    primary = VaultTealDeep,
    onPrimary = Color.White,
    primaryContainer = VaultTealLightContainer,
    onPrimaryContainer = VaultOnTealLightContainer,
    secondary = VaultAmberDeep,
    onSecondary = Color.White,
    secondaryContainer = VaultAmberLightContainer,
    onSecondaryContainer = VaultOnAmberLightContainer,
    tertiary = VaultTealPrimary,
    onTertiary = Color.White,
    background = VaultLightBackground,
    onBackground = VaultLightTextPrimary,
    surface = VaultLightSurface,
    onSurface = VaultLightTextPrimary,
    surfaceVariant = VaultLightSurfaceVariant,
    onSurfaceVariant = VaultLightTextSecondary,
    surfaceContainerLow = VaultLightSurface,
    surfaceContainer = Color(0xFFEEF2F8),
    surfaceContainerHigh = VaultLightSurfaceVariant,
    outline = VaultLightOutline,
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

val VaultShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

enum class ThemePreference {
    DARK, LIGHT, SYSTEM
}

@Composable
fun VideoVaultTheme(
    themePreference: ThemePreference = ThemePreference.DARK,
    content: @Composable () -> Unit
) {
    val useDark = when (themePreference) {
        ThemePreference.DARK -> true
        ThemePreference.LIGHT -> false
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (useDark) VaultDarkColorScheme else VaultLightColorScheme,
        typography = VaultTypography,
        shapes = VaultShapes,
        content = content
    )
}
