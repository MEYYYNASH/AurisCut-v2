package com.auriscut.app.engine

import com.auriscut.app.data.model.*
import kotlin.math.pow

data class EvaluatedClipState(
    val positionX: Float,
    val positionY: Float,
    val scaleX: Float,
    val scaleY: Float,
    val rotation: Float,
    val opacity: Float,
    val volume: Float,
    val brightness: Float,
    val saturation: Float,
    val motionBlurStrength: Float = 0f,
    val motionBlurAngle: Float = 0f,
    val motionBlurZoom: Float = 0f
)

data class MotionVelocitySample(
    val speedMagnitude: Float, // normalized 0..2.5
    val angleDeg: Float        // 0..360 derived movement vector angle
)

/**
 * Real timeline-based keyframe interpolation engine supporting Linear, EaseIn,
 * EaseOut, EaseInOut, and Cubic Bezier curves.
 */
object KeyframeEngine {

    fun evaluateClip(clip: Clip, timelineMs: Long): EvaluatedClipState {
        val localMs = (timelineMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        val mb = clip.effectiveMotionBlur()
        return EvaluatedClipState(
            positionX = evaluate(clip.keyframes, KeyframeProperty.POSITION_X, localMs, clip.transform.positionX),
            positionY = evaluate(clip.keyframes, KeyframeProperty.POSITION_Y, localMs, clip.transform.positionY),
            scaleX = evaluate(clip.keyframes, KeyframeProperty.SCALE_X, localMs, clip.transform.scaleX),
            scaleY = evaluate(clip.keyframes, KeyframeProperty.SCALE_Y, localMs, clip.transform.scaleY),
            rotation = evaluate(clip.keyframes, KeyframeProperty.ROTATION, localMs, clip.transform.rotation),
            opacity = evaluate(clip.keyframes, KeyframeProperty.OPACITY, localMs, clip.opacity).coerceIn(0f, 1f),
            volume = evaluate(clip.keyframes, KeyframeProperty.VOLUME, localMs, clip.volume).coerceIn(0f, 2f),
            brightness = evaluate(clip.keyframes, KeyframeProperty.BRIGHTNESS, localMs, clip.colorGrade.brightness),
            saturation = evaluate(clip.keyframes, KeyframeProperty.SATURATION, localMs, clip.colorGrade.saturation),
            motionBlurStrength = evaluate(clip.keyframes, KeyframeProperty.MOTION_BLUR_STRENGTH, localMs, mb.effectiveBlur).coerceIn(0f, 1f),
            motionBlurAngle = evaluate(clip.keyframes, KeyframeProperty.MOTION_BLUR_ANGLE, localMs, mb.angleDeg),
            motionBlurZoom = evaluate(clip.keyframes, KeyframeProperty.MOTION_BLUR_ZOOM, localMs, mb.zoomBlur).coerceIn(0f, 1f)
        )
    }

    /**
     * Estimates real local motion velocity & direction between [localTimeMs - deltaMs] and [localTimeMs]
     * from transform keyframes, clip entrance animations, and playback speed.
     */
    fun estimateMotionVelocity(clip: Clip, localTimeMs: Long, deltaMs: Long = 33L): MotionVelocitySample {
        val tNow = localTimeMs.coerceIn(0L, clip.durationMs.coerceAtLeast(1L))
        val tPrev = (tNow - deltaMs).coerceAtLeast(0L)

        val xNow = evaluate(clip.keyframes, KeyframeProperty.POSITION_X, tNow, clip.transform.positionX)
        val xPrev = evaluate(clip.keyframes, KeyframeProperty.POSITION_X, tPrev, clip.transform.positionX)
        val yNow = evaluate(clip.keyframes, KeyframeProperty.POSITION_Y, tNow, clip.transform.positionY)
        val yPrev = evaluate(clip.keyframes, KeyframeProperty.POSITION_Y, tPrev, clip.transform.positionY)
        val sxNow = evaluate(clip.keyframes, KeyframeProperty.SCALE_X, tNow, clip.transform.scaleX)
        val sxPrev = evaluate(clip.keyframes, KeyframeProperty.SCALE_X, tPrev, clip.transform.scaleX)
        val rotNow = evaluate(clip.keyframes, KeyframeProperty.ROTATION, tNow, clip.transform.rotation)
        val rotPrev = evaluate(clip.keyframes, KeyframeProperty.ROTATION, tPrev, clip.transform.rotation)

        val dx = xNow - xPrev
        val dy = yNow - yPrev
        val dScale = kotlin.math.abs(sxNow - sxPrev)
        val dRot = kotlin.math.abs(rotNow - rotPrev) / 45f

        val keyframeSpeed = (kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat() * 14f) + (dScale * 10f) + (dRot * 4f)
        val animBoost = if (clip.clipAnimation != ClipAnimation.NONE && tNow < clip.clipAnimationDurationMs) {
            val frac = 1f - (tNow.toFloat() / clip.clipAnimationDurationMs.coerceAtLeast(1L).toFloat())
            frac * 0.9f * clip.clipAnimationIntensity
        } else 0f

        val speedFactor = clip.speed.coerceIn(0.25f, 4f)
        val baseMotion = 0.45f * speedFactor
        val totalSpeed = (baseMotion + keyframeSpeed + animBoost).coerceIn(0.15f, 2.5f)

        val derivedAngle = if (kotlin.math.abs(dx) > 0.0005f || kotlin.math.abs(dy) > 0.0005f) {
            val rad = kotlin.math.atan2(dy.toDouble(), dx.toDouble())
            ((Math.toDegrees(rad).toFloat() % 360f) + 360f) % 360f
        } else {
            when (clip.clipAnimation) {
                ClipAnimation.SLIDE_UP -> 90f
                ClipAnimation.SLIDE_LEFT -> 180f
                else -> clip.effectiveMotionBlur().angleDeg
            }
        }
        return MotionVelocitySample(speedMagnitude = totalSpeed, angleDeg = derivedAngle)
    }

    fun evaluate(
        keyframes: List<Keyframe>,
        property: KeyframeProperty,
        localTimeMs: Long,
        fallbackValue: Float
    ): Float {
        val propFrames = keyframes
            .filter { it.property == property }
            .sortedBy { it.timeMs }

        if (propFrames.isEmpty()) return fallbackValue
        if (propFrames.size == 1) return propFrames.first().value
        if (localTimeMs <= propFrames.first().timeMs) return propFrames.first().value
        if (localTimeMs >= propFrames.last().timeMs) return propFrames.last().value

        for (i in 0 until propFrames.size - 1) {
            val k0 = propFrames[i]
            val k1 = propFrames[i + 1]
            if (localTimeMs in k0.timeMs..k1.timeMs) {
                val span = (k1.timeMs - k0.timeMs).coerceAtLeast(1L)
                val rawT = (localTimeMs - k0.timeMs).toFloat() / span.toFloat()
                val easedT = applyEasing(rawT, k1.easing)
                return k0.value + (k1.value - k0.value) * easedT
            }
        }
        return propFrames.last().value
    }

    fun applyEasing(t: Float, easing: EasingType): Float {
        val x = t.coerceIn(0f, 1f)
        return when (easing) {
            EasingType.LINEAR -> x
            EasingType.EASE_IN -> x * x * x
            EasingType.EASE_OUT -> 1f - (1f - x).pow(3)
            EasingType.EASE_IN_OUT ->
                if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).pow(3) / 2f
            EasingType.BEZIER -> {
                // Smooth cubic bezier approximation (0.25, 0.1, 0.25, 1.0)
                val inv = 1f - x
                3f * inv * inv * x * 0.15f + 3f * inv * x * x * 0.95f + x * x * x
            }
        }
    }
}
