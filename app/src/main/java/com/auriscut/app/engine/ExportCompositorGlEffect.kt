package com.auriscut.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.opengl.GLES20
import android.opengl.GLUtils
import android.os.Build
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.auriscut.app.data.model.CaptionStyle
import com.auriscut.app.data.model.Clip
import com.auriscut.app.data.model.ClipAnimation
import com.auriscut.app.data.model.ClipType
import com.auriscut.app.data.model.KeyframeProperty
import com.auriscut.app.data.model.TextAnimLoopMode
import com.auriscut.app.data.model.TextAlignment
import com.auriscut.app.data.model.TextAnimation
import com.auriscut.app.data.model.TextFillMode
import com.auriscut.app.data.model.TransitionType
import com.auriscut.app.ui.theme.VideoFontCatalog
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * OpenGL ES 2.0 export compositor for Media3 Transformer that delivers preview-to-export parity in
 * a single GPU pass per video clip:
 *
 * 1. Clip opacity & keyframed opacity ([KeyframeProperty.OPACITY]).
 * 2. Clip fade-in animation ([ClipAnimation.FADE_IN]), clip fade-in/out transitions
 *    ([TransitionType.FADE], [TransitionType.DISSOLVE], [TransitionType.CROSSFADE], [TransitionType.FLASH]),
 *    and outgoing fade-out into the next clip's fade/dissolve/crossfade transition.
 * 3. Timed overlay & sticker track rendering (image/video overlays + badge stickers) honoring
 *    keyframed position, scale, rotation, flip, and opacity.
 * 4. Timed text & subtitle caption burn-in using the exact bundled Google Fonts (including Khmer
 *    Unicode fonts) and user-imported fonts via [VideoFontCatalog.resolveAndroidTypeface], honoring
 *    word-sync highlighting, Hormozi/Karaoke/Neon/Outline/Clean caption styles, gradients, shadows,
 *    glow, 3D extrusion, background pills, and text entrance animations.
 */
@UnstableApi
class TimelineCompositorGlEffect(
    private val context: Context,
    private val clip: Clip,
    private val clipTimelineStartMs: Long,
    private val outgoingFadeOutMs: Long,
    private val overlayClips: List<Clip>,
    private val textClips: List<Clip>
) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        return TimelineCompositorShaderProgram(
            context = this.context.applicationContext,
            clip = clip,
            clipTimelineStartMs = clipTimelineStartMs,
            outgoingFadeOutMs = outgoingFadeOutMs,
            overlayClips = overlayClips,
            textClips = textClips,
            useHdr = useHdr
        )
    }

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean {
        val hasOpacityOverride = clip.opacity < 0.995f ||
            clip.keyframes.any { it.property == KeyframeProperty.OPACITY }
        val hasFadeAnim = clip.clipAnimation == ClipAnimation.FADE_IN
        val hasFadeTransition = clip.transition?.type in FADE_TRANSITION_TYPES ||
            clip.transition?.type == TransitionType.FLASH
        val hasOutgoingFade = outgoingFadeOutMs > 0L
        return !hasOpacityOverride &&
            !hasFadeAnim &&
            !hasFadeTransition &&
            !hasOutgoingFade &&
            overlayClips.isEmpty() &&
            textClips.isEmpty()
    }

    companion object {
        internal val FADE_TRANSITION_TYPES = setOf(
            TransitionType.FADE,
            TransitionType.DISSOLVE,
            TransitionType.CROSSFADE
        )
    }
}

@UnstableApi
private class TimelineCompositorShaderProgram(
    private val context: Context,
    private val clip: Clip,
    private val clipTimelineStartMs: Long,
    private val outgoingFadeOutMs: Long,
    private val overlayClips: List<Clip>,
    private val textClips: List<Clip>,
    useHdr: Boolean
) : BaseGlShaderProgram(useHdr, /* texturePoolCapacity = */ 1) {

    private val glProgram: GlProgram
    private val overlayTexIds = IntArray(1)
    private var overlayTexInitialized = false
    private var overlayBitmap: Bitmap? = null
    private var overlayCanvas: Canvas? = null
    private var overlayWidth = 0
    private var overlayHeight = 0
    private var lastOverlayStateKey: String? = null
    private var hasUploadedNonEmptyOverlay = false

    // Decoded static image bitmaps keyed by clip.id
    private val imageOverlayCache = HashMap<String, Bitmap?>()
    // Video overlay retrievers + last cached frame keyed by clip.id
    private val videoOverlayRetrievers = HashMap<String, MediaMetadataRetriever>()
    private val videoOverlayLastFrameBucket = HashMap<String, Long>()
    private val videoOverlayFrameCache = HashMap<String, Bitmap?>()

    init {
        try {
            glProgram = GlProgram(VERTEX_SHADER, FRAGMENT_SHADER)
            glProgram.setBufferAttribute(
                "aFramePosition",
                GlUtil.getNormalizedCoordinateBounds(),
                GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE
            )
        } catch (e: Exception) {
            throw VideoFrameProcessingException("Failed to compile TimelineCompositor GL shader", e)
        }
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        val safeW = inputWidth.coerceAtLeast(2)
        val safeH = inputHeight.coerceAtLeast(2)
        if (overlayClips.isNotEmpty() || textClips.isNotEmpty()) {
            // Cap overlay canvas long edge at 1080px for crisp typography without excessive RAM/upload cost
            val longEdge = maxOf(safeW, safeH)
            val scale = if (longEdge > 1080) 1080f / longEdge.toFloat() else 1f
            val targetW = ((safeW * scale).roundToInt()).coerceAtLeast(64)
            val targetH = ((safeH * scale).roundToInt()).coerceAtLeast(64)
            if (targetW != overlayWidth || targetH != overlayHeight || overlayBitmap == null) {
                overlayBitmap?.recycle()
                overlayBitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                overlayCanvas = Canvas(overlayBitmap!!)
                overlayWidth = targetW
                overlayHeight = targetH
                lastOverlayStateKey = null
                ensureOverlayTexture()
            }
        }
        return Size(safeW, safeH)
    }

    private fun ensureOverlayTexture() {
        if (overlayTexInitialized && overlayTexIds[0] != 0) return
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glGenTextures(1, overlayTexIds, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, overlayTexIds[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        overlayBitmap?.let { bmp ->
            bmp.eraseColor(Color.TRANSPARENT)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        overlayTexInitialized = true
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        val clipDurationMs = clip.durationMs.coerceAtLeast(1L)
        val localMs = (presentationTimeUs / 1000L).coerceIn(0L, clipDurationMs)
        val timelineMs = clipTimelineStartMs + localMs

        // 1. Evaluate keyframed clip opacity + fade-in animation + incoming/outgoing transitions
        val evaluated = KeyframeEngine.evaluateClip(clip, clip.startTimeMs + localMs)
        var clipAlpha = evaluated.opacity.coerceIn(0f, 1f)
        var flashAmount = 0f

        if (clip.clipAnimation == ClipAnimation.FADE_IN) {
            val animDurMs = clip.clipAnimationDurationMs.coerceIn(150L, 3000L).toFloat()
            val p = (localMs.toFloat() / animDurMs).coerceIn(0f, 1f)
            val eased = 1f - (1f - p) * (1f - p)
            val amp = clip.clipAnimationIntensity.coerceIn(0.1f, 1f)
            clipAlpha *= (1f - (1f - eased) * amp).coerceIn(0f, 1f)
        }

        val transition = clip.transition
        if (transition != null && transition.durationMs > 0L) {
            val trDur = transition.durationMs.coerceIn(120L, clipDurationMs).toFloat()
            val trProgress = (localMs.toFloat() / trDur).coerceIn(0f, 1f)
            val trEase = 1f - (1f - trProgress) * (1f - trProgress)
            when (transition.type) {
                TransitionType.FADE,
                TransitionType.DISSOLVE,
                TransitionType.CROSSFADE -> {
                    clipAlpha *= trEase
                }
                TransitionType.FLASH -> {
                    flashAmount = (1f - trEase).coerceIn(0f, 1f) * 0.88f
                }
                else -> Unit
            }
        }

        if (outgoingFadeOutMs > 0L) {
            val remainingMs = (clipDurationMs - localMs).coerceAtLeast(0L)
            val fadeOutDur = outgoingFadeOutMs.coerceAtMost(clipDurationMs / 2L).coerceAtLeast(1L)
            if (remainingMs < fadeOutDur) {
                val outFrac = (remainingMs.toFloat() / fadeOutDur.toFloat()).coerceIn(0f, 1f)
                clipAlpha *= (outFrac * outFrac)
            }
        }

        // 2. Render active overlays, stickers, text, and subtitle captions onto overlay texture
        var drawOverlayFlag = 0f
        if (overlayTexInitialized && overlayBitmap != null && overlayCanvas != null) {
            val activeOverlays = overlayClips.filter { c ->
                timelineMs >= c.startTimeMs && timelineMs <= (c.startTimeMs + c.durationMs)
            }
            val activeTexts = textClips.filter { c ->
                timelineMs >= c.startTimeMs && timelineMs <= (c.startTimeMs + c.durationMs)
            }

            if (activeOverlays.isEmpty() && activeTexts.isEmpty()) {
                drawOverlayFlag = 0f
            } else {
                val stateKey = buildOverlayStateKey(timelineMs, activeOverlays, activeTexts)
                if (stateKey != lastOverlayStateKey) {
                    renderOverlayCanvas(overlayCanvas!!, overlayWidth, overlayHeight, timelineMs, activeOverlays, activeTexts)
                    GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, overlayTexIds[0])
                    GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, overlayBitmap!!, 0)
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
                    GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                    lastOverlayStateKey = stateKey
                    hasUploadedNonEmptyOverlay = true
                }
                if (hasUploadedNonEmptyOverlay) {
                    drawOverlayFlag = 1f
                }
            }
        }

        try {
            glProgram.use()
            glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
            glProgram.setSamplerTexIdUniform(
                "uOverlaySampler",
                if (drawOverlayFlag > 0.5f && overlayTexIds[0] != 0) overlayTexIds[0] else inputTexId,
                1
            )
            glProgram.setFloatUniform("uClipAlpha", clipAlpha.coerceIn(0f, 1f))
            glProgram.setFloatUniform("uFlashAmount", flashAmount.coerceIn(0f, 1f))
            glProgram.setFloatUniform("uHasOverlay", drawOverlayFlag)
            glProgram.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GlUtil.checkGlError()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e, presentationTimeUs)
        }
    }

    private fun buildOverlayStateKey(
        timelineMs: Long,
        activeOverlays: List<Clip>,
        activeTexts: List<Clip>
    ): String {
        val sb = StringBuilder(96)
        activeOverlays.forEach { ov ->
            val hasDynamic = ov.type == ClipType.VIDEO || ov.keyframes.isNotEmpty() || ov.clipAnimation != ClipAnimation.NONE
            sb.append("O:").append(ov.id).append(':')
            if (hasDynamic) {
                // Quantize dynamic overlay redraws to ~30fps buckets
                sb.append((timelineMs - ov.startTimeMs) / 33L)
            } else {
                sb.append('S')
            }
            sb.append(';')
        }
        activeTexts.forEach { tc ->
            val td = tc.textData
            val hasDynamic = tc.keyframes.isNotEmpty() ||
                (td != null && (
                    td.animation != TextAnimation.NONE ||
                        td.wordHighlightEnabled ||
                        td.followObjectTracking ||
                        td.captionStyle == CaptionStyle.KARAOKE ||
                        td.captionStyle == CaptionStyle.HORMOZI
                    ))
            sb.append("T:").append(tc.id).append(':')
            if (hasDynamic) {
                sb.append((timelineMs - tc.startTimeMs) / 33L)
            } else {
                sb.append('S')
            }
            sb.append(';')
        }
        return sb.toString()
    }

    private fun renderOverlayCanvas(
        canvas: Canvas,
        width: Int,
        height: Int,
        timelineMs: Long,
        activeOverlays: List<Clip>,
        activeTexts: List<Clip>
    ) {
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)

        // Draw overlay media clips first (below text/captions)
        activeOverlays.forEach { ovClip ->
            drawOverlayClip(canvas, width, height, ovClip, timelineMs)
        }

        // Draw text, stickers, and subtitle captions on top
        activeTexts.forEach { textClip ->
            drawTextClip(canvas, width, height, textClip, timelineMs)
        }
    }

    private fun drawOverlayClip(
        canvas: Canvas,
        width: Int,
        height: Int,
        ovClip: Clip,
        timelineMs: Long
    ) {
        val bmp = resolveOverlayBitmap(ovClip, timelineMs) ?: return
        if (bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0) return

        val eval = KeyframeEngine.evaluateClip(ovClip, timelineMs)
        var alpha = eval.opacity.coerceIn(0f, 1f)
        var animScale = 1f
        var animTx = 0f
        var animTy = 0f
        var animRot = 0f

        if (ovClip.clipAnimation != ClipAnimation.NONE) {
            val localMs = (timelineMs - ovClip.startTimeMs).coerceAtLeast(0L)
            val animDur = ovClip.clipAnimationDurationMs.coerceIn(150L, 3000L).toFloat()
            val p = (localMs.toFloat() / animDur).coerceIn(0f, 1f)
            val eased = 1f - (1f - p) * (1f - p)
            val amp = ovClip.clipAnimationIntensity.coerceIn(0.1f, 2f)
            when (ovClip.clipAnimation) {
                ClipAnimation.FADE_IN -> alpha *= (1f - (1f - eased) * amp.coerceAtMost(1f))
                ClipAnimation.ZOOM_IN -> animScale = ((1f - 0.28f * amp) + 0.28f * amp * eased).coerceAtLeast(0.15f)
                ClipAnimation.ZOOM_OUT -> animScale = ((1f + 0.28f * amp) - 0.28f * amp * eased).coerceAtLeast(0.15f)
                ClipAnimation.SLIDE_UP -> animTy = (1f - eased) * height * 0.25f * amp
                ClipAnimation.SLIDE_LEFT -> animTx = (1f - eased) * width * 0.25f * amp
                ClipAnimation.SWING -> animRot = sin(eased * PI).toFloat() * 8f * amp
                ClipAnimation.NONE -> Unit
            }
        }

        if (alpha <= 0.01f) return

        // Fit overlay naturally into the frame (PiP / full-frame proportional fit)
        val bmpAspect = bmp.width.toFloat() / bmp.height.toFloat()
        val frameAspect = width.toFloat() / height.toFloat()
        val baseDrawW: Float
        val baseDrawH: Float
        if (bmpAspect >= frameAspect) {
            baseDrawW = width.toFloat()
            baseDrawH = baseDrawW / bmpAspect
        } else {
            baseDrawH = height.toFloat()
            baseDrawW = baseDrawH * bmpAspect
        }

        val cx = width * 0.5f + eval.positionX * (width * 0.5f) + animTx
        val cy = height * 0.5f + eval.positionY * (height * 0.5f) + animTy
        val sx = eval.scaleX * animScale * if (ovClip.transform.flipHorizontal) -1f else 1f
        val sy = eval.scaleY * animScale * if (ovClip.transform.flipVertical) -1f else 1f
        val rot = eval.rotation + animRot

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            this.alpha = (alpha * 255f).roundToInt().coerceIn(0, 255)
        }

        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(rot)
        canvas.scale(sx, sy)
        val destRect = RectF(-baseDrawW * 0.5f, -baseDrawH * 0.5f, baseDrawW * 0.5f, baseDrawH * 0.5f)
        canvas.drawBitmap(bmp, null, destRect, paint)
        canvas.restore()
    }

    private fun resolveOverlayBitmap(ovClip: Clip, timelineMs: Long): Bitmap? {
        if (ovClip.mediaUri.isBlank()) return null
        if (ovClip.type == ClipType.VIDEO) {
            val localMs = (timelineMs - ovClip.startTimeMs).coerceAtLeast(0L)
            val sourceMs = if (ovClip.hasSpeedCurve) {
                SpeedCurveEngine.mapTimelineMsToSourceMs(ovClip, localMs)
            } else {
                ovClip.trimStartMs + (localMs * ovClip.speed).toLong()
            }
            // Extract video overlay frame at ~15fps cadence to keep export fast and smooth
            val bucket = sourceMs / 66L
            val prevBucket = videoOverlayLastFrameBucket[ovClip.id]
            if (prevBucket == bucket) {
                return videoOverlayFrameCache[ovClip.id]
            }
            val retriever = videoOverlayRetrievers.getOrPut(ovClip.id) {
                MediaMetadataRetriever().apply {
                    val uri = Uri.parse(ovClip.mediaUri)
                    if (uri.scheme == "file") setDataSource(uri.path) else setDataSource(context, uri)
                }
            }
            val frame = runCatching {
                val targetMax = maxOf(overlayWidth, overlayHeight).coerceIn(360, 1080)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    retriever.getScaledFrameAtTime(
                        sourceMs * 1000L,
                        MediaMetadataRetriever.OPTION_CLOSEST,
                        targetMax,
                        targetMax
                    )
                } else {
                    retriever.getFrameAtTime(sourceMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST)
                }
            }.getOrNull()
            if (frame != null) {
                videoOverlayFrameCache[ovClip.id]?.let { old -> if (old !== frame && !old.isRecycled) old.recycle() }
                videoOverlayFrameCache[ovClip.id] = frame
                videoOverlayLastFrameBucket[ovClip.id] = bucket
            }
            return videoOverlayFrameCache[ovClip.id]
        }

        if (imageOverlayCache.containsKey(ovClip.id)) {
            return imageOverlayCache[ovClip.id]
        }
        val decoded = decodeSampledBitmap(ovClip.mediaUri, maxOf(overlayWidth, overlayHeight).coerceIn(512, 1080))
        imageOverlayCache[ovClip.id] = decoded
        return decoded
    }

    private fun decodeSampledBitmap(uriString: String, maxDim: Int): Bitmap? = runCatching {
        val uri = Uri.parse(uriString)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        if (uri.scheme == "file") {
            val path = uri.path ?: return null
            if (!File(path).exists()) return null
            BitmapFactory.decodeFile(path, bounds)
        } else {
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        while (bounds.outWidth / sampleSize > maxDim * 2 || bounds.outHeight / sampleSize > maxDim * 2) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        if (uri.scheme == "file") {
            BitmapFactory.decodeFile(uri.path, opts)
        } else {
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
        }
    }.getOrNull()

    private fun drawTextClip(
        canvas: Canvas,
        width: Int,
        height: Int,
        textClip: Clip,
        timelineMs: Long
    ) {
        val td = textClip.textData ?: return
        if (td.text.isBlank()) return

        val eval = KeyframeEngine.evaluateClip(textClip, timelineMs)
        val isCaption = textClip.label.startsWith("Sub") || td.wordHighlightEnabled || td.fontSize <= 22f
        val isOutlineCaption = isCaption && (td.captionStyle == CaptionStyle.OUTLINE || td.captionStyle == CaptionStyle.HORMOZI)
        val isBoldCaption = isCaption && (td.captionStyle == CaptionStyle.BOLD || td.captionStyle == CaptionStyle.HORMOZI)
        val isHormozi = isCaption && td.captionStyle == CaptionStyle.HORMOZI
        val isKaraokeStyle = isCaption && (td.captionStyle == CaptionStyle.KARAOKE || td.animation == TextAnimation.KARAOKE)
        val isNeonStyle = isCaption && td.captionStyle == CaptionStyle.NEON_GLOW
        val displayRawText = if (td.isAllCaps || isBoldCaption || isHormozi) td.text.uppercase() else td.text

        val speakerAccentInt = when (td.speakerId) {
            2 -> 0xFF2EEEDB.toInt()
            3 -> 0xFFFFD56B.toInt()
            4 -> 0xFFFF6EC7.toInt()
            else -> 0xFFE9A825.toInt()
        }
        val captionAccentInt = when {
            isHormozi -> 0xFFFFDF38.toInt()
            isKaraokeStyle -> 0xFF2EEEDB.toInt()
            isNeonStyle -> td.glowColor.toInt()
            td.speakerId > 1 -> speakerAccentInt
            else -> 0xFFE9A825.toInt()
        }
        val baseTextColorInt = when {
            isHormozi || isOutlineCaption || isKaraokeStyle || isNeonStyle -> Color.WHITE
            isCaption && td.captionStyle == CaptionStyle.CLEAN -> 0xFF0A0B0F.toInt()
            else -> td.color.toInt()
        }
        val pillBgInt = when {
            isOutlineCaption || isHormozi || isNeonStyle -> Color.TRANSPARENT
            isKaraokeStyle || td.captionStyle == CaptionStyle.SPEAKER_TAG -> 0xCC0B0E17.toInt()
            isCaption && td.captionStyle == CaptionStyle.CLEAN -> 0xF7FFFFFF.toInt()
            td.fillMode == TextFillMode.VIDEO_MASK -> 0xD90A0D14.toInt()
            else -> td.backgroundColor.toInt()
        }

        val clipDurMs = textClip.durationMs.coerceAtLeast(1L)
        val elapsedMs = (timelineMs - textClip.startTimeMs).coerceIn(0L, clipDurMs)
        val clipFrac = (elapsedMs.toFloat() / clipDurMs.toFloat()).coerceIn(0f, 0.999f)
        val textAnimDurMs = 520f
        val textAnimRaw = when (td.animLoopMode) {
            TextAnimLoopMode.OUT -> ((clipDurMs - elapsedMs).coerceAtLeast(0L).toFloat() / textAnimDurMs).coerceIn(0f, 1f)
            TextAnimLoopMode.LOOP, TextAnimLoopMode.FOLLOW_VOICE -> ((elapsedMs % 900L).toFloat() / 900f).coerceIn(0f, 1f)
            TextAnimLoopMode.IN -> (elapsedMs.toFloat() / textAnimDurMs).coerceIn(0f, 1f)
        }
        val textAnimEaseOut = 1f - (1f - textAnimRaw) * (1f - textAnimRaw)

        val allWords = displayRawText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val activeWordIdx = if (allWords.isNotEmpty()) (clipFrac * allWords.size).toInt().coerceIn(0, allWords.lastIndex) else 0
        val wordLocalPhase = if (allWords.isNotEmpty()) ((clipFrac * allWords.size) - activeWordIdx).coerceIn(0f, 1f) else 0f

        val visibleRawText = when {
            td.animation == TextAnimation.TYPEWRITER && displayRawText.isNotEmpty() -> {
                val typeProgress = (elapsedMs.toFloat() / (clipDurMs * 0.82f).coerceAtLeast(450f)).coerceIn(0f, 1f)
                val count = (displayRawText.length * typeProgress).toInt().coerceIn(1, displayRawText.length)
                displayRawText.substring(0, count)
            }
            td.animation == TextAnimation.POP_UP_WORDS && allWords.isNotEmpty() -> {
                allWords.take(activeWordIdx + 1).joinToString(" ")
            }
            else -> displayRawText
        }

        // Scale unit relative to the ~340dp preview viewport so text matches preview proportions
        val refScale = (minOf(width, height).toFloat() / 340f).coerceAtLeast(0.5f)
        var textAnimAlpha = 1f
        var textAnimScale = 1f
        var textAnimOffsetX = 0f
        var textAnimOffsetY = 0f
        var textAnimRotZ = 0f

        when (td.animation) {
            TextAnimation.NONE, TextAnimation.TYPEWRITER -> Unit
            TextAnimation.WORD_SYNC, TextAnimation.KARAOKE -> {
                val pulse = sin(wordLocalPhase * PI).toFloat()
                textAnimScale = 1f + 0.04f * pulse
            }
            TextAnimation.POP_UP_WORDS -> {
                val pop = sin(wordLocalPhase * PI).toFloat()
                textAnimScale = 0.94f + 0.14f * pop
                textAnimOffsetY = -4f * refScale * pop
            }
            TextAnimation.FADE_IN -> textAnimAlpha = textAnimEaseOut
            TextAnimation.SLIDE_UP -> {
                textAnimAlpha = textAnimEaseOut
                textAnimOffsetY = (1f - textAnimEaseOut) * 28f * refScale
            }
            TextAnimation.SLIDE_DOWN -> {
                textAnimAlpha = textAnimEaseOut
                textAnimOffsetY = -(1f - textAnimEaseOut) * 28f * refScale
            }
            TextAnimation.ZOOM -> {
                textAnimAlpha = (textAnimRaw * 2.2f).coerceIn(0f, 1f)
                val p = textAnimRaw - 1f
                val overshoot = 2.1f
                textAnimScale = (p * p * ((overshoot + 1f) * p + overshoot) + 1f).coerceAtLeast(0.2f)
            }
            TextAnimation.BOUNCE, TextAnimation.BOUNCING_BALL -> {
                val beat = abs(sin(wordLocalPhase * PI)).toFloat()
                textAnimOffsetY = -7f * refScale * beat
                textAnimScale = 1f + 0.05f * beat
            }
            TextAnimation.SHAKE -> {
                val env = sin(wordLocalPhase * PI).toFloat()
                textAnimOffsetX = sin(elapsedMs * 0.09f) * 3.5f * refScale * env
                textAnimOffsetY = cos(elapsedMs * 0.11f) * 2.0f * refScale * env
                textAnimRotZ = sin(elapsedMs * 0.07f) * 1.8f * env
            }
            TextAnimation.FOLLOW_VOICE -> {
                val wave = abs(sin(wordLocalPhase * PI)).toFloat()
                textAnimScale = 0.96f + 0.14f * wave
                textAnimOffsetY = -5f * refScale * wave
            }
            TextAnimation.DYNAMIC_POS -> {
                val slot = ((textClip.startTimeMs / 900L) % 3L).toInt()
                textAnimOffsetY = when (slot) {
                    1 -> -18f * refScale
                    2 -> -9f * refScale
                    else -> 0f
                }
                textAnimOffsetX = when (slot) {
                    1 -> -7f * refScale
                    2 -> 7f * refScale
                    else -> 0f
                }
            }
            TextAnimation.EMPHASIS -> {
                val curWord = allWords.getOrNull(activeWordIdx)?.trim(',', '.', '!', '?').orEmpty()
                val isEmph = td.emphasisWords.any { it.equals(curWord, ignoreCase = true) } || curWord.length >= 5
                val pulse = sin(wordLocalPhase * PI).toFloat()
                textAnimScale = if (isEmph) 1f + 0.16f * pulse else 1f + 0.04f * pulse
            }
            TextAnimation.ROLLING_3D -> {
                textAnimOffsetY = (1f - textAnimEaseOut) * 12f * refScale
                textAnimAlpha = textAnimEaseOut
            }
        }

        if (td.dynamicPositionEnabled && td.animation != TextAnimation.DYNAMIC_POS) {
            val slot = ((textClip.startTimeMs / 1000L) % 3L).toInt()
            textAnimOffsetY += when (slot) {
                1 -> -14f * refScale
                2 -> -7f * refScale
                else -> 0f
            }
        }
        if (td.followObjectTracking) {
            textAnimOffsetX += sin(timelineMs * 0.0018f) * 9f * refScale
            textAnimOffsetY += cos(timelineMs * 0.0014f) * 5f * refScale
        }

        val finalAlpha = (eval.opacity * textAnimAlpha * td.textOpacity).coerceIn(0f, 1f)
        if (finalAlpha <= 0.01f) return

        val typeface = VideoFontCatalog.resolveAndroidTypeface(
            context = context,
            textData = td,
            boldOverride = isBoldCaption || isHormozi
        )
        val textSizePx = (td.fontSize * 0.64f).coerceAtLeast(10f) * refScale

        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            this.typeface = typeface
            this.textSize = textSizePx
            this.color = baseTextColorInt
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP && abs(td.letterSpacing) > 0.01f) {
                this.letterSpacing = (td.letterSpacing / td.fontSize.coerceAtLeast(10f)).coerceIn(-0.2f, 0.8f)
            }
        }

        val useWordSync = td.wordHighlightEnabled ||
            td.animation == TextAnimation.WORD_SYNC ||
            td.animation == TextAnimation.KARAOKE ||
            td.animation == TextAnimation.POP_UP_WORDS ||
            td.animation == TextAnimation.EMPHASIS ||
            td.animation == TextAnimation.BOUNCING_BALL ||
            td.animation == TextAnimation.FOLLOW_VOICE ||
            isKaraokeStyle || isHormozi

        val charSeq: CharSequence = if (useWordSync) {
            buildWordSyncSpannable(
                visibleRawText = visibleRawText,
                activeWordIdx = activeWordIdx,
                wordLocalPhase = wordLocalPhase,
                td = td,
                isHormozi = isHormozi,
                isKaraokeStyle = isKaraokeStyle,
                isBoldCaption = isBoldCaption,
                baseTextColorInt = baseTextColorInt,
                captionAccentInt = captionAccentInt
            )
        } else {
            visibleRawText
        }

        val maxTextWidth = (width * 0.86f).roundToInt().coerceAtLeast(64)
        val layoutAlignment = when (td.alignment) {
            TextAlignment.LEFT -> Layout.Alignment.ALIGN_NORMAL
            TextAlignment.CENTER -> Layout.Alignment.ALIGN_CENTER
            TextAlignment.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
        }
        val lineMult = td.lineSpacing.coerceIn(0.75f, 2.0f)

        val measureLayout = createStaticLayout(charSeq, textPaint, maxTextWidth, layoutAlignment, lineMult)
        var contentW = 0f
        for (i in 0 until measureLayout.lineCount) {
            contentW = maxOf(contentW, measureLayout.getLineWidth(i))
        }
        val tightWidth = contentW.roundToInt().coerceIn(8, maxTextWidth)
        val finalLayout = if (tightWidth < maxTextWidth) {
            createStaticLayout(charSeq, textPaint, tightWidth, layoutAlignment, lineMult)
        } else {
            measureLayout
        }
        val textW = tightWidth.toFloat()
        val textH = finalLayout.height.toFloat().coerceAtLeast(textSizePx)

        val padH = (if (isCaption) 14f else 10f) * refScale
        val padV = (if (isCaption) 7f else 6f) * refScale
        val boxW = textW + padH * 2f
        val boxH = textH + padV * 2f

        // Match VideoPreviewView anchor: captions sit near bottom-center, titles sit at center
        val anchorX = width * 0.5f
        val anchorY = if (isCaption) {
            height - (14f * refScale) - (boxH * 0.5f)
        } else {
            height * 0.5f
        }
        val posScale = width * 0.42f
        val cx = anchorX + eval.positionX * posScale + textAnimOffsetX
        val cy = anchorY + eval.positionY * posScale + textAnimOffsetY

        val curveRotation = if (td.isCurved || abs(td.curveAngle) > 1f) {
            (td.curveAngle.takeIf { abs(it) > 1f } ?: 14f) * 0.08f
        } else 0f

        val layerAlphaInt = (finalAlpha * 255f).roundToInt().coerceIn(0, 255)
        val saveCount = canvas.saveLayerAlpha(null, layerAlphaInt)
        canvas.translate(cx, cy)
        canvas.rotate(eval.rotation + textAnimRotZ + curveRotation)
        canvas.scale(eval.scaleX * textAnimScale, eval.scaleY * textAnimScale)

        // Background pill / box
        if (Color.alpha(pillBgInt) > 2) {
            val pillRadius = (if (isCaption) 999f else 10f * refScale).coerceAtMost(boxH * 0.5f)
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = pillBgInt
                style = Paint.Style.FILL
            }
            val bgRect = RectF(-boxW * 0.5f, -boxH * 0.5f, boxW * 0.5f, boxH * 0.5f)
            canvas.drawRoundRect(bgRect, pillRadius, pillRadius, bgPaint)
        }

        // Speaker badge above text if present
        if (td.speakerLabel.isNotBlank() || td.captionStyle == CaptionStyle.SPEAKER_TAG) {
            val badgeText = td.speakerLabel.ifBlank { "Speaker ${td.speakerId}" }.uppercase()
            val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                this.textSize = 8f * refScale
                this.color = speakerAccentInt
                this.textAlign = Paint.Align.CENTER
            }
            val bw = badgePaint.measureText(badgeText) + 12f * refScale
            val bh = 13f * refScale
            val badgeRect = RectF(-bw * 0.5f, -boxH * 0.5f - bh - 3f * refScale, bw * 0.5f, -boxH * 0.5f - 3f * refScale)
            val badgeBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(44, Color.red(speakerAccentInt), Color.green(speakerAccentInt), Color.blue(speakerAccentInt))
            }
            canvas.drawRoundRect(badgeRect, 4f * refScale, 4f * refScale, badgeBg)
            canvas.drawText(badgeText, 0f, badgeRect.centerY() + (badgePaint.textSize * 0.35f), badgePaint)
        }

        canvas.translate(-textW * 0.5f, -textH * 0.5f)

        // 1. 3D Extrusion Depth Stack
        if (td.depth3d > 0.5f) {
            val depthPaint = TextPaint(textPaint).apply {
                color = Color.argb(
                    216,
                    Color.red(td.depth3dColor.toInt()),
                    Color.green(td.depth3dColor.toInt()),
                    Color.blue(td.depth3dColor.toInt())
                )
                shader = null
            }
            val depthLayout = createStaticLayout(visibleRawText, depthPaint, tightWidth, layoutAlignment, lineMult)
            val layers = td.depth3d.toInt().coerceIn(2, 6)
            for (layer in layers downTo 1) {
                canvas.save()
                canvas.translate(layer * 0.9f * refScale, layer * 0.9f * refScale)
                depthLayout.draw(canvas)
                canvas.restore()
            }
        }

        // 2. Neon Glow / Drop Shadow halo pass
        if (td.glowIntensity > 0.05f || isNeonStyle) {
            val glowPaint = TextPaint(textPaint).apply {
                val gc = td.glowColor.toInt()
                color = Color.argb(
                    (td.glowIntensity.coerceIn(0.45f, 1f) * 255f).roundToInt(),
                    Color.red(gc),
                    Color.green(gc),
                    Color.blue(gc)
                )
                maskFilter = BlurMaskFilter((6f + td.glowIntensity * 10f) * refScale, BlurMaskFilter.Blur.NORMAL)
            }
            createStaticLayout(visibleRawText, glowPaint, tightWidth, layoutAlignment, lineMult).draw(canvas)
        } else if (td.shadowRadius > 0.1f && !isOutlineCaption && !isHormozi) {
            val shadowPaint = TextPaint(textPaint).apply {
                color = td.shadowColor.toInt()
                maskFilter = BlurMaskFilter((td.shadowRadius * 0.65f * refScale).coerceAtLeast(1f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.save()
            canvas.translate(td.shadowDx * refScale, td.shadowDy * refScale)
            createStaticLayout(visibleRawText, shadowPaint, tightWidth, layoutAlignment, lineMult).draw(canvas)
            canvas.restore()
        }

        // 3. Crisp Stroke Outline pass (uses Paint.Style.STROKE for clean video caption borders)
        if (td.outlineWidth > 0.4f || isOutlineCaption || isHormozi) {
            val strokePx = ((if (isHormozi || isOutlineCaption) maxOf(td.outlineWidth, 2.8f) else td.outlineWidth) * 1.15f * refScale)
                .coerceIn(1.5f, textSizePx * 0.28f)
            val strokePaint = TextPaint(textPaint).apply {
                style = Paint.Style.STROKE
                strokeWidth = strokePx
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
                color = td.outlineColor.toInt()
                shader = null
            }
            createStaticLayout(visibleRawText, strokePaint, tightWidth, layoutAlignment, lineMult).draw(canvas)
        }

        // 4. Primary Foreground Text (with optional gradient fill)
        if (td.fillMode == TextFillMode.GRADIENT && !useWordSync) {
            textPaint.shader = LinearGradient(
                0f, 0f, textW.coerceAtLeast(1f), textH.coerceAtLeast(1f),
                td.color.toInt(),
                td.secondaryColor.toInt(),
                Shader.TileMode.CLAMP
            )
        }
        finalLayout.draw(canvas)
        textPaint.shader = null

        canvas.restoreToCount(saveCount)
    }

    private fun buildWordSyncSpannable(
        visibleRawText: String,
        activeWordIdx: Int,
        wordLocalPhase: Float,
        td: com.auriscut.app.data.model.TextClipData,
        isHormozi: Boolean,
        isKaraokeStyle: Boolean,
        isBoldCaption: Boolean,
        baseTextColorInt: Int,
        captionAccentInt: Int
    ): CharSequence {
        val words = visibleRawText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return visibleRawText
        val activeClamped = activeWordIdx.coerceIn(0, words.lastIndex)
        val sb = SpannableStringBuilder()

        words.forEachIndexed { idx, word ->
            if (idx > 0) sb.append(' ')
            val start = sb.length
            val cleanWord = word.trim(',', '.', '!', '?')
            val isEmphasis = (td.animation == TextAnimation.EMPHASIS || isHormozi) &&
                (td.emphasisWords.any { it.equals(cleanWord, ignoreCase = true) } ||
                    (td.emphasisWords.isEmpty() && cleanWord.length >= 5))

            when {
                idx == activeClamped -> {
                    if (isKaraokeStyle && word.length > 1) {
                        val filledChars = (word.length * wordLocalPhase).toInt().coerceIn(1, word.length)
                        sb.append(word)
                        sb.setSpan(ForegroundColorSpan(captionAccentInt), start, start + filledChars, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        sb.setSpan(StyleSpan(Typeface.BOLD), start, start + filledChars, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        if (filledChars < word.length) {
                            val dimBase = withAlpha(baseTextColorInt, 0.72f)
                            sb.setSpan(ForegroundColorSpan(dimBase), start + filledChars, start + word.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        }
                    } else {
                        sb.append(word)
                        val activeCol = if (isHormozi && isEmphasis) 0xFF00E676.toInt() else captionAccentInt
                        sb.setSpan(ForegroundColorSpan(activeCol), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        sb.setSpan(StyleSpan(Typeface.BOLD), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                }
                idx < activeClamped -> {
                    sb.append(word)
                    val col = if (isKaraokeStyle) withAlpha(captionAccentInt, 0.92f) else baseTextColorInt
                    sb.setSpan(ForegroundColorSpan(col), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    if (isBoldCaption || isEmphasis) {
                        sb.setSpan(StyleSpan(Typeface.BOLD), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                }
                else -> {
                    sb.append(word)
                    sb.setSpan(ForegroundColorSpan(withAlpha(baseTextColorInt, 0.62f)), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            if (isEmphasis) {
                sb.setSpan(RelativeSizeSpan(1.22f), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        return sb
    }

    private fun withAlpha(argb: Int, factor: Float): Int {
        val a = (Color.alpha(argb) * factor.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(argb), Color.green(argb), Color.blue(argb))
    }

    @Suppress("DEPRECATION")
    private fun createStaticLayout(
        text: CharSequence,
        paint: TextPaint,
        widthPx: Int,
        alignment: Layout.Alignment,
        lineMult: Float
    ): StaticLayout {
        val safeWidth = widthPx.coerceAtLeast(8)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            StaticLayout.Builder.obtain(text, 0, text.length, paint, safeWidth)
                .setAlignment(alignment)
                .setLineSpacing(0f, lineMult)
                .setIncludePad(false)
                .build()
        } else {
            StaticLayout(text, paint, safeWidth, alignment, lineMult, 0f, false)
        }
    }

    override fun release() {
        super.release()
        try {
            if (overlayTexInitialized && overlayTexIds[0] != 0) {
                GLES20.glDeleteTextures(1, overlayTexIds, 0)
                overlayTexIds[0] = 0
            }
        } catch (_: Exception) {
        }
        overlayTexInitialized = false
        try {
            glProgram.delete()
        } catch (_: Exception) {
        }
        overlayBitmap?.let { if (!it.isRecycled) it.recycle() }
        overlayBitmap = null
        overlayCanvas = null
        imageOverlayCache.values.forEach { bmp ->
            if (bmp != null && !bmp.isRecycled) bmp.recycle()
        }
        imageOverlayCache.clear()
        videoOverlayFrameCache.values.forEach { bmp ->
            if (bmp != null && !bmp.isRecycled) bmp.recycle()
        }
        videoOverlayFrameCache.clear()
        videoOverlayLastFrameBucket.clear()
        videoOverlayRetrievers.values.forEach { r ->
            runCatching { r.release() }
        }
        videoOverlayRetrievers.clear()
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
            uniform sampler2D uOverlaySampler;
            uniform float uClipAlpha;
            uniform float uFlashAmount;
            uniform float uHasOverlay;
            varying vec2 vTexSamplingCoord;

            void main() {
                vec4 video = texture2D(uTexSampler, vTexSamplingCoord);
                vec3 rgb = video.rgb * clamp(uClipAlpha, 0.0, 1.0);
                if (uFlashAmount > 0.001) {
                    rgb = mix(rgb, vec3(1.0, 1.0, 1.0), clamp(uFlashAmount, 0.0, 1.0));
                }
                if (uHasOverlay > 0.5) {
                    vec2 ovCoord = vec2(vTexSamplingCoord.x, 1.0 - vTexSamplingCoord.y);
                    vec4 ov = texture2D(uOverlaySampler, ovCoord);
                    // Android ARGB_8888 Bitmaps uploaded via GLUtils.texImage2D use premultiplied alpha
                    rgb = rgb * (1.0 - ov.a) + ov.rgb;
                }
                gl_FragColor = vec4(clamp(rgb, 0.0, 1.0), 1.0);
            }
        """
    }
}
