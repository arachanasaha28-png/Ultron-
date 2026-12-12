package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val UltronDarkColorScheme = darkColorScheme(
    primary = UltronCrimson,
    onPrimary = SteelWhite,
    primaryContainer = UltronCrimsonContainer,
    onPrimaryContainer = UltronCrimsonGlow,
    secondary = PlasmaAmber,
    onSecondary = ObsidianVoid,
    secondaryContainer = PlasmaAmberContainer,
    onSecondaryContainer = PlasmaAmber,
    tertiary = ArcCyan,
    onTertiary = ObsidianVoid,
    tertiaryContainer = ArcCyanContainer,
    onTertiaryContainer = ArcCyan,
    background = ObsidianVoid,
    onBackground = SteelWhite,
    surface = TitaniumSurface,
    onSurface = SteelWhite,
    surfaceVariant = GunmetalContainer,
    onSurfaceVariant = SlateSecondary,
    surfaceContainerLowest = ObsidianVoid,
    surfaceContainerLow = TitaniumSurface,
    surfaceContainer = GunmetalContainer,
    surfaceContainerHigh = SteelElevated,
    outline = ChromeOutline,
    outlineVariant = ChromeSubtle,
    error = UltronCrimson,
    onError = SteelWhite,
    errorContainer = UltronCrimsonContainer,
    onErrorContainer = UltronCrimsonGlow
)

private val UltronLightColorScheme = lightColorScheme(
    primary = LightCrimson,
    onPrimary = LightTitaniumSurface,
    primaryContainer = LightCrimsonContainer,
    onPrimaryContainer = LightCrimson,
    secondary = PlasmaAmber,
    onSecondary = LightInk,
    tertiary = ArcCyan,
    onTertiary = LightInk,
    background = LightTitaniumBg,
    onBackground = LightInk,
    surface = LightTitaniumSurface,
    onSurface = LightInk,
    surfaceVariant = LightGunmetalContainer,
    onSurfaceVariant = LightSlate,
    outline = LightSlate
)

val UltronShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun UltronTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) UltronDarkColorScheme else UltronLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = UltronTypography,
        shapes = UltronShapes,
        content = content
    )
}
