package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val CoreDriveColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = DarkTextOnCyan,
    primaryContainer = CarbonSurfaceVariant,
    onPrimaryContainer = ElectricCyan,
    secondary = CobaltBlue,
    onSecondary = PureWhite,
    secondaryContainer = CarbonElevated,
    onSecondaryContainer = PureWhite,
    tertiary = AmberGlow,
    onTertiary = DarkTextOnCyan,
    error = RacingCrimson,
    onError = PureWhite,
    background = ObsidianBg,
    onBackground = PureWhite,
    surface = CarbonSurface,
    onSurface = PureWhite,
    surfaceVariant = CarbonSurfaceVariant,
    onSurfaceVariant = SlateMuted,
    outline = MetalBorder,
    outlineVariant = CarbonElevated
)

val CoreDriveShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun CoreDriveTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = CoreDriveColorScheme,
        typography = CoreDriveTypography,
        shapes = CoreDriveShapes,
        content = content
    )
}
