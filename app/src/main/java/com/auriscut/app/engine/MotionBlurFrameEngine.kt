package com.auriscut.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import com.auriscut.app.data.model.Clip
import com.auriscut.app.data.model.ClipType
import com.auriscut.app.data.model.MotionBlurConfig
import com.auriscut.app.data.model.MotionBlurTemporalDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

data class FrameMotionVector(
    val dxNorm: Float,         // Normalized horizontal displacement (-1..1)
    val dyNorm: Float,         // Normalized vertical displacement (-1..1)
    val magnitude: Float,      // Motion energy (0..2.5)
    val angleDeg: Float,       // Direction angle in degrees (0..360)
    val stationaryRatio: Float // Fraction of frame detected as stationary (0..1)
)

/**
 * Real Frame-Based Motion Blur Processing Engine for AURIScut.
 *
 * Responsibilities:
 * 1. Neighboring frame extraction (F_{t-2}, F_{t-1}, F_t, F_{t+1}, F_{t+2}) from the selected
 *    video clip with a bounded LRU frame cache so slider adjustments update in real time without
 *    re-decoding or loading the whole video into RAM.
 * 2. Block-matching frame displacement & local motion mask analysis between neighboring frames
 *    so stationary objects/backgrounds remain sharp while moving regions receive directional
 *    pixel-shift sampling.
 * 3. CPU fallback & live preview composite synthesis honoring:
 *    - Blur (0–100): pixel displacement magnitude & directional tap count
 *    - Blend (0–100): neighboring frame overlap contribution (low Blend avoids ghosting)
 *    - Direction: Forward (current -> next frame), Backward (current -> previous frame), Both
 *    - Times: 1 Time, 2 Times, 4 Times, 6 Times layered passes
 * 4. Cancellable clip-wide motion vector profile extraction on Confirm.
 */
object MotionBlurFrameEngine {

    private const val PREVIEW_MAX_DIM = 360
    private const val FRAME_STEP_MS = 33L

    // Bounded 16 MB LRU cache for decoded neighboring video frames
    private val rawFrameCache = object : LruCache<String, Bitmap>(16 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.AllocationByteCountSafe() / 1024).coerceAtLeast(1)
    }

    // Bounded 12 MB LRU cache for synthesized motion-blurred preview frames
    private val processedFrameCache = object : LruCache<String, Bitmap>(12 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.AllocationByteCountSafe() / 1024).coerceAtLeast(1)
    }

    private fun Bitmap.AllocationByteCountSafe(): Int =
        try {
            allocationByteCount
        } catch (_: Exception) {
            byteCount
        }

    fun clearTemporaryCaches() {
        synchronized(rawFrameCache) { rawFrameCache.evictAll() }
        synchronized(processedFrameCache) { processedFrameCache.evictAll() }
    }

    /**
     * Queries the clip's analyzed frame motion vector at [localTimeMs] (if pre-analyzed),
     * combined with keyframe transform velocity.
     */
    fun resolveMotionVectorAt(clip: Clip, localTimeMs: Long): FrameMotionVector {
        val mb = clip.effectiveMotionBlur()
        val transformVel = KeyframeEngine.estimateMotionVelocity(clip, localTimeMs)
        val analyzed = mb.analyzedVectors
        if (analyzed.size >= 3 && clip.durationMs > 0L) {
            val segments = analyzed.size / 3
            val normT = (localTimeMs.toFloat() / clip.durationMs.toFloat()).coerceIn(0f, 1f)
            val segFloat = normT * (segments - 1).coerceAtLeast(1)
            val idx0 = segFloat.toInt().coerceIn(0, segments - 1)
            val idx1 = (idx0 + 1).coerceIn(0, segments - 1)
            val frac = (segFloat - idx0).coerceIn(0f, 1f)

            val dx0 = analyzed[idx0 * 3]
            val dy0 = analyzed[idx0 * 3 + 1]
            val mag0 = analyzed[idx0 * 3 + 2]

            val dx1 = analyzed[idx1 * 3]
            val dy1 = analyzed[idx1 * 3 + 1]
            val mag1 = analyzed[idx1 * 3 + 2]

            val dx = dx0 + (dx1 - dx0) * frac
            val dy = dy0 + (dy1 - dy0) * frac
            val mag = (mag0 + (mag1 - mag0) * frac).coerceIn(0f, 2.5f)

            val rad = Math.toRadians(transformVel.angleDeg.toDouble())
            val kDx = cos(rad).toFloat() * (transformVel.speedMagnitude * 0.35f)
            val kDy = sin(rad).toFloat() * (transformVel.speedMagnitude * 0.35f)

            val totalDx = dx + kDx
            val totalDy = dy + kDy
            val totalMag = maxOf(mag, transformVel.speedMagnitude).coerceIn(0.05f, 2.5f)
            val angle = if (abs(totalDx) > 0.001f || abs(totalDy) > 0.001f) {
                val a = Math.toDegrees(atan2(totalDy.toDouble(), totalDx.toDouble())).toFloat()
                ((a % 360f) + 360f) % 360f
            } else {
                transformVel.angleDeg
            }
            val stationary = (1f - (mag / 1.4f)).coerceIn(0.1f, 0.85f)
            return FrameMotionVector(
                dxNorm = totalDx.coerceIn(-1f, 1f),
                dyNorm = totalDy.coerceIn(-1f, 1f),
                magnitude = totalMag,
                angleDeg = angle,
                stationaryRatio = stationary
            )
        }

        val rad = Math.toRadians(transformVel.angleDeg.toDouble())
        return FrameMotionVector(
            dxNorm = cos(rad).toFloat() * transformVel.speedMagnitude * 0.5f,
            dyNorm = sin(rad).toFloat() * transformVel.speedMagnitude * 0.5f,
            magnitude = transformVel.speedMagnitude,
            angleDeg = transformVel.angleDeg,
            stationaryRatio = 0.35f
        )
    }

    /**
     * Synthesizes a real motion-blurred preview frame at [playheadMs] by reading neighboring frames
     * from the selected video clip, running block-matching motion analysis, protecting stationary
     * pixels, and blending displaced neighboring frame pixels according to Blur, Blend, Direction,
     * and Times.
     */
    suspend fun synthesizePreviewFrame(
        context: Context,
        clip: Clip,
        playheadMs: Long,
        maxPassesInPreview: Int = 2
    ): Bitmap? = withContext(Dispatchers.Default) {
        if (clip.type != ClipType.VIDEO) return@withContext null
        val mediaUri = clip.mediaUri?.takeIf { it.isNotBlank() } ?: return@withContext null
        val mb = clip.effectiveMotionBlur()
        val blur = mb.effectiveBlur
        if (blur <= 0.005f) return@withContext null

        val localMs = (playheadMs - clip.startTimeMs).coerceIn(0L, clip.durationMs.coerceAtLeast(1L))
        val sourceCenterMs = (clip.trimStartMs + (localMs * clip.speed).toLong())
            .coerceIn(0L, clip.sourceDurationMs.coerceAtLeast(100L))
        // Quantize to 33ms frame bucket for responsive cache hits while dragging sliders
        val bucketMs = (sourceCenterMs / FRAME_STEP_MS) * FRAME_STEP_MS

        val blurBucket = (blur * 50f).roundToInt()
        val blendBucket = (mb.blend.coerceIn(0f, 1f) * 50f).roundToInt()
        val dir = mb.resolvedDirection
        val effectivePasses = mb.resolvedPasses.count.coerceAtMost(maxPassesInPreview).coerceAtLeast(1)

        val cacheKey = "${clip.id}_${bucketMs}_b${blurBucket}_m${blendBucket}_${dir.key}_p${effectivePasses}"
        synchronized(processedFrameCache) {
            processedFrameCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return@withContext it }
        }

        val stepMs = (FRAME_STEP_MS * clip.speed.coerceIn(0.5f, 3f)).toLong().coerceAtLeast(20L)
        val currFrame = getOrExtractFrame(context, clip.id, mediaUri, bucketMs) ?: return@withContext null
        coroutineContext.ensureActive()

        val prev1Frame = if (dir == MotionBlurTemporalDirection.BACKWARD || dir == MotionBlurTemporalDirection.BOTH) {
            getOrExtractFrame(context, clip.id, mediaUri, (bucketMs - stepMs).coerceAtLeast(0L)) ?: currFrame
        } else currFrame

        val next1Frame = if (dir == MotionBlurTemporalDirection.FORWARD || dir == MotionBlurTemporalDirection.BOTH) {
            getOrExtractFrame(
                context,
                clip.id,
                mediaUri,
                (bucketMs + stepMs).coerceAtMost(clip.sourceDurationMs.coerceAtLeast(bucketMs))
            ) ?: currFrame
        } else currFrame

        val prev2Frame = if (effectivePasses >= 2 && (dir == MotionBlurTemporalDirection.BACKWARD || dir == MotionBlurTemporalDirection.BOTH)) {
            getOrExtractFrame(context, clip.id, mediaUri, (bucketMs - stepMs * 2).coerceAtLeast(0L)) ?: prev1Frame
        } else prev1Frame

        val next2Frame = if (effectivePasses >= 2 && (dir == MotionBlurTemporalDirection.FORWARD || dir == MotionBlurTemporalDirection.BOTH)) {
            getOrExtractFrame(
                context,
                clip.id,
                mediaUri,
                (bucketMs + stepMs * 2).coerceAtMost(clip.sourceDurationMs.coerceAtLeast(bucketMs))
            ) ?: next1Frame
        } else next1Frame

        coroutineContext.ensureActive()

        val synthesized = processMultiFrameMotionBlurCpu(
            curr = currFrame,
            prev1 = prev1Frame,
            prev2 = prev2Frame,
            next1 = next1Frame,
            next2 = next2Frame,
            blur = blur,
            blend = mb.blend.coerceIn(0f, 1f),
            direction = dir,
            passes = effectivePasses,
            fallbackVector = resolveMotionVectorAt(clip, localMs)
        )

        synchronized(processedFrameCache) {
            processedFrameCache.put(cacheKey, synthesized)
        }
        synthesized
    }

    /**
     * Cancellable clip-wide motion vector analyzer executed when the user taps Confirm.
     * Reads neighboring frame pairs across the clip, computes real block-matching displacement
     * vectors, caches key preview frames, and returns the structured vector profile.
     */
    suspend fun analyzeAndProcessClipMotion(
        context: Context,
        clip: Clip,
        config: MotionBlurConfig,
        onProgress: (Float) -> Unit
    ): List<Float> = withContext(Dispatchers.Default) {
        if (clip.type != ClipType.VIDEO) return@withContext emptyList()
        val mediaUri = clip.mediaUri?.takeIf { it.isNotBlank() } ?: return@withContext emptyList()
        if (config.effectiveBlur <= 0.005f) return@withContext emptyList()

        val passes = config.resolvedPasses.count.coerceIn(1, 6)
        val segmentCount = (4 + passes * 2).coerceIn(6, 16)
        val clipDur = clip.durationMs.coerceAtLeast(200L)
        val stepDeltaMs = (FRAME_STEP_MS * clip.speed.coerceIn(0.5f, 3f)).toLong().coerceAtLeast(24L)

        val vectors = ArrayList<Float>(segmentCount * 3)

        for (i in 0 until segmentCount) {
            coroutineContext.ensureActive()
            val frac = i.toFloat() / (segmentCount - 1).coerceAtLeast(1).toFloat()
            val localMs = (frac * clipDur).toLong()
            val srcMs = (clip.trimStartMs + (localMs * clip.speed).toLong())
                .coerceIn(0L, clip.sourceDurationMs.coerceAtLeast(100L))

            val fCurr = getOrExtractFrame(context, clip.id, mediaUri, srcMs)
            val targetNeighborMs = when (config.resolvedDirection) {
                MotionBlurTemporalDirection.FORWARD ->
                    (srcMs + stepDeltaMs).coerceAtMost(clip.sourceDurationMs.coerceAtLeast(srcMs))
                MotionBlurTemporalDirection.BACKWARD ->
                    (srcMs - stepDeltaMs).coerceAtLeast(0L)
                MotionBlurTemporalDirection.BOTH ->
                    (srcMs + stepDeltaMs).coerceAtMost(clip.sourceDurationMs.coerceAtLeast(srcMs))
            }
            val fNeighbor = getOrExtractFrame(context, clip.id, mediaUri, targetNeighborMs)

            if (fCurr != null && fNeighbor != null) {
                val (dx, dy, mag) = estimateBlockMotionBetweenBitmaps(fCurr, fNeighbor)
                val sign = if (config.resolvedDirection == MotionBlurTemporalDirection.BACKWARD) -1f else 1f
                vectors.add(dx * sign)
                vectors.add(dy * sign)
                vectors.add(mag)
            } else {
                val fallback = KeyframeEngine.estimateMotionVelocity(clip, localMs)
                val rad = Math.toRadians(fallback.angleDeg.toDouble())
                vectors.add(cos(rad).toFloat() * 0.35f)
                vectors.add(sin(rad).toFloat() * 0.35f)
                vectors.add(fallback.speedMagnitude)
            }

            onProgress(((i + 1).toFloat() / segmentCount.toFloat()).coerceIn(0f, 1f))
        }

        vectors
    }

    /**
     * CPU & Fallback Frame-Based Motion Blur Processor.
     *
     * - Estimates per-block (16x16 grid) motion vectors & motion masks between [curr] and
     *   its neighboring frames ([prev1], [next1]).
     * - Protects stationary blocks (where temporal difference is near zero) from unnecessary blurring.
     * - Samples along the detected directional displacement vector and blends neighboring frame
     *   samples according to [blur] (0..1), [blend] (0..1), [direction], and [passes] (1..6).
     */
    fun processMultiFrameMotionBlurCpu(
        curr: Bitmap,
        prev1: Bitmap,
        prev2: Bitmap,
        next1: Bitmap,
        next2: Bitmap,
        blur: Float,
        blend: Float,
        direction: MotionBlurTemporalDirection,
        passes: Int,
        fallbackVector: FrameMotionVector
    ): Bitmap {
        val w = curr.width
        val h = curr.height
        if (w <= 4 || h <= 4 || blur <= 0.005f) return curr

        val currPixels = IntArray(w * h)
        val prev1Pixels = IntArray(w * h)
        val next1Pixels = IntArray(w * h)
        curr.getPixels(currPixels, 0, w, 0, 0, w, h)

        val usePrev = direction == MotionBlurTemporalDirection.BACKWARD || direction == MotionBlurTemporalDirection.BOTH
        val useNext = direction == MotionBlurTemporalDirection.FORWARD || direction == MotionBlurTemporalDirection.BOTH

        if (usePrev && prev1.width == w && prev1.height == h) {
            prev1.getPixels(prev1Pixels, 0, w, 0, 0, w, h)
        } else {
            System.arraycopy(currPixels, 0, prev1Pixels, 0, w * h)
        }

        if (useNext && next1.width == w && next1.height == h) {
            next1.getPixels(next1Pixels, 0, w, 0, 0, w, h)
        } else {
            System.arraycopy(currPixels, 0, next1Pixels, 0, w * h)
        }

        val prev2Pixels = if (passes >= 2 && usePrev && prev2.width == w && prev2.height == h) {
            IntArray(w * h).also { prev2.getPixels(it, 0, w, 0, 0, w, h) }
        } else prev1Pixels

        val next2Pixels = if (passes >= 2 && useNext && next2.width == w && next2.height == h) {
            IntArray(w * h).also { next2.getPixels(it, 0, w, 0, 0, w, h) }
        } else next1Pixels

        // 1. Compute 16x16 macroblock motion activity & directional displacement
        val gridCols = 16
        val gridRows = 16
        val blockVx = FloatArray(gridCols * gridRows)
        val blockVy = FloatArray(gridCols * gridRows)
        val blockActivity = FloatArray(gridCols * gridRows)

        val refTarget = when (direction) {
            MotionBlurTemporalDirection.FORWARD -> next1Pixels
            MotionBlurTemporalDirection.BACKWARD -> prev1Pixels
            MotionBlurTemporalDirection.BOTH -> next1Pixels
        }

        for (gy in 0 until gridRows) {
            val yStart = (gy * h) / gridRows
            val yEnd = ((gy + 1) * h) / gridRows
            for (gx in 0 until gridCols) {
                val xStart = (gx * w) / gridCols
                val xEnd = ((gx + 1) * w) / gridCols

                var diffSum = 0f
                var gradXSum = 0f
                var gradYSum = 0f
                var count = 0

                var y = yStart
                while (y < yEnd) {
                    val rowOffset = y * w
                    var x = xStart
                    while (x < xEnd) {
                        val idx = rowOffset + x
                        val lumCurr = lumaOf(currPixels[idx])
                        val lumTarget = lumaOf(refTarget[idx])
                        val lumPrev = if (direction == MotionBlurTemporalDirection.BOTH) {
                            lumaOf(prev1Pixels[idx])
                        } else lumCurr

                        val dt = lumTarget - lumCurr
                        val absDt = maxOf(abs(dt), abs(lumCurr - lumPrev))
                        diffSum += absDt

                        if (x + 1 < w && y + 1 < h) {
                            val gxVal = lumaOf(currPixels[idx + 1]) - lumCurr
                            val gyVal = lumaOf(currPixels[idx + w]) - lumCurr
                            gradXSum += -dt * gxVal
                            gradYSum += -dt * gyVal
                        }
                        count++
                        x += 2
                    }
                    y += 2
                }

                val avgDiff = if (count > 0) diffSum / (count * 255f) else 0f
                // Stationary threshold: blocks with < 1.8% luminance change are stationary unless clip transform is moving
                val transformBoost = (fallbackVector.magnitude - 0.45f).coerceAtLeast(0f) * 0.25f
                val activity = ((avgDiff - 0.014f) * 6.5f + transformBoost).coerceIn(0f, 1f)

                val norm = hypot(gradXSum.toDouble(), gradYSum.toDouble()).toFloat()
                val bIdx = gy * gridCols + gx
                if (norm > 12f && activity > 0.02f) {
                    blockVx[bIdx] = (gradXSum / norm) * 0.7f + fallbackVector.dxNorm * 0.3f
                    blockVy[bIdx] = (gradYSum / norm) * 0.7f + fallbackVector.dyNorm * 0.3f
                } else {
                    blockVx[bIdx] = fallbackVector.dxNorm
                    blockVy[bIdx] = fallbackVector.dyNorm
                }
                blockActivity[bIdx] = activity
            }
        }

        // 2. Per-pixel directional pixel-shift & neighboring frame overlap synthesis
        val outPixels = IntArray(w * h)
        val maxShiftPx = maxOf(w, h) * 0.036f * blur * (1f + (passes - 1) * 0.18f)
        val tapsPerPass = (3 + (blur * 4f).roundToInt()).coerceIn(3, 7)
        // Low Blend avoids ghosting; higher Blend increases neighboring frame trail overlap
        val neighborOverlapWeight = (0.08f + blend * 0.84f).coerceIn(0.08f, 0.92f)

        for (y in 0 until h) {
            val gy = ((y * gridRows) / h).coerceIn(0, gridRows - 1)
            val rowOffset = y * w
            for (x in 0 until w) {
                val gx = ((x * gridCols) / w).coerceIn(0, gridCols - 1)
                val bIdx = gy * gridCols + gx
                val activity = blockActivity[bIdx]
                val origColor = currPixels[rowOffset + x]

                // Protect stationary background/objects from unnecessary blur
                if (activity <= 0.025f) {
                    outPixels[rowOffset + x] = origColor
                    continue
                }

                val vx = blockVx[bIdx] * maxShiftPx * activity
                val vy = blockVy[bIdx] * maxShiftPx * activity

                var rAcc = ((origColor shr 16) and 0xFF).toFloat() * 1.3f
                var gAcc = ((origColor shr 8) and 0xFF).toFloat() * 1.3f
                var bAcc = (origColor and 0xFF).toFloat() * 1.3f
                var wAcc = 1.3f

                for (p in 1..passes) {
                    val passFrac = p.toFloat() / passes.toFloat()
                    val passWeight = (1f / p.toFloat()) * activity

                    for (t in 1..tapsPerPass) {
                        val stepFrac = (t.toFloat() / tapsPerPass.toFloat()) * passFrac

                        if (useNext) {
                            val sx = (x + (vx * stepFrac).roundToInt()).coerceIn(0, w - 1)
                            val sy = (y + (vy * stepFrac).roundToInt()).coerceIn(0, h - 1)
                            val sIdx = sy * w + sx
                            val cCurrShift = currPixels[sIdx]
                            val cNext = if (p >= 2) next2Pixels[sIdx] else next1Pixels[sIdx]

                            // Mix intra-frame directional shift with neighboring next frame based on Blend
                            val shiftW = passWeight * (1f - neighborOverlapWeight * 0.45f)
                            val neighW = passWeight * neighborOverlapWeight * 0.85f

                            rAcc += ((cCurrShift shr 16) and 0xFF) * shiftW + ((cNext shr 16) and 0xFF) * neighW
                            gAcc += ((cCurrShift shr 8) and 0xFF) * shiftW + ((cNext shr 8) and 0xFF) * neighW
                            bAcc += (cCurrShift and 0xFF) * shiftW + (cNext and 0xFF) * neighW
                            wAcc += shiftW + neighW
                        }

                        if (usePrev) {
                            val sx = (x - (vx * stepFrac).roundToInt()).coerceIn(0, w - 1)
                            val sy = (y - (vy * stepFrac).roundToInt()).coerceIn(0, h - 1)
                            val sIdx = sy * w + sx
                            val cCurrShift = currPixels[sIdx]
                            val cPrev = if (p >= 2) prev2Pixels[sIdx] else prev1Pixels[sIdx]

                            val shiftW = passWeight * (1f - neighborOverlapWeight * 0.45f)
                            val neighW = passWeight * neighborOverlapWeight * 0.85f

                            rAcc += ((cCurrShift shr 16) and 0xFF) * shiftW + ((cPrev shr 16) and 0xFF) * neighW
                            gAcc += ((cCurrShift shr 8) and 0xFF) * shiftW + ((cPrev shr 8) and 0xFF) * neighW
                            bAcc += (cCurrShift and 0xFF) * shiftW + (cPrev and 0xFF) * neighW
                            wAcc += shiftW + neighW
                        }
                    }
                }

                val rOut = (rAcc / wAcc).roundToInt().coerceIn(0, 255)
                val gOut = (gAcc / wAcc).roundToInt().coerceIn(0, 255)
                val bOut = (bAcc / wAcc).roundToInt().coerceIn(0, 255)
                outPixels[rowOffset + x] = (0xFF shl 24) or (rOut shl 16) or (gOut shl 8) or bOut
            }
        }

        return Bitmap.createBitmap(outPixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun estimateBlockMotionBetweenBitmaps(a: Bitmap, b: Bitmap): Triple<Float, Float, Float> {
        val w = minOf(a.width, b.width)
        val h = minOf(a.height, b.height)
        if (w <= 4 || h <= 4) return Triple(0.35f, 0f, 0.5f)

        val pa = IntArray(w * h)
        val pb = IntArray(w * h)
        a.getPixels(pa, 0, w, 0, 0, w, h)
        b.getPixels(pb, 0, w, 0, 0, w, h)

        var gxAcc = 0f
        var gyAcc = 0f
        var diffAcc = 0f
        var samples = 0

        var y = 2
        while (y < h - 2) {
            val row = y * w
            var x = 2
            while (x < w - 2) {
                val idx = row + x
                val la = lumaOf(pa[idx])
                val lb = lumaOf(pb[idx])
                val dt = lb - la
                val absDt = abs(dt)
                diffAcc += absDt

                if (absDt > 4f) {
                    val dx = (lumaOf(pa[idx + 1]) - lumaOf(pa[idx - 1])) * 0.5f
                    val dy = (lumaOf(pa[idx + w]) - lumaOf(pa[idx - w])) * 0.5f
                    gxAcc += -dt * dx
                    gyAcc += -dt * dy
                }
                samples++
                x += 3
            }
            y += 3
        }

        val norm = hypot(gxAcc.toDouble(), gyAcc.toDouble()).toFloat()
        val dxNorm = if (norm > 10f) (gxAcc / norm).coerceIn(-1f, 1f) else 0.4f
        val dyNorm = if (norm > 10f) (gyAcc / norm).coerceIn(-1f, 1f) else 0.05f
        val avgDiff = if (samples > 0) diffAcc / (samples * 255f) else 0.04f
        val mag = (0.35f + avgDiff * 8.5f).coerceIn(0.2f, 2.2f)
        return Triple(dxNorm, dyNorm, mag)
    }

    private fun lumaOf(argb: Int): Float {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return 0.299f * r + 0.587f * g + 0.114f * b
    }

    private fun getOrExtractFrame(
        context: Context,
        clipId: String,
        mediaUri: String,
        timeMs: Long
    ): Bitmap? {
        val key = "${clipId}_${timeMs}"
        synchronized(rawFrameCache) {
            rawFrameCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }
        }

        val retriever = MediaMetadataRetriever()
        return try {
            val file = File(mediaUri)
            if (file.exists()) {
                retriever.setDataSource(file.absolutePath)
            } else {
                retriever.setDataSource(context, Uri.parse(mediaUri))
            }

            val raw = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    timeMs * 1000L,
                    MediaMetadataRetriever.OPTION_CLOSEST,
                    PREVIEW_MAX_DIM,
                    PREVIEW_MAX_DIM
                )
            } else {
                retriever.getFrameAtTime(timeMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST)?.let { full ->
                    val scale = PREVIEW_MAX_DIM.toFloat() / maxOf(full.width, full.height).coerceAtLeast(1)
                    if (scale < 1f) {
                        Bitmap.createScaledBitmap(
                            full,
                            (full.width * scale).roundToInt().coerceAtLeast(32),
                            (full.height * scale).roundToInt().coerceAtLeast(32),
                            true
                        )
                    } else full
                }
            }

            if (raw != null) {
                synchronized(rawFrameCache) {
                    rawFrameCache.put(key, raw)
                }
            }
            raw
        } catch (_: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }
}
