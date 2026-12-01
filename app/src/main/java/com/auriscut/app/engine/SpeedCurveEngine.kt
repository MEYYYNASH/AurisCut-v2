package com.auriscut.app.engine

import androidx.media3.common.C
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.UnstableApi
import com.auriscut.app.data.model.Clip
import com.auriscut.app.data.model.SpeedCurvePoint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToLong

data class VelocityCurvePreset(
    val name: String,
    val description: String,
    val points: List<SpeedCurvePoint>
)

/**
 * Velocity / Speed Curve interpolation & Media3 SpeedProvider engine.
 * Drives both live ExoPlayer preview speed ramping and Media3 Transformer export parity.
 */
object SpeedCurveEngine {

    const val MIN_SPEED = 0.2f
    const val MAX_SPEED = 4.0f

    val presets: List<VelocityCurvePreset> = listOf(
        VelocityCurvePreset(
            name = "Normal",
            description = "Flat 1.0x speed",
            points = listOf(
                SpeedCurvePoint(0.0f, 1.0f),
                SpeedCurvePoint(0.5f, 1.0f),
                SpeedCurvePoint(1.0f, 1.0f)
            )
        ),
        VelocityCurvePreset(
            name = "Montage",
            description = "Fast intro into beat-drop slow-mo",
            points = listOf(
                SpeedCurvePoint(0.0f, 2.2f),
                SpeedCurvePoint(0.22f, 2.6f),
                SpeedCurvePoint(0.45f, 0.45f),
                SpeedCurvePoint(0.75f, 0.55f),
                SpeedCurvePoint(1.0f, 2.2f)
            )
        ),
        VelocityCurvePreset(
            name = "Hero",
            description = "Dramatic mid-clip slow motion peak",
            points = listOf(
                SpeedCurvePoint(0.0f, 1.0f),
                SpeedCurvePoint(0.28f, 2.8f),
                SpeedCurvePoint(0.50f, 0.35f),
                SpeedCurvePoint(0.74f, 2.6f),
                SpeedCurvePoint(1.0f, 1.0f)
            )
        ),
        VelocityCurvePreset(
            name = "Bullet",
            description = "Ultra-fast punch into sharp freeze-slow",
            points = listOf(
                SpeedCurvePoint(0.0f, 3.2f),
                SpeedCurvePoint(0.32f, 0.35f),
                SpeedCurvePoint(0.68f, 0.35f),
                SpeedCurvePoint(1.0f, 3.0f)
            )
        ),
        VelocityCurvePreset(
            name = "Jump Cut",
            description = "Double rhythmic velocity surge",
            points = listOf(
                SpeedCurvePoint(0.0f, 2.4f),
                SpeedCurvePoint(0.25f, 0.55f),
                SpeedCurvePoint(0.50f, 2.6f),
                SpeedCurvePoint(0.75f, 0.55f),
                SpeedCurvePoint(1.0f, 2.4f)
            )
        ),
        VelocityCurvePreset(
            name = "Flash In",
            description = "Fast whip-in settling to normal",
            points = listOf(
                SpeedCurvePoint(0.0f, 3.4f),
                SpeedCurvePoint(0.25f, 1.6f),
                SpeedCurvePoint(0.55f, 1.0f),
                SpeedCurvePoint(1.0f, 1.0f)
            )
        ),
        VelocityCurvePreset(
            name = "Flash Out",
            description = "Normal playback accelerating to exit",
            points = listOf(
                SpeedCurvePoint(0.0f, 1.0f),
                SpeedCurvePoint(0.45f, 1.0f),
                SpeedCurvePoint(0.75f, 1.8f),
                SpeedCurvePoint(1.0f, 3.4f)
            )
        )
    )

    fun normalizedPoints(points: List<SpeedCurvePoint>): List<SpeedCurvePoint> {
        if (points.size < 2) {
            return presets.first().points
        }
        val sorted = points
            .map { SpeedCurvePoint(it.position.coerceIn(0f, 1f), it.speed.coerceIn(MIN_SPEED, MAX_SPEED)) }
            .sortedBy { it.position }
            .toMutableList()

        if (sorted.first().position > 0.001f) {
            sorted.add(0, SpeedCurvePoint(0f, sorted.first().speed))
        } else {
            sorted[0] = sorted[0].copy(position = 0f)
        }
        if (sorted.last().position < 0.999f) {
            sorted.add(SpeedCurvePoint(1f, sorted.last().speed))
        } else {
            sorted[sorted.lastIndex] = sorted.last().copy(position = 1f)
        }
        return sorted
    }

    /**
     * Evaluates instantaneous playback speed at normalized timeline position [normPos] (0..1)
     * using smooth cosine interpolation between adjacent velocity control points.
     */
    fun evaluateSpeedAt(normPos: Float, points: List<SpeedCurvePoint>): Float {
        if (points.size < 2) return 1.0f
        val sorted = normalizedPoints(points)
        val x = normPos.coerceIn(0f, 1f)
        if (x <= sorted.first().position) return sorted.first().speed
        if (x >= sorted.last().position) return sorted.last().speed

        for (i in 0 until sorted.lastIndex) {
            val a = sorted[i]
            val b = sorted[i + 1]
            if (x in a.position..b.position) {
                val span = (b.position - a.position).coerceAtLeast(0.0001f)
                val t = ((x - a.position) / span).coerceIn(0f, 1f)
                // Smooth cosine easing prevents jarring speed jumps
                val eased = (1f - cos(t * PI).toFloat()) * 0.5f
                return (a.speed + (b.speed - a.speed) * eased).coerceIn(MIN_SPEED, MAX_SPEED)
            }
        }
        return sorted.last().speed
    }

    /**
     * Evaluates effective playback speed for a clip at local timeline time [localTimelineMs].
     */
    fun evaluateClipSpeedAt(clip: Clip, localTimelineMs: Long): Float {
        if (!clip.hasSpeedCurve) return clip.speed.coerceIn(MIN_SPEED, MAX_SPEED)
        val dur = clip.durationMs.coerceAtLeast(1L).toFloat()
        val norm = (localTimelineMs.toFloat() / dur).coerceIn(0f, 1f)
        return evaluateSpeedAt(norm, clip.speedCurve)
    }

    /**
     * Computes average speed over the full curve (used to recalculate timeline duration from source media).
     */
    fun computeAverageSpeed(points: List<SpeedCurvePoint>, samples: Int = 64): Float {
        if (points.size < 2) return 1.0f
        val sorted = normalizedPoints(points)
        var sum = 0.0
        for (i in 0 until samples) {
            val x = (i + 0.5f) / samples.toFloat()
            sum += evaluateSpeedAt(x, sorted)
        }
        return (sum / samples).toFloat().coerceIn(MIN_SPEED, MAX_SPEED)
    }

    /**
     * Integrates the velocity curve from 0..localTimelineMs to find the exact source media offset (in ms).
     */
    fun mapTimelineMsToSourceMs(
        clip: Clip,
        localTimelineMs: Long,
        steps: Int = 48
    ): Long {
        val clampedLocal = localTimelineMs.coerceIn(0L, clip.durationMs.coerceAtLeast(1L))
        if (!clip.hasSpeedCurve) {
            return clip.trimStartMs + (clampedLocal * clip.speed.coerceIn(MIN_SPEED, MAX_SPEED)).roundToLong()
        }
        val durMs = clip.durationMs.coerceAtLeast(1L).toFloat()
        val endNorm = (clampedLocal.toFloat() / durMs).coerceIn(0f, 1f)
        if (endNorm <= 0f) return clip.trimStartMs

        val sorted = normalizedPoints(clip.speedCurve)
        val dtNorm = endNorm / steps.toFloat()
        var integral = 0.0
        for (i in 0 until steps) {
            val midNorm = (i + 0.5f) * dtNorm
            integral += evaluateSpeedAt(midNorm, sorted) * dtNorm
        }
        val sourceDeltaMs = (integral * durMs).roundToLong()
        val maxSourceMs = clip.sourceDurationMs.coerceAtLeast(clip.trimStartMs + 250L)
        return (clip.trimStartMs + sourceDeltaMs).coerceIn(clip.trimStartMs, maxSourceMs)
    }

    /**
     * Builds a real Media3 [SpeedProvider] stepping smoothly across the clip's source timeline
     * so Media3 Transformer exports both video and audio with authentic velocity ramping.
     */
    @UnstableApi
    fun createMedia3SpeedProvider(clip: Clip): SpeedProvider {
        val sorted = normalizedPoints(clip.speedCurve)
        val sourceSpanUs = ((clip.sourceDurationMs - clip.trimStartMs - clip.trimEndMs)
            .takeIf { it > 250L } ?: (clip.durationMs * computeAverageSpeed(sorted)).roundToLong())
            .coerceAtLeast(250L) * 1000L

        val segments = 24
        val stepUs = (sourceSpanUs / segments).coerceAtLeast(10_000L)
        val segmentSpeeds = FloatArray(segments) { idx ->
            val norm = (idx + 0.5f) / segments.toFloat()
            evaluateSpeedAt(norm, sorted)
        }

        return object : SpeedProvider {
            override fun getSpeed(timeUs: Long): Float {
                if (timeUs <= 0L) return segmentSpeeds.first()
                val idx = (timeUs / stepUs).toInt().coerceIn(0, segments - 1)
                return segmentSpeeds[idx]
            }

            override fun getNextSpeedChangeTimeUs(timeUs: Long): Long {
                val currentIdx = (timeUs.coerceAtLeast(0L) / stepUs).toInt()
                val nextIdx = currentIdx + 1
                if (nextIdx >= segments) return C.TIME_UNSET
                return nextIdx * stepUs
            }
        }
    }
}
