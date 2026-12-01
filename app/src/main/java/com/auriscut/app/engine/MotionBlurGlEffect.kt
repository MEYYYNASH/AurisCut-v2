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
import com.auriscut.app.data.model.MotionBlurDirection
import com.auriscut.app.data.model.MotionBlurTemporalDirection
import kotlin.math.cos
import kotlin.math.sin

/**
 * Real OpenGL ES 2.0 GPU shader effect for Media3 Transformer export.
 *
 * Analyzes frame displacement velocity between video timestamps, applies directional blur along
 * the detected motion vector in Forward, Backward, or Both directions, executes 1..5 blur passes
 * according to the Times setting, and blends the processed frames with the original footage
 * according to the Blend setting. Skips processing completely when Blur is 0.
 */
@UnstableApi
class MotionBlurGlEffect(
    private val clip: Clip
) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        return MotionBlurShaderProgram(clip, useHdr)
    }

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean {
        val mb = clip.effectiveMotionBlur()
        val hasKeyframes = clip.keyframes.any {
            it.property.name.startsWith("MOTION_BLUR_")
        }
        // Avoid unnecessary GPU processing when Blur is set to 0
        return !mb.isActive && !hasKeyframes
    }
}

@UnstableApi
private class MotionBlurShaderProgram(
    private val clip: Clip,
    useHdr: Boolean
) : BaseGlShaderProgram(useHdr, /* texturePoolCapacity = */ 1) {

    private val glProgram: GlProgram

    init {
        try {
            glProgram = GlProgram(VERTEX_SHADER, FRAGMENT_SHADER)
            glProgram.setBufferAttribute(
                "aFramePosition",
                GlUtil.getNormalizedCoordinateBounds(),
                GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE
            )
        } catch (e: Exception) {
            throw VideoFrameProcessingException("Failed to compile MotionBlur GL shader", e)
        }
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        // Preserves full video resolution during export
        return Size(inputWidth, inputHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        val mb = clip.effectiveMotionBlur()
        val localMs = (presentationTimeUs / 1000L).coerceIn(0L, clip.durationMs.coerceAtLeast(1L))
        val evaluated = KeyframeEngine.evaluateClip(clip, clip.startTimeMs + localMs)
        val velocity = KeyframeEngine.estimateMotionVelocity(clip, localMs)

        val shutterScale = (mb.shutterAngle / 180f).coerceIn(0.25f, 2.0f)
        val speedResponse = 1f + (velocity.speedMagnitude - 0.5f).coerceIn(-0.35f, 1.8f) * mb.speedSensitivity
        val passCount = mb.passes.count.coerceIn(1, 5)
        val passBoost = 1f + (passCount - 1) * 0.22f

        val baseBlur = evaluated.motionBlurStrength
        val effectiveStrength = if (mb.isActive || baseBlur > 0.005f) {
            (baseBlur * mb.amount * shutterScale * speedResponse * passBoost).coerceIn(0f, 2.2f)
        } else 0f

        val effectiveZoom = if (mb.isActive) {
            (evaluated.motionBlurZoom * shutterScale * speedResponse).coerceIn(0f, 1.6f)
        } else 0f

        val resolvedAngleDeg = when (mb.direction) {
            MotionBlurDirection.AUTO -> velocity.angleDeg
            MotionBlurDirection.HORIZONTAL -> 0f
            MotionBlurDirection.VERTICAL -> 90f
            MotionBlurDirection.DIAGONAL -> 45f + evaluated.motionBlurAngle
            MotionBlurDirection.RADIAL -> evaluated.motionBlurAngle
        }
        val rad = Math.toRadians(resolvedAngleDeg.toDouble())
        val dirX = cos(rad).toFloat()
        val dirY = sin(rad).toFloat()
        val isRadial = if (mb.direction == MotionBlurDirection.RADIAL) 1f else 0f

        // Temporal direction mode: 0 = Both [-0.5..0.5], 1 = Forward [0..1], -1 = Backward [-1..0]
        val temporalMode = when (mb.temporalDirection) {
            MotionBlurTemporalDirection.BOTH -> 0f
            MotionBlurTemporalDirection.FORWARD -> 1f
            MotionBlurTemporalDirection.BACKWARD -> -1f
        }

        // Base samples scaled by Times (Once..5 Times)
        val samples = (6 + passCount * 2).coerceIn(6, 16).toFloat()
        val blend = mb.effectiveBlendWeight
        val smoothness = mb.smoothness.coerceIn(0f, 1f)

        try {
            glProgram.use()
            glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
            glProgram.setFloatsUniform("uDirection", floatArrayOf(dirX, dirY))
            glProgram.setFloatUniform("uStrength", effectiveStrength)
            glProgram.setFloatUniform("uZoomBlur", effectiveZoom)
            glProgram.setFloatUniform("uIsRadial", isRadial)
            glProgram.setFloatUniform("uTemporalMode", temporalMode)
            glProgram.setFloatUniform("uPasses", passCount.toFloat())
            glProgram.setFloatUniform("uSamples", samples)
            glProgram.setFloatUniform("uBlend", blend)
            glProgram.setFloatUniform("uSmoothness", smoothness)
            glProgram.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GlUtil.checkGlError()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e, presentationTimeUs)
        }
    }

    override fun release() {
        super.release()
        try {
            glProgram.delete()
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

        private const val FRAGMENT_SHADER = """
            #version 100
            precision mediump float;
            uniform sampler2D uTexSampler;
            uniform vec2 uDirection;
            uniform float uStrength;
            uniform float uZoomBlur;
            uniform float uIsRadial;
            uniform float uTemporalMode;
            uniform float uPasses;
            uniform float uSamples;
            uniform float uBlend;
            uniform float uSmoothness;
            varying vec2 vTexSamplingCoord;

            void main() {
                vec4 original = texture2D(uTexSampler, vTexSamplingCoord);
                if (uStrength <= 0.005 && uZoomBlur <= 0.005) {
                    gl_FragColor = original;
                    return;
                }

                vec2 center = vec2(0.5, 0.5);
                vec2 toCenter = vTexSamplingCoord - center;

                // Directional vs radial displacement vector
                vec2 baseDir = mix(uDirection, normalize(toCenter + vec2(0.0001, 0.0001)) * length(toCenter) * 2.0, uIsRadial);
                vec2 dirOffset = baseDir * (uStrength * 0.034);
                vec2 zoomOffset = toCenter * (uZoomBlur * 0.065);
                vec2 baseOffset = dirOffset + zoomOffset;

                vec4 multiPassAccum = vec4(0.0);
                float multiPassWeight = 0.0;
                int passTotal = int(uPasses);
                int sampleCount = int(uSamples);

                // Execute 1..5 motion blur passes based on Times setting
                for (int p = 0; p < 5; p++) {
                    if (p >= passTotal) break;
                    float passScale = 0.72 + 0.28 * (float(p + 1) / max(1.0, uPasses));
                    vec2 passOffset = baseOffset * passScale;

                    vec4 accum = vec4(0.0);
                    float totalWeight = 0.0;

                    for (int i = 0; i < 16; i++) {
                        if (i >= sampleCount) break;
                        float norm = float(i) / max(1.0, uSamples - 1.0);
                        // uTemporalMode: 0.0 = Both (-0.5..0.5), 1.0 = Forward (0.0..1.0), -1.0 = Backward (-1.0..0.0)
                        float t = (norm - 0.5) + (uTemporalMode * 0.5);
                        float dist = abs(norm - 0.5) * 2.0;
                        float weight = mix(1.0, exp(-dist * dist * (1.2 + uSmoothness * 2.0)), 0.35 + uSmoothness * 0.65);
                        vec2 sampleUv = clamp(vTexSamplingCoord + passOffset * t, vec2(0.001), vec2(0.999));
                        accum += texture2D(uTexSampler, sampleUv) * weight;
                        totalWeight += weight;
                    }

                    vec4 passColor = accum / max(0.0001, totalWeight);
                    float pWeight = 1.0 / float(p + 1);
                    multiPassAccum += passColor * pWeight;
                    multiPassWeight += pWeight;
                }

                vec4 blurred = multiPassAccum / max(0.0001, multiPassWeight);
                gl_FragColor = mix(original, blurred, uBlend);
            }
        """
    }
}
