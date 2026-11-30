package com.auriscut.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ── Color Palette ──────────────────────────────────────────────────────────────
object AURISColors {
    // Dark workspace neutrals
    val Background        = Color(0xFF0A0A0E)
    val Surface           = Color(0xFF13131A)
    val SurfaceElevated   = Color(0xFF1C1C26)
    val SurfaceHighest    = Color(0xFF252533)
    val Border            = Color(0xFF2A2A3A)
    val BorderSubtle      = Color(0xFF1E1E2A)

    // Text
    val TextPrimary       = Color(0xFFEEEEF4)
    val TextSecondary     = Color(0xFF9999B0)
    val TextTertiary      = Color(0xFF55556A)
    val TextDisabled      = Color(0xFF3A3A4A)

    // Accent — electric violet/purple
    val Accent            = Color(0xFF7C4DFF)
    val AccentLight       = Color(0xFF9C72FF)
    val AccentDark        = Color(0xFF5A2FCC)
    val AccentContainer   = Color(0xFF1E1430)

    // Secondary accent — teal
    val Teal              = Color(0xFF00D4AA)
    val TealContainer     = Color(0xFF002E25)

    // States
    val Success           = Color(0xFF2ECC71)
    val Warning           = Color(0xFFFFB930)
    val Error             = Color(0xFFFF4757)
    val Info              = Color(0xFF54A0FF)

    // Timeline
    val TimelineTrackBg   = Color(0xFF161622)
    val TimelineClipVideo = Color(0xFF7C4DFF)
    val TimelineClipAudio = Color(0xFF00D4AA)
    val TimelineClipText  = Color(0xFFFFB930)
    val TimelinePlayhead  = Color(0xFFFFFFFF)
    val TimelineRuler     = Color(0xFF252535)

    // Overlay/scrims
    val Scrim             = Color(0xCC000000)
    val ScrimLight        = Color(0x80000000)
}

data class AURISColorScheme(
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfaceHighest: Color,
    val border: Color,
    val borderSubtle: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val textDisabled: Color,
    val accent: Color,
    val accentLight: Color,
    val accentDark: Color,
    val accentContainer: Color,
    val teal: Color,
    val tealContainer: Color,
    val success: Color,
    val warning: Color,
    val error: Color,
    val info: Color,
    val timelineTrackBg: Color,
    val timelineClipVideo: Color,
    val timelineClipAudio: Color,
    val timelineClipText: Color,
    val timelinePlayhead: Color,
    val scrim: Color
)

val DarkColorScheme = AURISColorScheme(
    background        = AURISColors.Background,
    surface           = AURISColors.Surface,
    surfaceElevated   = AURISColors.SurfaceElevated,
    surfaceHighest    = AURISColors.SurfaceHighest,
    border            = AURISColors.Border,
    borderSubtle      = AURISColors.BorderSubtle,
    textPrimary       = AURISColors.TextPrimary,
    textSecondary     = AURISColors.TextSecondary,
    textTertiary      = AURISColors.TextTertiary,
    textDisabled      = AURISColors.TextDisabled,
    accent            = AURISColors.Accent,
    accentLight       = AURISColors.AccentLight,
    accentDark        = AURISColors.AccentDark,
    accentContainer   = AURISColors.AccentContainer,
    teal              = AURISColors.Teal,
    tealContainer     = AURISColors.TealContainer,
    success           = AURISColors.Success,
    warning           = AURISColors.Warning,
    error             = AURISColors.Error,
    info              = AURISColors.Info,
    timelineTrackBg   = AURISColors.TimelineTrackBg,
    timelineClipVideo = AURISColors.TimelineClipVideo,
    timelineClipAudio = AURISColors.TimelineClipAudio,
    timelineClipText  = AURISColors.TimelineClipText,
    timelinePlayhead  = AURISColors.TimelinePlayhead,
    scrim             = AURISColors.Scrim
)

// ── Typography ─────────────────────────────────────────────────────────────────
data class AURISTypography(
    val displayLarge: TextStyle,
    val displayMedium: TextStyle,
    val headlineLarge: TextStyle,
    val headlineMedium: TextStyle,
    val headlineSmall: TextStyle,
    val titleLarge: TextStyle,
    val titleMedium: TextStyle,
    val titleSmall: TextStyle,
    val bodyLarge: TextStyle,
    val bodyMedium: TextStyle,
    val bodySmall: TextStyle,
    val labelLarge: TextStyle,
    val labelMedium: TextStyle,
    val labelSmall: TextStyle,
    val caption: TextStyle,
    val mono: TextStyle
)

val DefaultTypography = AURISTypography(
    displayLarge  = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold,   fontSize = 32.sp, lineHeight = 40.sp),
    displayMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold,   fontSize = 28.sp, lineHeight = 36.sp),
    headlineLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 32.sp),
    headlineMedium= TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 28.sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 26.sp),
    titleLarge    = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 24.sp),
    titleMedium   = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium,   fontSize = 14.sp, lineHeight = 20.sp),
    titleSmall    = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium,   fontSize = 13.sp, lineHeight = 18.sp),
    bodyLarge     = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal,   fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium    = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal,   fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall     = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal,   fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge    = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium,   fontSize = 12.sp, lineHeight = 16.sp),
    labelMedium   = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium,   fontSize = 11.sp, lineHeight = 14.sp),
    labelSmall    = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal,   fontSize = 10.sp, lineHeight = 14.sp),
    caption       = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal,   fontSize = 10.sp, lineHeight = 14.sp),
    mono          = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp)
)

// ── Spacing ────────────────────────────────────────────────────────────────────
data class AURISSpacing(
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 12.dp,
    val lg: Dp = 16.dp,
    val xl: Dp = 20.dp,
    val xxl: Dp = 24.dp,
    val xxxl: Dp = 32.dp,
    val huge: Dp = 48.dp
)

// ── Composition Locals ─────────────────────────────────────────────────────────
val LocalAURISColors   = staticCompositionLocalOf { DarkColorScheme }
val LocalAURISTypo     = staticCompositionLocalOf { DefaultTypography }
val LocalAURISSpacing  = staticCompositionLocalOf { AURISSpacing() }

object AURIScutTheme {
    val colors: AURISColorScheme
        @Composable get() = LocalAURISColors.current
    val typography: AURISTypography
        @Composable get() = LocalAURISTypo.current
    val spacing: AURISSpacing
        @Composable get() = LocalAURISSpacing.current
}

@Composable
fun AURIScutTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalAURISColors  provides DarkColorScheme,
        LocalAURISTypo    provides DefaultTypography,
        LocalAURISSpacing provides AURISSpacing()
    ) {
        content()
    }
}
