package com.auriscut.app.engine

import android.content.Context
import android.opengl.GLES20
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.auriscut.app.data.model.Clip
import com.auriscut.app.data.model.ClipType
import com.auriscut.app.data.model.MotionBlurDirection
import com.auriscut.app.data.model.MotionBlurTemporalDirection
import java.nio.ByteBuffer
import kotlin.math.cos
import kotlin.math.sin

/**
 * Real OpenGL ES 2.0 Multi-Frame Temporal & Directional Motion Blur GPU Shader Effect
 * for Media3 Transformer export.
 *
 * - Maintains a 2-frame history texture ring buffer (F_{t-1}, F_{t-2}) in GPU memory with
 *   automatic fallback for constrained GPUs.
 * - Compares current and previous frames per pixel to detect stationary regions vs moving objects,
 *   avoiding unnecessary blurring on stationary background pixels.
 * - Supports Forward (current -> next transition), Backward (current -> previous transition),
 *   and Both directions.
 * - Executes 1, 2, 4, or 6 layered motion-blur passes according to the Times setting.
 * - Controls neighboring frame overlap contribution via Blend (0–100), avoiding excessive
 *   ghosting when Blend is low.
 */
@UnstableApi
class MotionBlurGlEffect(
    private val clip: Clip
) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        return MotionBlurShaderProgram(clip, useHdr)
    }

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean {
        if (clip.type != ClipType.VIDEO) return true
        val mb = clip.effectiveMotionBlur()
        val hasKeyframes = clip.keyframes.any {
            it.property.name.startsWith("MOTION_BLUR_")
        }
        return !mb.isActive && !hasKeyframes
    }
}

@UnstableApi
private class MotionBlurShaderProgram(
    private val clip: Clip,
    useHdr: Boolean
) : BaseGlShaderProgram(useHdr, /* texturePoolCapacity = */ 1) {

    private val glProgram: GlProgram
    private var copyProgram: GlProgram? = null

    // 2-frame GPU history ring buffer for real neighboring frame blending
    private val historyTexIds = IntArray(2)
    private val historyFboIds = IntArray(2)
    private var historyInitialized = false
    private var historyFrameCount = 0
    private var writeHistorySlot = 0
    private var frameWidth = 0
    private var frameHeight = 0

    init {
        try {
            glProgram = GlProgram(VERTEX_SHADER, FRAGMENT_SHADER)
            glProgram.setBufferAttribute(
                "aFramePosition",
                GlUtil.getNormalizedCoordinateBounds(),
                GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE
            )
            copyProgram = try {
                GlProgram(VERTEX_SHADER, COPY_FRAGMENT_SHADER).apply {
                    setBufferAttribute(
                        "aFramePosition",
                        GlUtil.getNormalizedCoordinateBounds(),
                        GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE
                    )
                }
            } catch (_: Exception) {
                null
            }
        } catch (e: Exception) {
            throw VideoFrameProcessingException("Failed to compile MotionBlur GL shader", e)
        }
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        if (inputWidth != frameWidth || inputHeight != frameHeight) {
            releaseHistoryBuffers()
            frameWidth = inputWidth
            frameHeight = inputHeight
            initHistoryBuffers(inputWidth, inputHeight)
        }
        // Always preserve original frame dimensions
        return Size(inputWidth, inputHeight)
    }

    private fun initHistoryBuffers(width: Int, height: Int) {
        if (width <= 0 || height <= 0 || copyProgram == null) return
        val prevFbo = IntArray(1)
        GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, prevFbo, 0)
        try {
            GLES20.glGenTextures(2, historyTexIds, 0)
            GLES20.glGenFramebuffers(2, historyFboIds, 0)
            for (i in 0 until 2) {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, historyTexIds[i])
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexImage2D(
                    GLES20.GL_TEXTURE_2D,
                    0,
                    GLES20.GL_RGBA,
                    width,
                    height,
                    0,
                    GLES20.GL_RGBA,
                    GLES20.GL_UNSIGNED_BYTE,
                    null as ByteBuffer?
                )
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, historyFboIds[i])
                GLES20.glFramebufferTexture2D(
                    GLES20.GL_FRAMEBUFFER,
                    GLES20.GL_COLOR_ATTACHMENT0,
                    GLES20.GL_TEXTURE_2D,
                    historyTexIds[i],
                    0
                )
                val status = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER)
                if (status != GLES20.GL_FRAMEBUFFER_COMPLETE) {
                    throw IllegalStateException("History FBO incomplete: $status")
                }
            }
            historyInitialized = true
            historyFrameCount = 0
            writeHistorySlot = 0
        } catch (_: Exception) {
            releaseHistoryBuffers()
            historyInitialized = false
        } finally {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, prevFbo[0])
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        }
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        val mb = clip.effectiveMotionBlur()
        val localMs = (presentationTimeUs / 1000L).coerceIn(0L, clip.durationMs.coerceAtLeast(1L))
        val evaluated = KeyframeEngine.evaluateClip(clip, clip.startTimeMs + localMs)
        val motionVector = MotionBlurFrameEngine.resolveMotionVectorAt(clip, localMs)

        val shutterScale = (mb.shutterAngle / 180f).coerceIn(0.25f, 2.0f)
        val speedResponse = 1f + (motionVector.magnitude - 0.5f).coerceIn(-0.35f, 1.8f) * mb.speedSensitivity
        val passCount = mb.resolvedPasses.count.coerceIn(1, 6)
        val passBoost = 1f + (passCount - 1) * 0.16f

        val baseBlur = evaluated.motionBlurStrength
        val effectiveStrength = if (mb.isActive || baseBlur > 0.005f) {
            (baseBlur * mb.amount * shutterScale * speedResponse * passBoost).coerceIn(0f, 2.2f)
        } else 0f

        val effectiveZoom = if (mb.isActive) {
            (evaluated.motionBlurZoom * shutterScale * speedResponse).coerceIn(0f, 1.6f)
        } else 0f

        val resolvedAngleDeg = when (mb.direction) {
            MotionBlurDirection.AUTO -> motionVector.angleDeg
            MotionBlurDirection.HORIZONTAL -> 0f
            MotionBlurDirection.VERTICAL -> 90f
            MotionBlurDirection.DIAGONAL -> 45f + evaluated.motionBlurAngle
            MotionBlurDirection.RADIAL -> evaluated.motionBlurAngle
        }
        val rad = Math.toRadians(resolvedAngleDeg.toDouble())
        val dirX = cos(rad).toFloat()
        val dirY = sin(rad).toFloat()
        val isRadial = if (mb.direction == MotionBlurDirection.RADIAL) 1f else 0f

        // Temporal direction mode: 0 = Both, 1 = Forward, -1 = Backward
        val temporalMode = when (mb.resolvedDirection) {
            MotionBlurTemporalDirection.BOTH -> 0f
            MotionBlurTemporalDirection.FORWARD -> 1f
            MotionBlurTemporalDirection.BACKWARD -> -1f
        }

        // Resolve neighboring frame history texture IDs (fall back to inputTexId on frame 0)
        val prev1TexId = if (historyInitialized && historyFrameCount >= 1) {
            historyTexIds[(writeHistorySlot + 1) % 2]
        } else inputTexId
        val prev2TexId = if (historyInitialized && historyFrameCount >= 2) {
            historyTexIds[writeHistorySlot]
        } else prev1TexId

        val hasHistory = if (historyInitialized && historyFrameCount >= 1) 1f else 0f
        val samples = (5 + passCount * 2).coerceIn(6, 16).toFloat()
        val rawBlend = mb.blend.coerceIn(0f, 1f)
        val smoothness = mb.smoothness.coerceIn(0f, 1f)

        try {
            glProgram.use()
            glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
            glProgram.setSamplerTexIdUniform("uPrevTexSampler", prev1TexId, 1)
            glProgram.setSamplerTexIdUniform("uPrev2TexSampler", prev2TexId, 2)
            glProgram.setFloatsUniform("uDirection", floatArrayOf(dirX, dirY))
            glProgram.setFloatUniform("uStrength", effectiveStrength)
            glProgram.setFloatUniform("uZoomBlur", effectiveZoom)
            glProgram.setFloatUniform("uIsRadial", isRadial)
            glProgram.setFloatUniform("uTemporalMode", temporalMode)
            glProgram.setFloatUniform("uPasses", passCount.toFloat())
            glProgram.setFloatUniform("uSamples", samples)
            glProgram.setFloatUniform("uBlendRaw", rawBlend)
            glProgram.setFloatUniform("uHasHistory", hasHistory)
            glProgram.setFloatUniform("uSmoothness", smoothness)
            glProgram.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GlUtil.checkGlError()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e, presentationTimeUs)
        }

        // Record current raw frame into history ring buffer for the next frame
        if (historyInitialized && copyProgram != null && effectiveStrength > 0.005f) {
            val targetFbo = IntArray(1)
            val prevViewport = IntArray(4)
            GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, targetFbo, 0)
            GLES20.glGetIntegerv(GLES20.GL_VIEWPORT, prevViewport, 0)
            try {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, historyFboIds[writeHistorySlot])
                GLES20.glViewport(0, 0, frameWidth, frameHeight)
                copyProgram!!.use()
                copyProgram!!.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
                copyProgram!!.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                writeHistorySlot = (writeHistorySlot + 1) % 2
                historyFrameCount = (historyFrameCount + 1).coerceAtMost(10_000)
            } catch (_: Exception) {
                // Non-fatal: continue without interrupting export
            } finally {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targetFbo[0])
                GLES20.glViewport(prevViewport[0], prevViewport[1], prevViewport[2], prevViewport[3])
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            }
        }
    }

    private fun releaseHistoryBuffers() {
        try {
            if (historyTexIds[0] != 0 || historyTexIds[1] != 0) {
                GLES20.glDeleteTextures(2, historyTexIds, 0)
                historyTexIds[0] = 0
                historyTexIds[1] = 0
            }
            if (historyFboIds[0] != 0 || historyFboIds[1] != 0) {
                GLES20.glDeleteFramebuffers(2, historyFboIds, 0)
                historyFboIds[0] = 0
                historyFboIds[1] = 0
            }
        } catch (_: Exception) {
        }
        historyInitialized = false
        historyFrameCount = 0
    }

    override fun release() {
        super.release()
        releaseHistoryBuffers()
        try {
            glProgram.delete()
        } catch (_: Exception) {
        }
        try {
            copyProgram?.delete()
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val VERTEX_SHADER = """
            #version 100
            attribute vec4 aFramePosition;
            varying vec2 vTexSamplingCoord;
            void main() {
                gl_Position = aFramePosition;
                vTexSamplingCoord = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);
            }
        """

        private const val COPY_FRAGMENT_SHADER = """
            #version 100
            precision mediump float;
            uniform sampler2D uTexSampler;
            varying vec2 vTexSamplingCoord;
            void main() {
                gl_FragColor = texture2D(uTexSampler, vTexSamplingCoord);
            }
        """

        private const val FRAGMENT_SHADER = """
            #version 100
            precision mediump float;
            uniform sampler2D uTexSampler;
            uniform sampler2D uPrevTexSampler;
            uniform sampler2D uPrev2TexSampler;
            uniform vec2 uDirection;
            uniform float uStrength;
            uniform float uZoomBlur;
            uniform float uIsRadial;
            uniform float uTemporalMode;
            uniform float uPasses;
            uniform float uSamples;
            uniform float uBlendRaw;
            uniform float uHasHistory;
            uniform float uSmoothness;
            varying vec2 vTexSamplingCoord;

            float luma(vec3 c) {
                return dot(c, vec3(0.299, 0.587, 0.114));
            }

            void main() {
                vec4 original = texture2D(uTexSampler, vTexSamplingCoord);
                if (uStrength <= 0.005 && uZoomBlur <= 0.005) {
                    gl_FragColor = original;
                    return;
                }

                vec4 prev1 = texture2D(uPrevTexSampler, vTexSamplingCoord);
                vec4 prev2 = texture2D(uPrev2TexSampler, vTexSamplingCoord);

                // Per-pixel temporal motion detection to protect stationary objects/backgrounds
                float lumCurr = luma(original.rgb);
                float lumPrev1 = luma(prev1.rgb);
                float lumPrev2 = luma(prev2.rgb);
                float temporalDiff = max(abs(lumCurr - lumPrev1), abs(lumCurr - lumPrev2) * 0.75);

                // Stationary mask: when history is available, stationary pixels (temporalDiff < 0.015)
                // have reduced blur so static backgrounds stay sharp while moving objects blur smoothly.
                float motionActivity = mix(
                    1.0,
                    smoothstep(0.012, 0.11, temporalDiff + uStrength * 0.035),
                    uHasHistory * 0.78
                );

                if (motionActivity <= 0.02 && uZoomBlur <= 0.005) {
                    gl_FragColor = original;
                    return;
                }

                vec2 center = vec2(0.5, 0.5);
                vec2 toCenter = vTexSamplingCoord - center;

                // Directional vs radial displacement vector scaled by local motionActivity
                vec2 baseDir = mix(
                    uDirection,
                    normalize(toCenter + vec2(0.0001, 0.0001)) * length(toCenter) * 2.0,
                    uIsRadial
                );
                vec2 dirOffset = baseDir * (uStrength * 0.035 * motionActivity);
                vec2 zoomOffset = toCenter * (uZoomBlur * 0.065);
                vec2 baseOffset = dirOffset + zoomOffset;

                vec4 multiPassAccum = vec4(0.0);
                float multiPassWeight = 0.0;
                int passTotal = int(uPasses);
                int sampleCount = int(uSamples);

                // Neighboring frame overlap weight controlled by Blend (0..1):
                // Low Blend (0) = minimal frame overlap (avoids ghosting);
                // High Blend (1) = strong neighboring frame trails.
                float neighborOverlap = clamp(0.08 + uBlendRaw * 0.84, 0.08, 0.92) * uHasHistory;

                // Execute 1, 2, 4, or 6 layered motion-blur passes based on Times setting
                for (int p = 0; p < 6; p++) {
                    if (p >= passTotal) break;
                    float passFrac = float(p + 1) / max(1.0, uPasses);
                    float passScale = 0.68 + 0.32 * passFrac;
                    vec2 passOffset = baseOffset * passScale;

                    vec4 accum = vec4(0.0);
                    float totalWeight = 0.0;

                    for (int i = 0; i < 16; i++) {
                        if (i >= sampleCount) break;
                        float norm = float(i) / max(1.0, uSamples - 1.0);
                        // uTemporalMode:
                        //  1.0 = Forward  (0.0 .. +1.0 along current -> next transition)
                        // -1.0 = Backward (-1.0 .. 0.0 along current -> previous transition)
                        //  0.0 = Both     (-0.5 .. +0.5 bidirectional)
                        float t = (norm - 0.5) + (uTemporalMode * 0.5);
                        float dist = abs(norm - 0.5) * 2.0;
                        float weight = mix(
                            1.0,
                            exp(-dist * dist * (1.2 + uSmoothness * 2.0)),
                            0.35 + uSmoothness * 0.65
                        );

                        vec2 sampleUv = clamp(vTexSamplingCoord + passOffset * t, vec2(0.001), vec2(0.999));
                        vec4 currSample = texture2D(uTexSampler, sampleUv);

                        // Sample neighboring history frames according to Direction (Forward, Backward, Both)
                        vec4 neighborSample = currSample;
                        if (uTemporalMode < -0.2) {
                            // Backward: sample toward previous frames F_{t-1} and F_{t-2}
                            vec4 p1 = texture2D(uPrevTexSampler, sampleUv);
                            vec4 p2 = texture2D(uPrev2TexSampler, sampleUv);
                            neighborSample = mix(p1, p2, clamp((passFrac - 0.35) * 0.85, 0.0, 0.65));
                        } else if (uTemporalMode > 0.2) {
                            // Forward: extrapolate forward motion transition from F_{t-1} -> F_t along +passOffset
                            vec2 fwdUv = clamp(vTexSamplingCoord + passOffset * abs(t) * 1.15, vec2(0.001), vec2(0.999));
                            vec4 fwdCurr = texture2D(uTexSampler, fwdUv);
                            vec4 p1AtOrig = texture2D(uPrevTexSampler, vTexSamplingCoord);
                            vec4 forwardExtrap = clamp(fwdCurr + (fwdCurr - p1AtOrig) * 0.28, 0.0, 1.0);
                            neighborSample = mix(fwdCurr, forwardExtrap, 0.55);
                        } else {
                            // Both: combine previous frame transition (-t) and forward transition (+t)
                            vec4 p1 = texture2D(uPrevTexSampler, sampleUv);
                            vec2 fwdUv = clamp(vTexSamplingCoord - passOffset * t, vec2(0.001), vec2(0.999));
                            vec4 fwdCurr = texture2D(uTexSampler, fwdUv);
                            neighborSample = mix(p1, fwdCurr, 0.5);
                        }

                        vec4 combinedTap = mix(currSample, neighborSample, neighborOverlap * abs(t) * 1.45);
                        accum += combinedTap * weight;
                        totalWeight += weight;
                    }

                    vec4 passColor = accum / max(0.0001, totalWeight);
                    float pWeight = 1.0 / float(p + 1);
                    multiPassAccum += passColor * pWeight;
                    multiPassWeight += pWeight;
                }

                vec4 blurred = multiPassAccum / max(0.0001, multiPassWeight);
                float finalMix = clamp((0.32 + uBlendRaw * 0.68) * motionActivity, 0.0, 1.0);
                gl_FragColor = mix(original, blurred, finalMix);
            }
        """
    }
}
