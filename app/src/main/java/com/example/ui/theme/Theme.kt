package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ReelBotColorScheme = darkColorScheme(
    primary = CrimsonPrimary,
    onPrimary = TextPrimary,
    primaryContainer = CrimsonSoft,
    onPrimaryContainer = TextPrimary,
    secondary = AmberGold,
    onSecondary = ObsidianBg,
    secondaryContainer = AmberGoldSoft,
    onSecondaryContainer = AmberGold,
    tertiary = VioletMood,
    onTertiary = ObsidianBg,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = VelvetSurface,
    onSurface = TextPrimary,
    surfaceVariant = VelvetSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = VelvetSurface,
    surfaceContainer = VelvetSurfaceElevated,
    surfaceContainerHigh = VelvetSurfaceBright,
    outline = HairlineBorder,
    outlineVariant = HairlineBorder,
    error = ErrorCrimson,
    onError = ObsidianBg
)

val ReelBotShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun ReelBotTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = ReelBotColorScheme,
        typography = ReelBotTypography,
        shapes = ReelBotShapes,
        content = content
    )
}
