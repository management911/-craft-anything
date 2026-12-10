package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val ObsidianDarkColorScheme = darkColorScheme(
    primary = BlueprintCyan,
    onPrimary = BlueprintOnCyan,
    primaryContainer = BlueprintCyanContainer,
    onPrimaryContainer = BlueprintOnCyanContainer,
    secondary = CraftAmber,
    onSecondary = CraftOnAmber,
    secondaryContainer = CraftAmberContainer,
    onSecondaryContainer = CraftOnAmberContainer,
    tertiary = VerifyEmerald,
    onTertiary = VerifyOnEmerald,
    tertiaryContainer = VerifyEmeraldContainer,
    onTertiaryContainer = VerifyOnEmeraldContainer,
    error = AlertRose,
    onError = AlertOnRose,
    errorContainer = AlertRoseContainer,
    onErrorContainer = AlertOnRoseContainer,
    background = ObsidianBg,
    onBackground = InkLight,
    surface = ObsidianSurface,
    onSurface = InkLight,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = InkMutedLight,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceVariant,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    outline = ObsidianBorder,
    outlineVariant = ObsidianBorder.copy(alpha = 0.6f)
)

private val BlueprintLightColorScheme = lightColorScheme(
    primary = PaperCyan,
    onPrimary = Color.White,
    primaryContainer = PaperCyanContainer,
    onPrimaryContainer = Color(0xFF082F49),
    secondary = PaperAmber,
    onSecondary = Color.White,
    secondaryContainer = PaperAmberContainer,
    onSecondaryContainer = Color(0xFF451A03),
    tertiary = PaperEmerald,
    onTertiary = Color.White,
    tertiaryContainer = PaperEmeraldContainer,
    onTertiaryContainer = Color(0xFF064E3B),
    error = Color(0xFFE11D48),
    onError = Color.White,
    errorContainer = Color(0xFFFFE4E6),
    onErrorContainer = Color(0xFF4C0519),
    background = PaperBg,
    onBackground = InkDark,
    surface = PaperSurface,
    onSurface = InkDark,
    surfaceVariant = PaperSurfaceVariant,
    onSurfaceVariant = InkMutedDark,
    surfaceContainerLow = PaperSurface,
    surfaceContainer = PaperSurfaceVariant,
    surfaceContainerHigh = Color(0xFFDCE6F4),
    outline = PaperBorder,
    outlineVariant = PaperBorder.copy(alpha = 0.7f)
)

val CraftShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun CraftAnythingTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) ObsidianDarkColorScheme else BlueprintLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = CraftTypography,
        shapes = CraftShapes,
        content = content
    )
}
