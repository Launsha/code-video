package com.aistudio.codevideo.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val CodeVideoDarkColorScheme = darkColorScheme(
    primary = Primary,
    onPrimary = OnPrimary,
    primaryContainer = PrimaryContainer,
    onPrimaryContainer = OnPrimaryContainer,
    secondary = StatusInfo,
    onSecondary = OnPrimary,
    secondaryContainer = SurfaceContainerHigh,
    onSecondaryContainer = OnSurface,
    tertiary = StatusOk,
    onTertiary = OnPrimary,
    background = SurfaceBase,
    onBackground = OnSurface,
    surface = SurfaceBase,
    onSurface = OnSurface,
    surfaceVariant = SurfaceContainerHigh,
    onSurfaceVariant = OnSurfaceVariant,
    surfaceContainerLowest = StageBlack,
    surfaceContainerLow = SurfaceContainerLow,
    surfaceContainer = SurfaceContainer,
    surfaceContainerHigh = SurfaceContainerHigh,
    surfaceContainerHighest = SurfaceContainerHighest,
    outline = Outline,
    outlineVariant = OutlineVariant,
    error = StatusError,
    onError = StatusErrorContainer,
    errorContainer = StatusErrorContainer,
    onErrorContainer = StatusError
)

private val CodeVideoShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun CodeVideoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CodeVideoDarkColorScheme,
        typography = AppTypography,
        shapes = CodeVideoShapes,
        content = content
    )
}
