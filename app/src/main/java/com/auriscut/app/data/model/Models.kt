package com.auriscut.app.data.model

import java.util.UUID

// ── Project ────────────────────────────────────────────────────────────────────
data class Project(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Untitled Project",
    val folderName: String = "Drafts",
    val createdAt: Long = System.currentTimeMillis(),
    val modifiedAt: Long = System.currentTimeMillis(),
    val duration: Long = 0L,          // ms
    val resolution: Resolution = Resolution.HD_1080,
    val frameRate: FrameRate = FrameRate.FPS_30,
    val aspectRatio: AspectRatio = AspectRatio.VERTICAL_9_16,
    val thumbnailPath: String? = null,
    val tracks: List<Track> = emptyList(),
    val markers: List<TimelineMarker> = emptyList(),
    val projectFilePath: String = "",
    val isArchived: Boolean = false,
    val isTrashed: Boolean = false
)

data class TimelineMarker(
    val id: String = UUID.randomUUID().toString(),
    val timeMs: Long,
    val label: String = "Marker",
    val isBeatMarker: Boolean = false
)

// ── Track & Clip ───────────────────────────────────────────────────────────────
enum class TrackType { VIDEO, OVERLAY, TEXT, SUBTITLE, AUDIO, SFX, VOICEOVER }

data class Track(
    val id: String = UUID.randomUUID().toString(),
    val type: TrackType,
    val name: String = "",
    val clips: List<Clip> = emptyList(),
    val isMuted: Boolean = false,
    val isLocked: Boolean = false,
    val isHidden: Boolean = false,
    val volume: Float = 1f
)

data class Clip(
    val id: String = UUID.randomUUID().toString(),
    val mediaUri: String = "",
    val label: String = "",
    val type: ClipType = ClipType.VIDEO,
    val startTimeMs: Long = 0L,         // position on timeline
    val durationMs: Long = 0L,          // visible duration on timeline
    val sourceDurationMs: Long = 0L,    // un-trimmed source length
    val trimStartMs: Long = 0L,         // trim from source start
    val trimEndMs: Long = 0L,           // trim from source end
    val speed: Float = 1f,
    val volume: Float = 1f,
    val fadeInMs: Long = 0L,
    val fadeOutMs: Long = 0L,
    val isMuted: Boolean = false,
    val opacity: Float = 1f,
    val transform: Transform = Transform(),
    val colorGrade: ColorGrade = ColorGrade(),
    val colorPreset: ColorPreset = ColorPreset.NONE,
    val filterIntensity: Float = 1f,
    val effects: List<EffectItem> = emptyList(),
    val keyframes: List<Keyframe> = emptyList(),
    val blendMode: BlendMode = BlendMode.NORMAL,
    val isReversed: Boolean = false,
    val transition: TransitionItem? = null,
    val textData: TextClipData? = null,
    val waveform: List<Float> = emptyList(),
    val maskShape: MaskShape = MaskShape.NONE,
    val maskScale: Float = 0.78f,
    val maskCenterX: Float = 0.5f,
    val maskCenterY: Float = 0.5f,
    val maskFeather: Float = 0.25f,
    val maskRotation: Float = 0f,
    val stabilizeLevel: StabilizeLevel = StabilizeLevel.OFF,
    val stabilizeStrength: Float = 0f,
    val clipAnimation: ClipAnimation = ClipAnimation.NONE,
    val clipAnimationDurationMs: Long = 600L,
    val clipAnimationIntensity: Float = 1f,
    val pitchSemitones: Float = 0f,
    val motionBlurStrength: Float = 0f,
    val motionBlurShutterAngle: Float = 180f,
    val motionBlurDirectionDeg: Float = 0f,
    val motionBlurSamples: Int = 8,
    val motionBlurGenerated: Boolean = false,
    val motionBlur: MotionBlurConfig = MotionBlurConfig(),
    val speedCurve: List<SpeedCurvePoint> = emptyList(),
    val speedCurvePreset: String = "Normal",
    val chromaKey: ChromaKeyConfig = ChromaKeyConfig()
) {
    /** True when the clip has an active multi-point velocity speed ramp curve. */
    val hasSpeedCurve: Boolean
        get() = speedCurve.size >= 2 && speedCurve.any { kotlin.math.abs(it.speed - 1f) > 0.03f }

    /** True only when this clip is an actual video clip that supports frame-based Motion Blur. */
    val supportsMotionBlur: Boolean
        get() = type == ClipType.VIDEO

    /** Human-readable explanation when Motion Blur is disabled for non-video items. */
    fun motionBlurDisabledReason(): String? = when (type) {
        ClipType.VIDEO -> null
        ClipType.IMAGE -> "Motion Blur is only available for video clips. Images do not have frame-to-frame motion."
        ClipType.TEXT -> "Motion Blur is only available for video clips, not text or caption layers."
        ClipType.AUDIO -> "Motion Blur is only available for video clips, not audio tracks."
        ClipType.STICKER -> "Motion Blur is only available for video clips, not stickers or overlays."
    }

    /**
     * Resolves active MotionBlurConfig while remaining 100% backwards-compatible
     * with older projects saved before v2.1.0 that used flat motionBlurStrength fields.
     */
    fun effectiveMotionBlur(): MotionBlurConfig {
        if (type != ClipType.VIDEO) {
            return MotionBlurConfig(enabled = false, blur = 0f, blend = 0f)
        }
        val cfg = motionBlur
        if (cfg.blur > 0.005f || cfg.blend > 0.005f || cfg.enabled || cfg.strength > 0.005f || cfg.zoomBlur > 0.01f) {
            return cfg
        }
        if (motionBlurStrength > 0.01f) {
            return MotionBlurConfig(
                enabled = true,
                blur = motionBlurStrength.coerceIn(0f, 1f),
                blend = 0.50f,
                strength = motionBlurStrength.coerceIn(0f, 1f),
                shutterAngle = motionBlurShutterAngle.coerceIn(45f, 360f),
                angleDeg = motionBlurDirectionDeg,
                sampling = when {
                    motionBlurSamples <= 4 -> MotionSamplingQuality.LOW
                    motionBlurSamples <= 8 -> MotionSamplingQuality.MEDIUM
                    motionBlurSamples <= 12 -> MotionSamplingQuality.HIGH
                    else -> MotionSamplingQuality.ULTRA
                },
                generated = motionBlurGenerated
            )
        }
        return cfg
    }
}

enum class MotionBlurTemporalDirection(val label: String, val key: String) {
    FORWARD("Forward", "forward"),
    BACKWARD("Backward", "backward"),
    BOTH("Both", "both");

    companion object {
        val selectableOptions: List<MotionBlurTemporalDirection> = listOf(
            FORWARD,
            BACKWARD,
            BOTH
        )
    }
}

enum class MotionBlurPasses(val label: String, val count: Int) {
    ONE_TIME("1 Time", 1),
    TWO_TIMES("2 Times", 2),
    FOUR_TIMES("4 Times", 4),
    SIX_TIMES("6 Times", 6),
    // Backwards-compatible enum entries for previously saved JSON projects
    ONCE("1 Time", 1),
    THREE_TIMES("2 Times", 2),
    FIVE_TIMES("4 Times", 4);

    companion object {
        val selectableOptions: List<MotionBlurPasses> = listOf(
            ONE_TIME,
            TWO_TIMES,
            FOUR_TIMES,
            SIX_TIMES
        )

        fun fromCount(count: Int): MotionBlurPasses = when {
            count <= 1 -> ONE_TIME
            count <= 2 -> TWO_TIMES
            count <= 4 -> FOUR_TIMES
            else -> SIX_TIMES
        }
    }
}

enum class MotionBlurDirection(val label: String) {
    AUTO("Auto"),
    HORIZONTAL("Horizontal"),
    VERTICAL("Vertical"),
    DIAGONAL("Diagonal"),
    RADIAL("Radial")
}

enum class MotionSamplingQuality(val label: String, val samples: Int) {
    LOW("Low", 4),
    MEDIUM("Medium", 8),
    HIGH("High", 12),
    ULTRA("Ultra", 16)
}

enum class PreviewQuality(val label: String, val blurScale: Float) {
    FAST("Fast", 0.55f),
    BALANCED("Balanced", 0.85f),
    HIGH("High", 1.0f)
}

/**
 * Structured, editable Motion Blur effect data stored per video clip:
 * - effectType: "motion_blur"
 * - blur: 0..1 (UI range 0–100, default 0)
 * - blend: 0..1 (UI range 0–100, default 0)
 * - temporalDirection: FORWARD / BACKWARD / BOTH (default BOTH)
 * - times: 1 / 2 / 4 / 6 (default 1)
 * - enabled: true / false
 */
data class MotionBlurConfig(
    val effectType: String = "motion_blur",
    val enabled: Boolean = false,
    val blur: Float = 0f,                // 0..1 (CapCut Blur slider 0..100, default 0)
    val blend: Float = 0f,               // 0..1 (CapCut Blend slider 0..100, default 0)
    val temporalDirection: MotionBlurTemporalDirection? = MotionBlurTemporalDirection.BOTH,
    val passes: MotionBlurPasses? = MotionBlurPasses.ONE_TIME,
    val times: Int = 1,                  // 1, 2, 4, or 6 passes
    val analyzedVectors: List<Float> = emptyList(), // Triplets [dx, dy, motionMagnitude] across clip timeline
    val strength: Float = 0f,            // 0..1 synced with blur for keyframe compatibility
    val amount: Float = 1.0f,            // 0..1 blur intensity multiplier
    val direction: MotionBlurDirection = MotionBlurDirection.AUTO,
    val angleDeg: Float = 0f,            // 0..360 directional blur angle
    val shutterAngle: Float = 180f,      // 45, 90, 180, 270, 360
    val sampling: MotionSamplingQuality = MotionSamplingQuality.MEDIUM,
    val speedSensitivity: Float = 0.65f, // 0..1 response to motion speed
    val smoothness: Float = 0.60f,       // 0..1 smooth motion falloff
    val zoomBlur: Float = 0f,            // 0..1 optional zoom-based motion blur
    val generated: Boolean = false
) {
    val resolvedDirection: MotionBlurTemporalDirection
        get() = temporalDirection ?: MotionBlurTemporalDirection.BOTH

    val resolvedPasses: MotionBlurPasses
        get() = when {
            times in listOf(2, 4, 6) -> MotionBlurPasses.fromCount(times)
            passes != null -> MotionBlurPasses.fromCount(passes.count)
            else -> MotionBlurPasses.ONE_TIME
        }

    /** Effective 0..1 blur strength (0 disables the effect completely). */
    val effectiveBlur: Float
        get() = maxOf(blur, if (enabled) strength else 0f).coerceIn(0f, 1f)

    /**
     * Effective 0..1 neighboring frame overlap weight.
     * 0 = minimal frame overlap (avoids ghosting, applies only tight directional pixel-shift smoothing on moving edges);
     * higher values (up to 100) increase neighboring frame blending and motion trails.
     */
    val effectiveBlendWeight: Float
        get() = (0.18f + blend.coerceIn(0f, 1f) * 0.82f).coerceIn(0f, 1f)

    val isActive: Boolean
        get() = effectiveBlur > 0.005f || (enabled && zoomBlur > 0.01f)
}

enum class MaskShape(val label: String) {
    NONE("None"),
    CIRCLE("Circle"),
    ROUNDED("Rounded"),
    SPLIT_H("Split H"),
    CINEMA_BAR("Cinema 2.39"),
    HEART_VIGNETTE("Vignette")
}

enum class StabilizeLevel(val label: String, val cropFactor: Float) {
    OFF("Off", 1.0f),
    STANDARD("Standard", 1.08f),
    CINEMA("Cinema Smooth", 1.16f)
}

enum class ClipAnimation(val label: String) {
    NONE("None"),
    FADE_IN("Fade In"),
    ZOOM_IN("Zoom In"),
    ZOOM_OUT("Zoom Out"),
    SLIDE_UP("Slide Up"),
    SLIDE_LEFT("Slide Left"),
    SWING("Swing")
}

enum class ClipType { VIDEO, IMAGE, AUDIO, TEXT, STICKER }

data class Transform(
    val positionX: Float = 0f,          // normalized -1..1
    val positionY: Float = 0f,          // normalized -1..1
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val rotation: Float = 0f,           // degrees
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val cropLeft: Float = 0f,           // 0..0.45
    val cropTop: Float = 0f,
    val cropRight: Float = 0f,
    val cropBottom: Float = 0f
)

data class SpeedCurvePoint(
    val position: Float,                // 0f..1f normalized timeline position along clip
    val speed: Float                    // 0.2f..4.0f playback speed multiplier
)

data class ChromaKeyConfig(
    val enabled: Boolean = false,
    val keyColor: Long = 0xFF00D856,    // ARGB key color (default chroma green)
    val strength: Float = 0.36f,        // 0..1 keying threshold
    val feather: Float = 0.22f,         // 0..1 edge softness
    val spillSuppression: Float = 0.45f // 0..1 edge color spill removal
)

data class HslChannelAdjustment(
    val hue: Float = 0f,                // -1..1 (-30°..+30°)
    val saturation: Float = 0f,         // -1..1
    val luminance: Float = 0f           // -1..1
) {
    fun isDefault(): Boolean = hue == 0f && saturation == 0f && luminance == 0f
}

data class ColorGrade(
    val brightness: Float = 0f,         // -1..1
    val contrast: Float = 0f,           // -1..1
    val saturation: Float = 0f,         // -1..1
    val exposure: Float = 0f,           // -1..1
    val temperature: Float = 0f,        // -1..1
    val tint: Float = 0f,               // -1..1
    val highlights: Float = 0f,         // -1..1
    val shadows: Float = 0f,            // -1..1
    val whites: Float = 0f,             // -1..1
    val blacks: Float = 0f,             // -1..1
    val sharpen: Float = 0f,            // 0..1
    val fade: Float = 0f,               // 0..1
    val vignette: Float = 0f,           // 0..1
    val grain: Float = 0f,              // 0..1
    val hslChannels: Map<String, HslChannelAdjustment> = emptyMap(),
    val lutPath: String = "",
    val lutName: String = "",
    val lutIntensity: Float = 0.85f
) {
    fun hasHslAdjustments(): Boolean = hslChannels.values.any { !it.isDefault() }
    fun hasLut(): Boolean = lutPath.isNotBlank() && lutIntensity > 0.01f

    fun isDefault(): Boolean =
        brightness == 0f && contrast == 0f && saturation == 0f && exposure == 0f &&
        temperature == 0f && tint == 0f && highlights == 0f && shadows == 0f &&
        whites == 0f && blacks == 0f && sharpen == 0f && fade == 0f &&
        vignette == 0f && grain == 0f && !hasHslAdjustments() && !hasLut()
}

enum class ColorPreset(val label: String, val grade: ColorGrade) {
    NONE("Original", ColorGrade()),
    VIVID("Vivid", ColorGrade(contrast = 0.22f, saturation = 0.35f, sharpen = 0.25f)),
    CINEMATIC("Cinema", ColorGrade(contrast = 0.25f, saturation = -0.1f, temperature = -0.12f, shadows = -0.18f, vignette = 0.3f)),
    WARM("Golden", ColorGrade(temperature = 0.35f, saturation = 0.15f, highlights = 0.1f, brightness = 0.05f)),
    COOL("Arctic", ColorGrade(temperature = -0.35f, contrast = 0.12f, tint = -0.08f)),
    VINTAGE("Vintage", ColorGrade(fade = 0.35f, temperature = 0.18f, saturation = -0.22f, grain = 0.25f, vignette = 0.2f)),
    BW("Mono", ColorGrade(saturation = -1f, contrast = 0.3f, blacks = -0.1f)),
    MOODY("Moody", ColorGrade(exposure = -0.15f, contrast = 0.28f, saturation = -0.2f, shadows = -0.25f, vignette = 0.35f)),
    CRISP("Crisp", ColorGrade(contrast = 0.18f, sharpen = 0.45f, highlights = 0.12f, whites = 0.1f));
}

data class EffectItem(
    val id: String = UUID.randomUUID().toString(),
    val effectType: EffectType,
    val intensity: Float = 0.5f,
    val params: Map<String, Float> = emptyMap()
)

enum class EffectCategory(val label: String) {
    ALL("All"),
    MOTION("Motion"),
    CINEMA("Cinema"),
    GLITCH("Glitch"),
    RETRO("Retro")
}

enum class EffectType(val label: String, val category: EffectCategory = EffectCategory.CINEMA) {
    MOTION_BLUR("Motion Blur", EffectCategory.MOTION),
    RADIAL_BLUR("Radial Blur", EffectCategory.MOTION),
    ZOOM_BLUR("Zoom Blur", EffectCategory.MOTION),
    SHAKE("Camera Shake", EffectCategory.MOTION),
    BLUR("Gaussian Blur", EffectCategory.CINEMA),
    BLOOM("Soft Bloom", EffectCategory.CINEMA),
    HALATION("Film Halation", EffectCategory.CINEMA),
    DREAMY_HAZE("Dreamy Haze", EffectCategory.CINEMA),
    GLOW("Studio Glow", EffectCategory.CINEMA),
    LENS_FLARE("Lens Flare", EffectCategory.CINEMA),
    LIGHT_LEAK("Light Leak", EffectCategory.CINEMA),
    CHROMATIC_ABERRATION("Chromatic", EffectCategory.GLITCH),
    RGB_SPLIT("RGB Split", EffectCategory.GLITCH),
    GLITCH("Digital Glitch", EffectCategory.GLITCH),
    FLASH("Beat Flash", EffectCategory.GLITCH),
    DISTORTION("Wave Warp", EffectCategory.GLITCH),
    EDGE_GLOW("Edge Neon", EffectCategory.GLITCH),
    VHS("VHS Tape", EffectCategory.RETRO),
    CRT_SCANLINE("CRT Scanline", EffectCategory.RETRO),
    FILM_GRAIN("35mm Grain", EffectCategory.RETRO),
    HALFTONE("Halftone", EffectCategory.RETRO),
    MOSAIC("Pixel Mosaic", EffectCategory.RETRO),
    NOISE("Analog Noise", EffectCategory.RETRO)
}

data class TransitionItem(
    val type: TransitionType = TransitionType.FADE,
    val durationMs: Long = 500L
)

enum class TransitionType(val label: String) {
    FADE("Fade"),
    DISSOLVE("Dissolve"),
    CROSSFADE("Crossfade"),
    ZOOM_IN("Zoom In"),
    ZOOM_OUT("Zoom Out"),
    SLIDE_LEFT("Slide Left"),
    SLIDE_RIGHT("Slide Right"),
    SLIDE_UP("Slide Up"),
    SLIDE_DOWN("Slide Down"),
    SWIPE("Swipe"),
    SPIN("Spin"),
    BLUR("Blur"),
    GLITCH("Glitch"),
    FLASH("Flash"),
    WHIP_PAN("Whip Pan"),
    WARP("Warp"),
    RGB_SPLIT("RGB Split"),
    MASK("Mask")
}

data class Keyframe(
    val id: String = UUID.randomUUID().toString(),
    val timeMs: Long = 0L,              // local to clip start (0..durationMs)
    val property: KeyframeProperty,
    val value: Float = 0f,
    val easing: EasingType = EasingType.EASE_IN_OUT
)

enum class KeyframeProperty(val label: String, val min: Float, val max: Float, val defaultVal: Float) {
    POSITION_X("Pos X", -1f, 1f, 0f),
    POSITION_Y("Pos Y", -1f, 1f, 0f),
    SCALE_X("Scale", 0.1f, 3f, 1f),
    SCALE_Y("Scale Y", 0.1f, 3f, 1f),
    ROTATION("Rotate", -360f, 360f, 0f),
    OPACITY("Opacity", 0f, 1f, 1f),
    VOLUME("Volume", 0f, 2f, 1f),
    BLUR("Blur", 0f, 1f, 0f),
    BRIGHTNESS("Bright", -1f, 1f, 0f),
    SATURATION("Sat", -1f, 1f, 0f),
    MOTION_BLUR_STRENGTH("MB Strength", 0f, 1f, 0.5f),
    MOTION_BLUR_ANGLE("MB Angle", 0f, 360f, 0f),
    MOTION_BLUR_ZOOM("MB Zoom", 0f, 1f, 0f)
}

enum class EasingType(val label: String) {
    LINEAR("Linear"),
    EASE_IN("Ease In"),
    EASE_OUT("Ease Out"),
    EASE_IN_OUT("Ease In-Out"),
    BEZIER("Bezier")
}

enum class BlendMode(val label: String) {
    NORMAL("Normal"),
    MULTIPLY("Multiply"),
    SCREEN("Screen"),
    OVERLAY("Overlay"),
    DARKEN("Darken"),
    LIGHTEN("Lighten"),
    COLOR_DODGE("Color Dodge"),
    COLOR_BURN("Color Burn"),
    HARD_LIGHT("Hard Light"),
    SOFT_LIGHT("Soft Light"),
    DIFFERENCE("Difference"),
    EXCLUSION("Exclusion")
}

enum class TextFillMode(val label: String) {
    SOLID("Solid"),
    GRADIENT("Gradient"),
    VIDEO_MASK("Video Mask")
}

enum class TextAnimLoopMode(val label: String) {
    IN("In"),
    OUT("Out"),
    LOOP("Loop"),
    FOLLOW_VOICE("Follow Voice")
}

data class TextClipData(
    val text: String = "Double tap to edit",
    val fontFamily: String = "Sans",
    val fontStyleId: String = "",
    val customFontPath: String? = null,
    val fontSize: Float = 28f,
    val fontWeight: Int = 700,
    val isItalic: Boolean = false,
    val isAllCaps: Boolean = false,
    val color: Long = 0xFFFFFFFF,
    val secondaryColor: Long = 0xFF2EEEDB,
    val fillMode: TextFillMode = TextFillMode.SOLID,
    val backgroundColor: Long = 0x00000000,
    val alignment: TextAlignment = TextAlignment.CENTER,
    val outlineColor: Long = 0xFF000000,
    val outlineWidth: Float = 2f,
    val shadowColor: Long = 0x99000000,
    val shadowDx: Float = 2f,
    val shadowDy: Float = 2f,
    val shadowRadius: Float = 4f,
    val glowColor: Long = 0xFF2EEEDB,
    val glowIntensity: Float = 0f,
    val depth3d: Float = 0f,
    val depth3dColor: Long = 0xFF1A103C,
    val reflectionEnabled: Boolean = false,
    val reflectionAlpha: Float = 0.35f,
    val curveAngle: Float = 0f,
    val textOpacity: Float = 1f,
    val letterSpacing: Float = 0f,
    val lineHeight: Float = 1.2f,
    val lineSpacing: Float = 1.0f,
    val animation: TextAnimation = TextAnimation.NONE,
    val animLoopMode: TextAnimLoopMode = TextAnimLoopMode.IN,
    val isVertical: Boolean = false,
    val isCurved: Boolean = false,
    val wordHighlightEnabled: Boolean = false,
    val captionStyle: CaptionStyle = CaptionStyle.CLEAN,
    val speakerId: Int = 1,
    val speakerLabel: String = "",
    val emphasisWords: List<String> = emptyList(),
    val dynamicPositionEnabled: Boolean = false,
    val followObjectTracking: Boolean = false
)

enum class CaptionStyle(val label: String) {
    CLEAN("Clean"),
    BOLD("Bold"),
    OUTLINE("Outline"),
    HORMOZI("Hormozi"),
    KARAOKE("Karaoke"),
    NEON_GLOW("Neon Glow"),
    SPEAKER_TAG("Speaker Tag")
}

data class CaptionStylePreset(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val style: CaptionStyle = CaptionStyle.CLEAN,
    val wordHighlightEnabled: Boolean = true,
    val fontSize: Float = 20f,
    val isAllCaps: Boolean = false,
    val fontStyleId: String = "",
    val customFontPath: String? = null
)

enum class TextAlignment { LEFT, CENTER, RIGHT }
enum class TextAnimation(val label: String) {
    NONE("None"),
    WORD_SYNC("Word Sync"),
    KARAOKE("Karaoke Fill"),
    POP_UP_WORDS("Pop-up Words"),
    BOUNCE("Bounce"),
    SHAKE("Voice Shake"),
    ZOOM("Zoom In"),
    TYPEWRITER("Typewriter"),
    FOLLOW_VOICE("Follow Voice"),
    DYNAMIC_POS("Dynamic Pos"),
    EMPHASIS("Emphasis"),
    BOUNCING_BALL("Bouncing Ball"),
    ROLLING_3D("Rolling 3D"),
    FADE_IN("Fade In"),
    SLIDE_UP("Slide Up"),
    SLIDE_DOWN("Slide Down")
}

// ── Project Settings ───────────────────────────────────────────────────────────
enum class Resolution(val width: Int, val height: Int, val label: String) {
    SD_480(854, 480, "480p"),
    HD_720(1280, 720, "720p"),
    HD_1080(1920, 1080, "1080p"),
    QHD_2K(2560, 1440, "2K"),
    UHD_4K(3840, 2160, "4K")
}

enum class FrameRate(val fps: Int, val label: String) {
    FPS_24(24, "24 fps"),
    FPS_25(25, "25 fps"),
    FPS_30(30, "30 fps"),
    FPS_50(50, "50 fps"),
    FPS_60(60, "60 fps"),
    FPS_120(120, "120 fps")
}

enum class AspectRatio(val w: Int, val h: Int, val label: String) {
    VERTICAL_9_16(9, 16, "9:16"),
    PORTRAIT_4_5(4, 5, "4:5"),
    SQUARE_1_1(1, 1, "1:1"),
    HORIZONTAL_16_9(16, 9, "16:9"),
    HORIZONTAL_4_3(4, 3, "4:3"),
    WIDESCREEN_21_9(21, 9, "21:9")
}

// ── Export Settings ────────────────────────────────────────────────────────────
data class ExportSettings(
    val resolution: Resolution = Resolution.HD_1080,
    val frameRate: FrameRate = FrameRate.FPS_30,
    val format: ExportFormat = ExportFormat.MP4,
    val codec: VideoCodec = VideoCodec.H264,
    val quality: ExportQuality = ExportQuality.HIGH,
    val bitrateMbps: Int = 12,
    val fileName: String = "AURIScut_export",
    val includeWatermark: Boolean = false
)

enum class ExportFormat(val ext: String, val mimeType: String) {
    MP4("mp4", "video/mp4"),
    MOV("mov", "video/quicktime"),
    WEBM("webm", "video/webm")
}

enum class VideoCodec(val label: String) {
    H264("H.264 (AVC)"),
    H265("H.265 (HEVC)"),
    AV1("AV1")
}

enum class ExportQuality(val label: String) {
    DRAFT("Draft"),
    STANDARD("Standard"),
    HIGH("High"),
    CUSTOM("Custom")
}

// ── Media Library Item ─────────────────────────────────────────────────────────
data class MediaItem(
    val id: String = UUID.randomUUID().toString(),
    val uri: String,
    val type: MediaItemType,
    val name: String = "",
    val durationMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val sizeBytes: Long = 0L,
    val dateAdded: Long = System.currentTimeMillis(),
    val isFavorite: Boolean = false
)

enum class MediaItemType { VIDEO, AUDIO, IMAGE }

// ── Timeline State ─────────────────────────────────────────────────────────────
data class TimelineState(
    val playheadMs: Long = 0L,
    val durationMs: Long = 0L,
    val zoom: Float = 1f,
    val scrollOffsetMs: Long = 0L,
    val isPlaying: Boolean = false,
    val selectedClipId: String? = null,
    val selectedTrackId: String? = null,
    val isSnapping: Boolean = true,
    val showWaveforms: Boolean = true,
    val showThumbnails: Boolean = true,
    val isExpanded: Boolean = true,
    val showSafeZones: Boolean = false,
    val isPreviewMuted: Boolean = false,
    val snapGuideMs: Long? = null
)

// ── Tool Panel ─────────────────────────────────────────────────────────────────
enum class ToolPanel {
    TRIM, SPEED, FILTERS, ADJUST, CROP, ANIMATION, STABILIZE, MASK, OVERLAY, CHROMA_KEY,
    TEXT, AUDIO, CAPTIONS, MOTION_BLUR,
    MEDIA, STICKERS, EFFECTS, TRANSITIONS, TRANSFORM, KEYFRAMES, AI_STUDIO, NONE
}

// ── App Theme (Liquid-Glass 5 Themes: Ocean, Sunset, Aurora, Midnight, Sakura) ──
enum class AppTheme(val label: String, val subtitle: String, val isLight: Boolean) {
    FOREST("Ocean", "Deep abyssal blue · Cyan glass", false),
    EMBER("Sunset", "Warm twilight · Coral & amber glass", false),
    SLATE_VIOLET("Aurora", "Emerald & violet polar glow", false),
    AURORA("Midnight", "Obsidian night · Electric indigo", false),
    DAYLIGHT("Sakura", "Soft blossom mist · Dark plum icons", true)
}

// ── Templates ──────────────────────────────────────────────────────────────────
data class ProjectTemplate(
    val id: String,
    val name: String,
    val category: String,
    val description: String,
    val aspectRatio: AspectRatio,
    val resolution: Resolution,
    val frameRate: FrameRate,
    val durationSec: Int,
    val accentColorHex: Long,
    val starterTitles: List<String>
)

// ── Undo/Redo ──────────────────────────────────────────────────────────────────
sealed class EditorAction {
    data class Snapshot(val description: String, val project: Project) : EditorAction()
}
