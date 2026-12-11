package com.benndzamin.gymapp.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val GymColorScheme = darkColorScheme(
    primary = GymColors.Lime,
    onPrimary = GymColors.OnLime,
    primaryContainer = GymColors.LimeContainer,
    onPrimaryContainer = GymColors.OnLimeContainer,
    secondary = GymColors.OnLimeContainer,
    onSecondary = GymColors.OnLime,
    secondaryContainer = GymColors.SurfaceHighest,
    onSecondaryContainer = GymColors.OnSurface,
    tertiary = GymColors.Warning,
    tertiaryContainer = GymColors.WarningContainer,
    onTertiaryContainer = GymColors.OnWarningContainer,
    background = GymColors.Background,
    onBackground = GymColors.OnSurface,
    surface = GymColors.Background,
    onSurface = GymColors.OnSurface,
    surfaceVariant = GymColors.SurfaceHigh,
    onSurfaceVariant = GymColors.OnSurfaceVariant,
    surfaceContainerLowest = GymColors.Background,
    surfaceContainerLow = GymColors.Surface,
    surfaceContainer = GymColors.Surface,
    surfaceContainerHigh = GymColors.SurfaceHigh,
    surfaceContainerHighest = GymColors.SurfaceHighest,
    outline = GymColors.Outline,
    outlineVariant = GymColors.OutlineVariant,
    error = GymColors.Error,
    onError = GymColors.Background,
    errorContainer = GymColors.ErrorContainer,
    onErrorContainer = GymColors.OnErrorContainer,
)

private val GymShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * Tema aplikacije. Uvijek tamna, bez dinamičnih boja sistema, da brend izgleda isto na svakom telefonu.
 */
@Composable
fun GymTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = GymColorScheme,
        typography = GymTypography,
        shapes = GymShapes,
        content = content,
    )
}
