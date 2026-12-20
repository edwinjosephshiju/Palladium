package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Figma Simple Design System (figma/sds) Dark Mode Tokens + Reference Ambient Backdrop
val SdsCanvas = Color(0xFF121215)
val SdsGlowTopLeft = Color(0xFF282D3F)
val SdsGlowBottomRight = Color(0xFF23293E)

val SdsBgDefault = Color(0xFF1E1E1E)          // --sds-color-background-default-default (dark)
val SdsBgSecondary = Color(0xFF2C2C2C)        // --sds-color-background-default-secondary (dark)
val SdsBgTertiary = Color(0xFF383838)         // --sds-color-background-default-tertiary (dark)
val SdsTileGlass = Color(0xCC282A30)          // Reference translucent dark rounded-square tile
val SdsTileGlassPressed = Color(0xE6363942)

val SdsBorderDefault = Color(0xFF444444)      // --sds-color-border-default-default (dark)
val SdsBorderSubtle = Color(0x26FFFFFF)       // Soft hairline border matching reference screenshot
val SdsBorderSecondary = Color(0xFF757575)    // --sds-color-border-default-secondary

val SdsTextPrimary = Color(0xFFF5F5F5)        // --sds-color-text-default-default (dark)
val SdsTextSecondary = Color(0xB3FFFFFF)      // --sds-color-text-default-secondary (dark)
val SdsTextTertiary = Color(0x73FFFFFF)       // --sds-color-text-default-tertiary (dark)

val SdsBrandPrimary = Color(0xFFF5F5F5)       // --sds-color-brand-default (dark inverse)
val SdsBrandOnPrimary = Color(0xFF1E1E1E)
val SdsSlateAccent = Color(0xFF7B93C4)        // Palladium cool slate-platinum accent
val SdsDanger = Color(0xFFEC221F)             // --sds-color-background-danger-default
val SdsPositive = Color(0xFF14AE5C)           // --sds-color-background-positive-default

// Legacy semantic aliases retained for shared WebView overlays
val AniSugeBackground = SdsCanvas
val AniSugeSurface = SdsBgDefault
val AniSugeSurfaceElevated = SdsBgSecondary
val AniSugeBorder = SdsBorderDefault
val AniSugeCrimson = Color(0xFFE50914)
val AniSugeCrimsonBright = Color(0xFFF6212B)
val AniSugeTextPrimary = SdsTextPrimary
val AniSugeTextSecondary = SdsTextSecondary
val AniSugeTextMuted = SdsTextTertiary
