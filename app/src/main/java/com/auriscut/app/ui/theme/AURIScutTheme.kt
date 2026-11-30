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
val SpaceGroteskFamily = FontFamily(Font(R.font.space_grotesk, FontWeight.Normal))
val PlusJakartaFamily  = FontFamily(Font(R.font.plus_jakarta_sans, FontWeight.Normal))
val JetBrainsMonoFamily = FontFamily(Font(R.font.jetbrains_mono, FontWeight.Normal))

// ── Color Palette Definitions ─────────────────────────────────────────────────
object AURISColors {
    // Aurora (near-black #07060c, violet #7c5cff, teal #2fd4c4)
    val AuroraBg            = Color(0xFF07060C)
    val AuroraSurface       = Color(0xFF110F1B)
    val AuroraElevated      = Color(0xFF191627)
    val AuroraHighest       = Color(0xFF231F36)
    val AuroraBorder        = Color(0x2BFFFFFF)
    val AuroraBorderSubtle  = Color(0x17FFFFFF)
    val AuroraAccent        = Color(0xFF7C5CFF)
    val AuroraAccentLight   = Color(0xFF9F87FF)
    val AuroraAccentDark    = Color(0xFF5A3CD6)
    val AuroraAccentCont    = Color(0xFF1D1538)
    val AuroraTeal          = Color(0xFF2FD4C4)
    val AuroraTealCont      = Color(0xFF0E2F2C)

    // Daylight (light #f5f3fb, white cards, violet & pink accents)
    val DaylightBg          = Color(0xFFF5F3FB)
    val DaylightSurface     = Color(0xFFFFFFFF)
    val DaylightElevated    = Color(0xFFF9F8FD)
    val DaylightHighest     = Color(0xFFECE8F7)
    val DaylightBorder      = Color(0x26221B3A)
    val DaylightBorderSubtle = Color(0x14221B3A)
    val DaylightAccent      = Color(0xFF7C5CFF)
    val DaylightAccentLight = Color(0xFF6644F0)
    val DaylightAccentDark  = Color(0xFF5132C7)
    val DaylightAccentCont  = Color(0xFFEDE8FF)
    val DaylightSecondary   = Color(0xFFEC4899)
    val DaylightSecondaryCont = Color(0xFFFCE7F3)

    // Ember (warm dark #0e0807, orange #ff7a3d, pink #ff3d7f)
    val EmberBg             = Color(0xFF0E0807)
    val EmberSurface        = Color(0xFF1A100E)
    val EmberElevated       = Color(0xFF241613)
    val EmberHighest        = Color(0xFF311E1A)
    val EmberBorder         = Color(0x2BFFDFD4)
    val EmberBorderSubtle   = Color(0x17FFDFD4)
    val EmberAccent         = Color(0xFFFF7A3D)
    val EmberAccentLight    = Color(0xFFFF9B6A)
    val EmberAccentDark     = Color(0xFFD9561C)
    val EmberAccentCont     = Color(0xFF331810)
    val EmberSecondary      = Color(0xFFFF3D7F)
    val EmberSecondaryCont  = Color(0xFF361221)

    // Shared status tones
    val Success             = Color(0xFF36D399)
    val Warning             = Color(0xFFFFB930)
    val Error               = Color(0xFFFF4D67)
    val Info                = Color(0xFF54A0FF)

    // Legacy aliases preserved for compatibility
    val Background          = AuroraBg
    val Surface             = AuroraSurface
    val SurfaceElevated     = AuroraElevated
    val SurfaceHighest      = AuroraHighest
    val Border              = AuroraBorder
    val BorderSubtle        = AuroraBorderSubtle
    val TextPrimary         = Color(0xFFF2F1FA)
    val TextSecondary       = Color(0xFFA29EC0)
    val TextTertiary        = Color(0xFF6B6687)
    val TextDisabled        = Color(0xFF423F59)
    val Accent              = AuroraAccent
    val AccentLight         = AuroraAccentLight
    val AccentDark          = AuroraAccentDark
    val AccentContainer     = AuroraAccentCont
    val Teal                = AuroraTeal
    val TealContainer       = AuroraTealCont
    val Scrim               = Color(0xCC000000)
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
    val teal: Color, // Secondary accent (Teal in Aurora, Pink in Daylight & Ember)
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
    val glowTertiary: Color
) {
    val secondaryAccent: Color get() = teal
}

val AuroraColorScheme = AURISColorScheme(
    isLight           = false,
    background        = AURISColors.AuroraBg,
    surface           = AURISColors.AuroraSurface,
    surfaceElevated   = AURISColors.AuroraElevated,
    surfaceHighest    = AURISColors.AuroraHighest,
    glassFill         = Color(0x12FFFFFF),
    glassHighlight    = Color(0x22FFFFFF),
    border            = AURISColors.AuroraBorder,
    borderSubtle      = AURISColors.AuroraBorderSubtle,
    textPrimary       = Color(0xFFF3F2FA),
    textSecondary     = Color(0xFFA4A0C2),
    textTertiary      = Color(0xFF6E6A8A),
    textDisabled      = Color(0xFF45415C),
    accent            = AURISColors.AuroraAccent,
    accentLight       = AURISColors.AuroraAccentLight,
    accentDark        = AURISColors.AuroraAccentDark,
    accentContainer   = AURISColors.AuroraAccentCont,
    teal              = AURISColors.AuroraTeal,
    tealContainer     = AURISColors.AuroraTealCont,
    success           = AURISColors.Success,
    warning           = AURISColors.Warning,
    error             = AURISColors.Error,
    info              = AURISColors.Info,
    timelineTrackBg   = Color(0xFF100E1A),
    timelineClipVideo = AURISColors.AuroraAccent,
    timelineClipAudio = AURISColors.AuroraTeal,
    timelineClipText  = Color(0xFFFFB930),
    timelinePlayhead  = Color(0xFFFFFFFF),
    scrim             = Color(0xCC07060C),
    glowPrimary       = Color(0xFF7C5CFF),
    glowSecondary     = Color(0xFF2FD4C4),
    glowTertiary      = Color(0xFFB54CFF)
)

val DaylightColorScheme = AURISColorScheme(
    isLight           = true,
    background        = AURISColors.DaylightBg,
    surface           = AURISColors.DaylightSurface,
    surfaceElevated   = AURISColors.DaylightElevated,
    surfaceHighest    = AURISColors.DaylightHighest,
    glassFill         = Color(0xD9FFFFFF),
    glassHighlight    = Color(0xFFFFFFFF),
    border            = AURISColors.DaylightBorder,
    borderSubtle      = AURISColors.DaylightBorderSubtle,
    textPrimary       = Color(0xFF141124),
    textSecondary     = Color(0xFF565070),
    textTertiary      = Color(0xFF8882A3),
    textDisabled      = Color(0xFFB7B2CC),
    accent            = AURISColors.DaylightAccent,
    accentLight       = AURISColors.DaylightAccentLight,
    accentDark        = AURISColors.DaylightAccentDark,
    accentContainer   = AURISColors.DaylightAccentCont,
    teal              = AURISColors.DaylightSecondary,
    tealContainer     = AURISColors.DaylightSecondaryCont,
    success           = Color(0xFF10B981),
    warning           = Color(0xFFF59E0B),
    error             = Color(0xFFE11D48),
    info              = Color(0xFF3B82F6),
    timelineTrackBg   = Color(0xFFEDEAF8),
    timelineClipVideo = AURISColors.DaylightAccent,
    timelineClipAudio = AURISColors.DaylightSecondary,
    timelineClipText  = Color(0xFFE68A00),
    timelinePlayhead  = Color(0xFF141124),
    scrim             = Color(0x88141124),
    glowPrimary       = Color(0xFF7C5CFF),
    glowSecondary     = Color(0xFFEC4899),
    glowTertiary      = Color(0xFF9F87FF)
)

val EmberColorScheme = AURISColorScheme(
    isLight           = false,
    background        = AURISColors.EmberBg,
    surface           = AURISColors.EmberSurface,
    surfaceElevated   = AURISColors.EmberElevated,
    surfaceHighest    = AURISColors.EmberHighest,
    glassFill         = Color(0x14FFE6DC),
    glassHighlight    = Color(0x26FFE6DC),
    border            = AURISColors.EmberBorder,
    borderSubtle      = AURISColors.EmberBorderSubtle,
    textPrimary       = Color(0xFFFCF3EF),
    textSecondary     = Color(0xFFC4A59C),
    textTertiary      = Color(0xFF8A6C63),
    textDisabled      = Color(0xFF54403A),
    accent            = AURISColors.EmberAccent,
    accentLight       = AURISColors.EmberAccentLight,
    accentDark        = AURISColors.EmberAccentDark,
    accentContainer   = AURISColors.EmberAccentCont,
    teal              = AURISColors.EmberSecondary,
    tealContainer     = AURISColors.EmberSecondaryCont,
    success           = Color(0xFF4ADE80),
    warning           = Color(0xFFFFC145),
    error             = Color(0xFFFF4D67),
    info              = Color(0xFF60A5FA),
    timelineTrackBg   = Color(0xFF140C0A),
    timelineClipVideo = AURISColors.EmberAccent,
    timelineClipAudio = AURISColors.EmberSecondary,
    timelineClipText  = Color(0xFFFFC145),
    timelinePlayhead  = Color(0xFFFFF5F0),
    scrim             = Color(0xCC0E0807),
    glowPrimary       = Color(0xFFFF7A3D),
    glowSecondary     = Color(0xFFFF3D7F),
    glowTertiary      = Color(0xFFFFA552)
)

val DarkColorScheme = AuroraColorScheme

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
                    durationMillis = 850,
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
    displayLarge   = TextStyle(fontFamily = SpaceGroteskFamily,  fontWeight = FontWeight.Bold,     fontSize = 32.sp, lineHeight = 38.sp, letterSpacing = (-0.6).sp),
    displayMedium  = TextStyle(fontFamily = SpaceGroteskFamily,  fontWeight = FontWeight.Bold,     fontSize = 27.sp, lineHeight = 34.sp, letterSpacing = (-0.5).sp),
    headlineLarge  = TextStyle(fontFamily = SpaceGroteskFamily,  fontWeight = FontWeight.Bold,     fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontFamily = SpaceGroteskFamily,  fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.3).sp),
    headlineSmall  = TextStyle(fontFamily = SpaceGroteskFamily,  fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp, letterSpacing = (-0.2).sp),
    titleLarge     = TextStyle(fontFamily = SpaceGroteskFamily,  fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleMedium    = TextStyle(fontFamily = PlusJakartaFamily,   fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    titleSmall     = TextStyle(fontFamily = PlusJakartaFamily,   fontWeight = FontWeight.Medium,   fontSize = 13.sp, lineHeight = 18.sp),
    bodyLarge      = TextStyle(fontFamily = PlusJakartaFamily,   fontWeight = FontWeight.Normal,   fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium     = TextStyle(fontFamily = PlusJakartaFamily,   fontWeight = FontWeight.Normal,   fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall      = TextStyle(fontFamily = PlusJakartaFamily,   fontWeight = FontWeight.Normal,   fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge     = TextStyle(fontFamily = PlusJakartaFamily,   fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.2.sp),
    labelMedium    = TextStyle(fontFamily = PlusJakartaFamily,   fontWeight = FontWeight.Medium,   fontSize = 11.sp, lineHeight = 15.sp, letterSpacing = 0.2.sp),
    labelSmall     = TextStyle(fontFamily = PlusJakartaFamily,   fontWeight = FontWeight.Medium,   fontSize = 10.sp, lineHeight = 14.sp, letterSpacing = 0.2.sp),
    caption        = TextStyle(fontFamily = PlusJakartaFamily,   fontWeight = FontWeight.Normal,   fontSize = 10.sp, lineHeight = 14.sp),
    mono           = TextStyle(fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Medium,   fontSize = 11.sp, lineHeight = 15.sp)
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
val LocalAURISColors     = compositionLocalOf { AuroraColorScheme }
val LocalAURISTypo       = staticCompositionLocalOf { DefaultTypography }
val LocalAURISSpacing    = staticCompositionLocalOf { DefaultSpacing }
val LocalAppTheme        = compositionLocalOf { AppTheme.AURORA }
val LocalReducedMotion   = compositionLocalOf { false }
val LocalHapticsEnabled  = compositionLocalOf { true }
val LocalAccentController = staticCompositionLocalOf<AURISAccentController> {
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
    val accentController: AURISAccentController
        @Composable get() = LocalAccentController.current
}

@Composable
fun AURIScutTheme(
    appTheme: AppTheme = AppTheme.AURORA,
    reducedMotionPref: Boolean = false,
    hapticsEnabled: Boolean = true,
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
        AppTheme.AURORA   -> AuroraColorScheme
        AppTheme.DAYLIGHT -> DaylightColorScheme
        AppTheme.EMBER    -> EmberColorScheme
    }

    val themeSpec = remember(reducedMotion) {
        tween<Color>(
            durationMillis = if (reducedMotion) 0 else 420,
            easing = FastOutSlowInEasing
        )
    }

    // Smooth cross-fade ONLY when user switches themes in Settings (zero recomposition on tab switches!)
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
        baseGlowPrimary, baseGlowSecond, baseGlowThird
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
            glowTertiary      = baseGlowThird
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
        LocalAccentController provides accentController
    ) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = m3Typography,
            content = content
        )
    }
}
