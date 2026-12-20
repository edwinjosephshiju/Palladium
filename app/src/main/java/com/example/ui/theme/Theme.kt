package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

// Figma SDS Dark ColorScheme
private val PalladiumSdsDarkColorScheme = darkColorScheme(
    primary = SdsBrandPrimary,
    onPrimary = SdsBrandOnPrimary,
    primaryContainer = SdsBgTertiary,
    onPrimaryContainer = SdsTextPrimary,
    secondary = SdsSlateAccent,
    onSecondary = SdsCanvas,
    background = SdsCanvas,
    onBackground = SdsTextPrimary,
    surface = SdsBgDefault,
    onSurface = SdsTextPrimary,
    surfaceVariant = SdsBgSecondary,
    onSurfaceVariant = SdsTextSecondary,
    outline = SdsBorderDefault,
    error = SdsDanger,
    onError = SdsTextPrimary
)

// Figma SDS radius tokens (--sds-size-radius-100/200/400)
val SdsShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun AniSugeTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = PalladiumSdsDarkColorScheme,
        typography = AniSugeTypography,
        shapes = SdsShapes,
        content = content
    )
}
