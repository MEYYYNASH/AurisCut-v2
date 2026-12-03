package com.auriscut.app.ui.theme

import android.graphics.Color as AndroidColor
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auriscut.app.R
import com.auriscut.app.data.model.AppTheme

// ── Custom Local Font Families ────────────────────────────────────────────────
val FigtreeFamily       = FontFamily(Font(R.font.figtree, FontWeight.Normal))
val SpaceGroteskFamily  = FontFamily(Font(R.font.space_grotesk, FontWeight.Normal))
val PlusJakartaFamily   = FontFamily(Font(R.font.plus_jakarta_sans, FontWeight.Normal))
val JetBrainsMonoFamily = FontFamily(Font(R.font.jetbrains_mono, FontWeight.Normal))

// ── AURIScut 2.0 Calm Studio Design Tokens ────────────────────────────────────
object StudioTokens {
    val Bg            = Color(0xFF0D0F14)
    val Surface       = Color(0xFF14171E)
    val Raised        = Color(0xFF1B1F28)
    val Line          = Color(0xFF262B36)
    val Line2         = Color(0xFF383E4C)
    val Text          = Color(0xFFEDF0F5)
    val Muted         = Color(0xFF8B93A3)
    val Accent        = Color(0xFF6BA6FF)
    val Ink           = Color(0xFF06142B)
    val AccentSoft    = Color(0x296BA6FF) // rgba(107, 166, 255, 0.16)
    val DangerText    = Color(0xFFF87171)

    val SheetRadius   = 22.dp
    val CardRadius    = 14.dp
    val ChipRadius    = 12.dp
    val PillRadius    = 20.dp
    val ClipRadius    = 10.dp

    val MinTouchTarget = 44.dp
    val TopBarHeight   = 60.dp
    val ToolBarHeight  = 68.dp
    val PlayBtnSize    = 52.dp
}

// ── Color Palette Definitions ─────────────────────────────────────────────────
object AURISColors {
    // Calm Studio Dark (v2.0 default — neutral charcoal + soft blue #6BA6FF, no glow/gradients)
    val AuroraBg            = StudioTokens.Bg
    val AuroraSurface       = StudioTokens.Surface
    val AuroraElevated      = StudioTokens.Raised
    val AuroraHighest       = Color(0xFF232834)
    val AuroraBorder        = StudioTokens.Line2
    val AuroraBorderSubtle  = StudioTokens.Line
    val AuroraAccent        = StudioTokens.Accent
    val AuroraAccentLight   = StudioTokens.Accent
    val AuroraAccentDark    = Color(0xFF4A86E8)
    val AuroraAccentCont    = StudioTokens.AccentSoft
    val AuroraTeal          = StudioTokens.Accent
    val AuroraTealCont      = StudioTokens.AccentSoft

    // Daylight (light neutral)
    val DaylightBg          = Color(0xFFF5F6FA)
    val DaylightSurface     = Color(0xFFFFFFFF)
    val DaylightElevated    = Color(0xFFECEFF6)
    val DaylightHighest     = Color(0xFFE2E6F0)
    val DaylightBorder      = Color(0xFFD0D6E4)
    val DaylightBorderSubtle = Color(0xFFE3E7F0)
    val DaylightAccent      = Color(0xFF2F6FD6)
    val DaylightAccentLight = Color(0xFF2F6FD6)
    val DaylightAccentDark  = Color(0xFF1F53A8)
    val DaylightAccentCont  = Color(0x222F6FD6)
    val DaylightSecondary   = Color(0xFF2F6FD6)
    val DaylightSecondaryCont = Color(0x222F6FD6)

    // Ember (warm dark)
    val EmberBg             = Color(0xFF0E0807)
    val EmberSurface        = Color(0xFF1A100E)
    val EmberElevated       = Color(0xFF241613)
    val EmberHighest        = Color(0xFF311E1A)
    val EmberBorder         = Color(0xFF422C26)
    val EmberBorderSubtle   = Color(0xFF2F1E1A)
    val EmberAccent         = Color(0xFFFF7A3D)
    val EmberAccentLight    = Color(0xFFFF9B6A)
    val EmberAccentDark     = Color(0xFFD9561C)
    val EmberAccentCont     = Color(0x29FF7A3D)
    val EmberSecondary      = Color(0xFFFF7A3D)
    val EmberSecondaryCont  = Color(0x29FF7A3D)

    // Ocean (Deep abyssal blue + cyan glass)
    val ForestBg            = Color(0xFF06111F)
    val ForestSurface       = Color(0xFF0C1D33)
    val ForestElevated      = Color(0xFF132A47)
    val ForestHighest       = Color(0xFF1B385C)
    val ForestBorder        = Color(0xFF28507E)
    val ForestBorderSubtle  = Color(0xFF193556)
    val ForestAccent        = Color(0xFF38BDF8)
    val ForestAccentLight   = Color(0xFF7DD3FC)
    val ForestAccentDark    = Color(0xFF0284C7)
    val ForestAccentCont    = Color(0x2638BDF8)

    // Aurora (Emerald & violet polar glow)
    val NordicBg            = Color(0xFF071318)
    val NordicSurface       = Color(0xFF0E2028)
    val NordicElevated      = Color(0xFF152E38)
    val NordicHighest       = Color(0xFF1D3D4A)
    val NordicBorder        = Color(0xFF2B5868)
    val NordicBorderSubtle  = Color(0xFF1B3A46)
    val NordicAccent        = Color(0xFF34D399)
    val NordicAccentLight   = Color(0xFF6EE7B7)
    val NordicAccentDark    = Color(0xFF10B981)
    val NordicAccentCont    = Color(0x2634D399)

    // Sakura (Light blossom mist + dark plum #4A1942 icons)
    val SakuraBg            = Color(0xFFFDF2F7)
    val SakuraSurface       = Color(0xFFFFFFFF)
    val SakuraElevated      = Color(0xFFFCE4EE)
    val SakuraHighest       = Color(0xFFF8D2E3)
    val SakuraBorder        = Color(0xFFEBC0D4)
    val SakuraBorderSubtle  = Color(0xFFF4D9E6)
    val SakuraDarkPlum      = Color(0xFF4A1942)
    val SakuraMutedPlum     = Color(0xFF7A416F)
    val SakuraAccent        = Color(0xFFD63384)
    val SakuraAccentLight   = Color(0xFFE85D9E)
    val SakuraAccentDark    = Color(0xFF4A1942)
    val SakuraAccentCont    = Color(0x24D63384)

    // Shared status tones
    val Success             = Color(0xFF34D399)
    val Warning             = Color(0xFFFBBF24)
    val Error               = StudioTokens.DangerText
    val Info                = StudioTokens.Accent

    // Legacy aliases preserved for compatibility
    val Background          = AuroraBg
    val Surface             = AuroraSurface
    val SurfaceElevated     = AuroraElevated
    val SurfaceHighest      = AuroraHighest
    val Border              = AuroraBorder
    val BorderSubtle        = AuroraBorderSubtle
    val TextPrimary         = StudioTokens.Text
    val TextSecondary       = StudioTokens.Muted
    val TextTertiary        = Color(0xFF666E7E)
    val TextDisabled        = Color(0xFF454C5C)
    val Accent              = AuroraAccent
    val AccentLight         = AuroraAccentLight
    val AccentDark          = AuroraAccentDark
    val AccentContainer     = AuroraAccentCont
    val Teal                = AuroraTeal
    val TealContainer       = AuroraTealCont
    val Scrim               = Color(0x99000000)
}

@Immutable
data class AURISColorScheme(
    val isLight: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfaceHighest: Color,
    val glassFill: Color,
    val glassHighlight: Color,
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
    val scrim: Color,
    val glowPrimary: Color,
    val glowSecondary: Color,
    val glowTertiary: Color,
    val glassBarOpacity: Float = 0.14f,
    val glassRimStrength: Float = 0.52f
) {
    val secondaryAccent: Color get() = teal
    val onAccent: Color get() = if (isLight) Color.White else StudioTokens.Ink
}

// ── 1. Midnight (AppTheme.AURORA) — Obsidian night & electric indigo ──
val AuroraColorScheme = AURISColorScheme(
    isLight           = false,
    background        = Color(0xFF07080F),
    surface           = Color(0xFF0E101C),
    surfaceElevated   = Color(0xFF16192B),
    surfaceHighest    = Color(0xFF1F233B),
    glassFill         = Color(0x21FFFFFF),
    glassHighlight    = Color(0x38FFFFFF),
    border            = Color(0xFF2D3354),
    borderSubtle      = Color(0xFF1E223A),
    textPrimary       = Color(0xFFF2F4FA),
    textSecondary     = Color(0xFF98A0BA),
    textTertiary      = Color(0xFF68708C),
    textDisabled      = Color(0xFF454C66),
    accent            = Color(0xFF7C83FF),
    accentLight       = Color(0xFFA5ABFF),
    accentDark        = Color(0xFF565EE6),
    accentContainer   = Color(0x297C83FF),
    teal              = Color(0xFF38BDF8),
    tealContainer     = Color(0x2638BDF8),
    success           = AURISColors.Success,
    warning           = AURISColors.Warning,
    error             = StudioTokens.DangerText,
    info              = Color(0xFF7C83FF),
    timelineTrackBg   = Color(0xFF0E101C),
    timelineClipVideo = Color(0xFF16192B),
    timelineClipAudio = Color(0xFF16192B),
    timelineClipText  = Color(0xFF16192B),
    timelinePlayhead  = Color(0xFF7C83FF),
    scrim             = Color(0x99000000),
    glowPrimary       = Color(0xFF4F46E5),
    glowSecondary     = Color(0xFF7C3AED),
    glowTertiary      = Color(0xFF0284C7),
    glassBarOpacity   = 0.13f,
    glassRimStrength  = 0.48f
)

// ── 2. Sakura (AppTheme.DAYLIGHT) — Soft blossom mist + Dark Plum (#4A1942) icons ──
val DaylightColorScheme = AURISColorScheme(
    isLight           = true,
    background        = AURISColors.SakuraBg,
    surface           = AURISColors.SakuraSurface,
    surfaceElevated   = AURISColors.SakuraElevated,
    surfaceHighest    = AURISColors.SakuraHighest,
    glassFill         = Color(0x3DFFFFFF),
    glassHighlight    = Color(0x73FFFFFF),
    border            = AURISColors.SakuraBorder,
    borderSubtle      = AURISColors.SakuraBorderSubtle,
    textPrimary       = AURISColors.SakuraDarkPlum,
    textSecondary     = AURISColors.SakuraMutedPlum,
    textTertiary      = Color(0xFF9C6990),
    textDisabled      = Color(0xFFC59FBC),
    accent            = AURISColors.SakuraAccent,
    accentLight       = AURISColors.SakuraAccentLight,
    accentDark        = AURISColors.SakuraDarkPlum,
    accentContainer   = AURISColors.SakuraAccentCont,
    teal              = Color(0xFFEC4899),
    tealContainer     = Color(0x22EC4899),
    success           = Color(0xFF10B981),
    warning           = Color(0xFFF59E0B),
    error             = Color(0xFFE11D48),
    info              = AURISColors.SakuraAccent,
    timelineTrackBg   = Color(0xFFF9E5EF),
    timelineClipVideo = AURISColors.SakuraAccent,
    timelineClipAudio = Color(0xFFEC4899),
    timelineClipText  = Color(0xFFE68A00),
    timelinePlayhead  = AURISColors.SakuraDarkPlum,
    scrim             = Color(0x883A1033),
    glowPrimary       = Color(0xFFF472B6),
    glowSecondary     = Color(0xFFC084FC),
    glowTertiary      = Color(0xFFFB7185),
    glassBarOpacity   = 0.24f,
    glassRimStrength  = 0.66f
)

// ── 3. Sunset (AppTheme.EMBER) — Warm twilight · Coral & amber glass ──
val EmberColorScheme = AURISColorScheme(
    isLight           = false,
    background        = Color(0xFF13090E),
    surface           = Color(0xFF1F1018),
    surfaceElevated   = Color(0xFF2C1722),
    surfaceHighest    = Color(0xFF3B202E),
    glassFill         = Color(0x26FFE6DC),
    glassHighlight    = Color(0x40FFE6DC),
    border            = Color(0xFF562F40),
    borderSubtle      = Color(0xFF3D202D),
    textPrimary       = Color(0xFFFFF4F0),
    textSecondary     = Color(0xFFD6ADBA),
    textTertiary      = Color(0xFF9E7583),
    textDisabled      = Color(0xFF664852),
    accent            = Color(0xFFFF7A45),
    accentLight       = Color(0xFFFFA07A),
    accentDark        = Color(0xFFE0531C),
    accentContainer   = Color(0x29FF7A45),
    teal              = Color(0xFFF43F5E),
    tealContainer     = Color(0x29F43F5E),
    success           = Color(0xFF4ADE80),
    warning           = Color(0xFFFFC145),
    error             = Color(0xFFFF4D67),
    info              = Color(0xFF60A5FA),
    timelineTrackBg   = Color(0xFF170B11),
    timelineClipVideo = Color(0xFFFF7A45),
    timelineClipAudio = Color(0xFFF43F5E),
    timelineClipText  = Color(0xFFFFC145),
    timelinePlayhead  = Color(0xFFFFF5F0),
    scrim             = Color(0xCC13090E),
    glowPrimary       = Color(0xFFFF5E3A),
    glowSecondary     = Color(0xFFE11D48),
    glowTertiary      = Color(0xFFF59E0B),
    glassBarOpacity   = 0.15f,
    glassRimStrength  = 0.56f
)

// ── 4. Ocean (AppTheme.FOREST) — Deep abyssal blue · Cyan glass (Default) ──
val ForestColorScheme = AURISColorScheme(
    isLight           = false,
    background        = AURISColors.ForestBg,
    surface           = AURISColors.ForestSurface,
    surfaceElevated   = AURISColors.ForestElevated,
    surfaceHighest    = AURISColors.ForestHighest,
    glassFill         = Color(0x24FFFFFF),
    glassHighlight    = Color(0x3DFFFFFF),
    border            = AURISColors.ForestBorder,
    borderSubtle      = AURISColors.ForestBorderSubtle,
    textPrimary       = Color(0xFFEDF6FF),
    textSecondary     = Color(0xFF93B4D4),
    textTertiary      = Color(0xFF6284A6),
    textDisabled      = Color(0xFF3E5A78),
    accent            = AURISColors.ForestAccent,
    accentLight       = AURISColors.ForestAccentLight,
    accentDark        = AURISColors.ForestAccentDark,
    accentContainer   = AURISColors.ForestAccentCont,
    teal              = Color(0xFF2DD4BF),
    tealContainer     = Color(0x262DD4BF),
    success           = Color(0xFF34D399),
    warning           = Color(0xFFFBBF24),
    error             = StudioTokens.DangerText,
    info              = AURISColors.ForestAccent,
    timelineTrackBg   = AURISColors.ForestSurface,
    timelineClipVideo = AURISColors.ForestElevated,
    timelineClipAudio = AURISColors.ForestElevated,
    timelineClipText  = AURISColors.ForestElevated,
    timelinePlayhead  = AURISColors.ForestAccent,
    scrim             = Color(0x99000000),
    glowPrimary       = Color(0xFF0284C7),
    glowSecondary     = Color(0xFF06B6D4),
    glowTertiary      = Color(0xFF2563EB),
    glassBarOpacity   = 0.14f,
    glassRimStrength  = 0.52f
)

// ── 5. Aurora (AppTheme.SLATE_VIOLET) — Emerald & violet polar glow ──
val SlateVioletColorScheme = AURISColorScheme(
    isLight           = false,
    background        = AURISColors.NordicBg,
    surface           = AURISColors.NordicSurface,
    surfaceElevated   = AURISColors.NordicElevated,
    surfaceHighest    = AURISColors.NordicHighest,
    glassFill         = Color(0x29FFFFFF),
    glassHighlight    = Color(0x45FFFFFF),
    border            = AURISColors.NordicBorder,
    borderSubtle      = AURISColors.NordicBorderSubtle,
    textPrimary       = Color(0xFFECFEF8),
    textSecondary     = Color(0xFF94C2B7),
    textTertiary      = Color(0xFF628F85),
    textDisabled      = Color(0xFF3E635B),
    accent            = AURISColors.NordicAccent,
    accentLight       = AURISColors.NordicAccentLight,
    accentDark        = AURISColors.NordicAccentDark,
    accentContainer   = AURISColors.NordicAccentCont,
    teal              = Color(0xFFA78BFA),
    tealContainer     = Color(0x26A78BFA),
    success           = Color(0xFF34D399),
    warning           = Color(0xFFFBBF24),
    error             = StudioTokens.DangerText,
    info              = AURISColors.NordicAccent,
    timelineTrackBg   = AURISColors.NordicSurface,
    timelineClipVideo = AURISColors.NordicElevated,
    timelineClipAudio = AURISColors.NordicElevated,
    timelineClipText  = AURISColors.NordicElevated,
    timelinePlayhead  = AURISColors.NordicAccent,
    scrim             = Color(0x99000000),
    glowPrimary       = Color(0xFF10B981),
    glowSecondary     = Color(0xFF8B5CF6),
    glowTertiary      = Color(0xFF06B6D4),
    glassBarOpacity   = 0.16f,
    glassRimStrength  = 0.58f
)

val DarkColorScheme = ForestColorScheme

// ── Hue Rotation Engine (Draw-phase Animatable over ~0.85s, zero recompositions)
@Stable
class AURISAccentController(val hueOffset: Animatable<Float, *>) {
    suspend fun shiftTo(targetDegrees: Float, reducedMotion: Boolean) {
        if (reducedMotion || kotlin.math.abs(hueOffset.value - targetDegrees) < 0.5f) {
            hueOffset.snapTo(targetDegrees)
        } else {
            hueOffset.animateTo(
                targetValue = targetDegrees,
                animationSpec = tween(
                    durationMillis = 820,
                    easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                )
            )
        }
    }
}

fun Color.rotateHue(degrees: Float): Color {
    if (kotlin.math.abs(degrees) < 0.1f) return this
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(this.toArgb(), hsv)
    hsv[0] = ((hsv[0] + degrees) % 360f + 360f) % 360f
    val shifted = AndroidColor.HSVToColor((alpha * 255f).toInt().coerceIn(0, 255), hsv)
    return Color(shifted)
}

// ── Typography ────────────────────────────────────────────────────────────────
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
    displayLarge   = TextStyle(fontFamily = FigtreeFamily, fontWeight = FontWeight.Bold,     fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.5).sp),
    displayMedium  = TextStyle(fontFamily = FigtreeFamily, fontWeight = FontWeight.Bold,     fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.4).sp),
    headlineLarge  = TextStyle(fontFamily = FigtreeFamily, fontWeight = FontWeight.Bold,     fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.3).sp),
    headlineMedium = TextStyle(fontFamily = FigtreeFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp, letterSpacing = (-0.2).sp),
    headlineSmall  = TextStyle(fontFamily = FigtreeFamily, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp, letterSpacing = (-0.1).sp),
    titleLarge     = TextStyle(fontFamily = FigtreeFamily, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleMedium    = TextStyle(fontFamily = FigtreeFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    titleSmall     = TextStyle(fontFamily = FigtreeFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 19.sp),
    bodyLarge      = TextStyle(fontFamily = FigtreeFamily, fontWeight = FontWeight.Medium,   fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium     = TextStyle(fontFamily = FigtreeFamily, fontWeight = FontWeight.Medium,   fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall      = TextStyle(fontFamily = FigtreeFamily, fontWeight = FontWeight.Medium,   fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge     = TextStyle(fontFamily = FigtreeFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp),
    labelMedium    = TextStyle(fontFamily = FigtreeFamily, fontWeight = FontWeight.Medium,   fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall     = TextStyle(fontFamily = FigtreeFamily, fontWeight = FontWeight.Medium,   fontSize = 11.sp, lineHeight = 14.sp),
    caption        = TextStyle(fontFamily = FigtreeFamily, fontWeight = FontWeight.Medium,   fontSize = 11.sp, lineHeight = 15.sp),
    mono           = TextStyle(fontFamily = FigtreeFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp, fontFeatureSettings = "tnum")
)

// ── Spacing ───────────────────────────────────────────────────────────────────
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

val DefaultSpacing = AURISSpacing()

// ── Composition Locals ────────────────────────────────────────────────────────
val LocalAURISColors          = compositionLocalOf { ForestColorScheme }
val LocalAURISTypo            = staticCompositionLocalOf { DefaultTypography }
val LocalAURISSpacing         = staticCompositionLocalOf { DefaultSpacing }
val LocalAppTheme             = compositionLocalOf { AppTheme.FOREST }
val LocalReducedMotion        = compositionLocalOf { false }
val LocalHapticsEnabled       = compositionLocalOf { true }
val LocalGlassBlurRadius      = compositionLocalOf { 22f }
val LocalLiquidRefraction     = compositionLocalOf { true }
val LocalAccentController     = staticCompositionLocalOf<AURISAccentController> {
    error("AURISAccentController not provided")
}

object AURIScutTheme {
    val colors: AURISColorScheme
        @Composable get() = LocalAURISColors.current
    val typography: AURISTypography
        @Composable get() = LocalAURISTypo.current
    val spacing: AURISSpacing
        @Composable get() = LocalAURISSpacing.current
    val theme: AppTheme
        @Composable get() = LocalAppTheme.current
    val reducedMotion: Boolean
        @Composable get() = LocalReducedMotion.current
    val hapticsEnabled: Boolean
        @Composable get() = LocalHapticsEnabled.current
    val glassBlurRadius: Float
        @Composable get() = LocalGlassBlurRadius.current
    val liquidRefractionEnabled: Boolean
        @Composable get() = LocalLiquidRefraction.current
    val accentController: AURISAccentController
        @Composable get() = LocalAccentController.current
}

@Composable
fun AURIScutTheme(
    appTheme: AppTheme = AppTheme.FOREST,
    reducedMotionPref: Boolean = false,
    hapticsEnabled: Boolean = true,
    glassBlurRadius: Float = 22f,
    liquidRefractionEnabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemReducedMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
    val reducedMotion = reducedMotionPref || systemReducedMotion

    val hueAnimatable = remember { Animatable(0f) }
    val accentController = remember(hueAnimatable) { AURISAccentController(hueAnimatable) }

    val targetBase = when (appTheme) {
        AppTheme.AURORA       -> AuroraColorScheme
        AppTheme.DAYLIGHT     -> DaylightColorScheme
        AppTheme.EMBER        -> EmberColorScheme
        AppTheme.FOREST       -> ForestColorScheme
        AppTheme.SLATE_VIOLET -> SlateVioletColorScheme
    }

    // Spec: "Transitions between themes take 0.7 to 0.9 seconds" -> 800ms
    val themeSpec = remember(reducedMotion) {
        tween<Color>(
            durationMillis = if (reducedMotion) 0 else 800,
            easing = FastOutSlowInEasing
        )
    }

    val background       by animateColorAsState(targetBase.background, themeSpec, label = "bg")
    val surface          by animateColorAsState(targetBase.surface, themeSpec, label = "surf")
    val surfaceElevated  by animateColorAsState(targetBase.surfaceElevated, themeSpec, label = "surfEl")
    val surfaceHighest   by animateColorAsState(targetBase.surfaceHighest, themeSpec, label = "surfHi")
    val glassFill        by animateColorAsState(targetBase.glassFill, themeSpec, label = "glassF")
    val glassHighlight   by animateColorAsState(targetBase.glassHighlight, themeSpec, label = "glassH")
    val border           by animateColorAsState(targetBase.border, themeSpec, label = "border")
    val borderSubtle     by animateColorAsState(targetBase.borderSubtle, themeSpec, label = "borderS")
    val textPrimary      by animateColorAsState(targetBase.textPrimary, themeSpec, label = "txtP")
    val textSecondary    by animateColorAsState(targetBase.textSecondary, themeSpec, label = "txtS")
    val textTertiary     by animateColorAsState(targetBase.textTertiary, themeSpec, label = "txtT")
    val textDisabled     by animateColorAsState(targetBase.textDisabled, themeSpec, label = "txtD")
    val baseAccent       by animateColorAsState(targetBase.accent, themeSpec, label = "acc")
    val baseAccentLight  by animateColorAsState(targetBase.accentLight, themeSpec, label = "accL")
    val baseAccentDark   by animateColorAsState(targetBase.accentDark, themeSpec, label = "accD")
    val baseAccentCont   by animateColorAsState(targetBase.accentContainer, themeSpec, label = "accC")
    val baseTeal         by animateColorAsState(targetBase.teal, themeSpec, label = "teal")
    val baseTealCont     by animateColorAsState(targetBase.tealContainer, themeSpec, label = "tealC")
    val timelineTrackBg  by animateColorAsState(targetBase.timelineTrackBg, themeSpec, label = "tlBg")
    val timelinePlayhead by animateColorAsState(targetBase.timelinePlayhead, themeSpec, label = "tlPh")
    val scrim            by animateColorAsState(targetBase.scrim, themeSpec, label = "scrim")
    val baseGlowPrimary  by animateColorAsState(targetBase.glowPrimary, themeSpec, label = "glow1")
    val baseGlowSecond   by animateColorAsState(targetBase.glowSecondary, themeSpec, label = "glow2")
    val baseGlowThird    by animateColorAsState(targetBase.glowTertiary, themeSpec, label = "glow3")

    val liveColors = remember(
        targetBase.isLight, background, surface, surfaceElevated, surfaceHighest,
        glassFill, glassHighlight, border, borderSubtle,
        textPrimary, textSecondary, textTertiary, textDisabled,
        baseAccent, baseAccentLight, baseAccentDark, baseAccentCont,
        baseTeal, baseTealCont, timelineTrackBg, timelinePlayhead, scrim,
        baseGlowPrimary, baseGlowSecond, baseGlowThird,
        targetBase.glassBarOpacity, targetBase.glassRimStrength
    ) {
        AURISColorScheme(
            isLight           = targetBase.isLight,
            background        = background,
            surface           = surface,
            surfaceElevated   = surfaceElevated,
            surfaceHighest    = surfaceHighest,
            glassFill         = glassFill,
            glassHighlight    = glassHighlight,
            border            = border,
            borderSubtle      = borderSubtle,
            textPrimary       = textPrimary,
            textSecondary     = textSecondary,
            textTertiary      = textTertiary,
            textDisabled      = textDisabled,
            accent            = baseAccent,
            accentLight       = baseAccentLight,
            accentDark        = baseAccentDark,
            accentContainer   = baseAccentCont,
            teal              = baseTeal,
            tealContainer     = baseTealCont,
            success           = targetBase.success,
            warning           = targetBase.warning,
            error             = targetBase.error,
            info              = targetBase.info,
            timelineTrackBg   = timelineTrackBg,
            timelineClipVideo = baseAccent,
            timelineClipAudio = baseTeal,
            timelineClipText  = targetBase.timelineClipText,
            timelinePlayhead  = timelinePlayhead,
            scrim             = scrim,
            glowPrimary       = baseGlowPrimary,
            glowSecondary     = baseGlowSecond,
            glowTertiary      = baseGlowThird,
            glassBarOpacity   = targetBase.glassBarOpacity,
            glassRimStrength  = targetBase.glassRimStrength
        )
    }

    val m3Scheme = remember(liveColors) {
        if (liveColors.isLight) {
            lightColorScheme(
                primary = liveColors.accent,
                onPrimary = Color.White,
                primaryContainer = liveColors.accentContainer,
                onPrimaryContainer = liveColors.accentDark,
                secondary = liveColors.teal,
                onSecondary = Color.White,
                background = liveColors.background,
                onBackground = liveColors.textPrimary,
                surface = liveColors.surface,
                onSurface = liveColors.textPrimary,
                surfaceVariant = liveColors.surfaceElevated,
                onSurfaceVariant = liveColors.textSecondary,
                outline = liveColors.border,
                error = liveColors.error
            )
        } else {
            darkColorScheme(
                primary = liveColors.accent,
                onPrimary = Color.White,
                primaryContainer = liveColors.accentContainer,
                onPrimaryContainer = liveColors.accentLight,
                secondary = liveColors.teal,
                onSecondary = Color(0xFF061614),
                background = liveColors.background,
                onBackground = liveColors.textPrimary,
                surface = liveColors.surface,
                onSurface = liveColors.textPrimary,
                surfaceVariant = liveColors.surfaceElevated,
                onSurfaceVariant = liveColors.textSecondary,
                outline = liveColors.border,
                error = liveColors.error
            )
        }
    }

    val m3Typography = remember {
        Typography(
            displayLarge   = DefaultTypography.displayLarge,
            displayMedium  = DefaultTypography.displayMedium,
            headlineLarge  = DefaultTypography.headlineLarge,
            headlineMedium = DefaultTypography.headlineMedium,
            headlineSmall  = DefaultTypography.headlineSmall,
            titleLarge     = DefaultTypography.titleLarge,
            titleMedium    = DefaultTypography.titleMedium,
            titleSmall     = DefaultTypography.titleSmall,
            bodyLarge      = DefaultTypography.bodyLarge,
            bodyMedium     = DefaultTypography.bodyMedium,
            bodySmall      = DefaultTypography.bodySmall,
            labelLarge     = DefaultTypography.labelLarge,
            labelMedium    = DefaultTypography.labelMedium,
            labelSmall     = DefaultTypography.labelSmall
        )
    }

    CompositionLocalProvider(
        LocalAURISColors      provides liveColors,
        LocalAURISTypo        provides DefaultTypography,
        LocalAURISSpacing     provides DefaultSpacing,
        LocalAppTheme         provides appTheme,
        LocalReducedMotion    provides reducedMotion,
        LocalHapticsEnabled   provides hapticsEnabled,
        LocalGlassBlurRadius  provides glassBlurRadius,
        LocalLiquidRefraction provides liquidRefractionEnabled,
        LocalAccentController provides accentController
    ) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = m3Typography,
            content = content
        )
    }
}
