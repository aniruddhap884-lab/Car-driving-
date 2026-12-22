package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val CityDriveColorScheme = darkColorScheme(
    primary = SaffronPrimary,
    onPrimary = AsphaltTextDark,
    primaryContainer = SaffronDeep,
    onPrimaryContainer = HudWhite,
    secondary = SignalCyan,
    onSecondary = AsphaltTextDark,
    tertiary = SignalMint,
    onTertiary = AsphaltTextDark,
    background = AsphaltNight,
    onBackground = HudWhite,
    surface = CockpitSlate,
    onSurface = HudWhite,
    surfaceVariant = CockpitSurface,
    onSurfaceVariant = HudMuted,
    error = BrakeRed,
    onError = HudWhite,
    outline = CockpitBorder
)

val CityDriveShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp)
)

@Composable
fun CityDriveTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = CityDriveColorScheme,
        typography = CityDriveTypography,
        shapes = CityDriveShapes,
        content = content
    )
}
