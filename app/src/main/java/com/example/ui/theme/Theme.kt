package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = EmeraldPrimary,
    onPrimary = OnEmeraldPrimary,
    primaryContainer = EmeraldContainerDark,
    onPrimaryContainer = OnEmeraldContainerDark,
    secondary = CyanSecondary,
    onSecondary = OnCyanSecondary,
    secondaryContainer = CyanContainerDark,
    onSecondaryContainer = OnCyanContainerDark,
    tertiary = AmberTertiary,
    onTertiary = OnAmberTertiary,
    tertiaryContainer = AmberContainerDark,
    onTertiaryContainer = OnAmberContainerDark,
    error = CoralError,
    onError = OnCoralError,
    errorContainer = CoralContainerDark,
    onErrorContainer = OnCoralContainerDark,
    background = ForgeCanvasDark,
    onBackground = TextPrimaryDark,
    surface = ForgeSurfaceDark,
    onSurface = TextPrimaryDark,
    surfaceVariant = ForgeSurfaceHighDark,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = ForgeCanvasDark,
    surfaceContainerLow = ForgeSurfaceDark,
    surfaceContainer = ForgeSurfaceHighDark,
    surfaceContainerHigh = ForgeSurfaceHighestDark,
    outline = ForgeOutlineDark,
    outlineVariant = ForgeOutlineVariantDark
)

private val LightColorScheme = lightColorScheme(
    primary = EmeraldPrimaryLight,
    onPrimary = OnEmeraldPrimaryLight,
    primaryContainer = EmeraldContainerLight,
    onPrimaryContainer = OnEmeraldContainerLight,
    secondary = CyanSecondaryLight,
    onSecondary = OnCyanSecondaryLight,
    secondaryContainer = CyanContainerLight,
    onSecondaryContainer = OnCyanContainerLight,
    tertiary = AmberTertiaryLight,
    onTertiary = OnAmberTertiaryLight,
    tertiaryContainer = AmberContainerLight,
    onTertiaryContainer = OnAmberContainerLight,
    error = CoralErrorLight,
    onError = OnCoralErrorLight,
    errorContainer = CoralContainerLight,
    onErrorContainer = OnCoralContainerLight,
    background = ForgeCanvasLight,
    onBackground = TextPrimaryLight,
    surface = ForgeSurfaceLight,
    onSurface = TextPrimaryLight,
    surfaceVariant = ForgeSurfaceHighLight,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = ForgeCanvasLight,
    surfaceContainerLow = ForgeSurfaceLight,
    surfaceContainer = ForgeSurfaceHighLight,
    surfaceContainerHigh = ForgeSurfaceHighestLight,
    outline = ForgeOutlineLight,
    outlineVariant = ForgeOutlineVariantLight
)

val Repo2ApkShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun Repo2ApkTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Repo2ApkTypography,
        shapes = Repo2ApkShapes,
        content = content
    )
}
