package com.auriscut.app.engine

import android.content.Context
import android.graphics.Color
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.opengl.GLES20
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.auriscut.app.data.model.ChromaKeyConfig
import com.auriscut.app.data.model.Clip
import com.auriscut.app.data.model.ColorGrade
import com.auriscut.app.data.model.HslChannelAdjustment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

data class HslChannelDef(
    val key: String,
    val label: String,
    val centerHueDeg: Float,
    val swatchArgb: Long
)

data class ParsedCubeLut(
    val title: String,
    val size: Int,
    /** RGB byte triples packed in R-fastest, G-next, B-slowest order (size * size * size * 3 bytes). */
    val rgbBytes: ByteArray
)

data class BuiltInLutPreset(
    val id: String,
    val name: String,
    val subtitle: String,
    val previewColors: List<Long>
)

/**
 * Unified engine for:
 * 1. Real `.cube` 3D LUT parsing, file import, and built-in film LUT generation.
 * 2. 8-Channel HSL Selective Color definitions & preview color approximation.
 * 3. Chroma Key (Green/Blue Screen) configuration swatches.
 * 4. On-device audio silence detector for Auto-Cut Silences.
 */
object ProColorAndLutEngine {

    val hslChannels: List<HslChannelDef> = listOf(
        HslChannelDef("RED", "Red", 0f, 0xFFFF4D4DL),
        HslChannelDef("ORANGE", "Orange / Skin", 28f, 0xFFFF9642L),
        HslChannelDef("YELLOW", "Yellow", 58f, 0xFFFFE047L),
        HslChannelDef("GREEN", "Green", 120f, 0xFF4CD964L),
        HslChannelDef("CYAN", "Cyan", 180f, 0xFF38E8FFL),
        HslChannelDef("BLUE", "Blue", 230f, 0xFF4A8DFFL),
        HslChannelDef("PURPLE", "Purple", 275f, 0xFF9F6BFFL),
        HslChannelDef("MAGENTA", "Magenta", 320f, 0xFFFF55B8L)
    )

    val chromaSwatches: List<Pair<String, Long>> = listOf(
        "Green Screen" to 0xFF00D856L,
        "Studio Green" to 0xFF1DB954L,
        "Blue Screen" to 0xFF0055FFL,
        "Black Luma" to 0xFF080808L,
        "White Key" to 0xFFF8F8F8L,
        "Magenta" to 0xFFFF00AAL
    )

    val builtInLuts: List<BuiltInLutPreset> = listOf(
        BuiltInLutPreset(
            id = "builtin:teal_orange",
            name = "Teal & Orange",
            subtitle = "Blockbuster Hollywood shadow/skin split",
            previewColors = listOf(0xFF0F6B7AL, 0xFFFF8C2EL)
        ),
        BuiltInLutPreset(
            id = "builtin:kodak_2383",
            name = "Kodak 2383",
            subtitle = "Rich cinema print contrast & warm roll-off",
            previewColors = listOf(0xFF1B2B3AL, 0xFFD99B52L)
        ),
        BuiltInLutPreset(
            id = "builtin:fuji_eterna",
            name = "Fuji Eterna",
            subtitle = "Soft pastel cinema shadows & clean greens",
            previewColors = listOf(0xFF2D5B57L, 0xFFE3C8A8L)
        ),
        BuiltInLutPreset(
            id = "builtin:cyber_tokyo",
            name = "Cyber Tokyo",
            subtitle = "Neon cyan highlights & electric magenta shadows",
            previewColors = listOf(0xFF00E5FFL, 0xFF9E1F8EL)
        ),
        BuiltInLutPreset(
            id = "builtin:noir_film",
            name = "Noir 35mm",
            subtitle = "Deep silver-gelatin monochrome contrast",
            previewColors = listOf(0xFF121216L, 0xFFE6E6ECL)
        )
    )

    private val lutCache = ConcurrentHashMap<String, ParsedCubeLut>()

    fun getLutStorageDir(context: Context): File =
        File(context.filesDir, "luts").apply { if (!exists()) mkdirs() }

    /**
     * Imports a user `.cube` 3D LUT file via SAF URI, validates its structure, and persists it locally.
     */
    suspend fun importCubeLutFromUri(context: Context, uri: Uri): Result<Pair<String, String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val rawText = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use {
                    it.readText()
                } ?: throw IllegalStateException("Could not read selected .cube file")

                val parsed = parseCubeLutText(rawText, fallbackTitle = "Custom LUT")
                val safeName = parsed.title
                    .replace(Regex("[^A-Za-z0-9_\\- ]"), "")
                    .trim()
                    .ifBlank { "Custom_LUT_${System.currentTimeMillis() % 10000}" }
                val destFile = File(getLutStorageDir(context), "${safeName.replace(' ', '_')}_${System.currentTimeMillis()}.cube")
                destFile.writeText(rawText)
                lutCache[destFile.absolutePath] = parsed
                destFile.absolutePath to parsed.title
            }
        }

    fun loadLut(lutPath: String): ParsedCubeLut? {
        if (lutPath.isBlank()) return null
        lutCache[lutPath]?.let { return it }

        val parsed = if (lutPath.startsWith("builtin:")) {
            generateBuiltInLut(lutPath)
        } else {
            val f = File(lutPath)
            if (f.exists() && f.isFile) {
                runCatching { parseCubeLutText(f.readText(), f.nameWithoutExtension) }.getOrNull()
            } else null
        }

        if (parsed != null) {
            lutCache[lutPath] = parsed
        }
        return parsed
    }

    /**
     * Parses an Adobe `.cube` 3D LUT text file into packed 8-bit RGB triples.
     */
    fun parseCubeLutText(rawText: String, fallbackTitle: String = "Custom LUT"): ParsedCubeLut {
        var title = fallbackTitle
        var size = 0
        val floats = ArrayList<Float>(17 * 17 * 17 * 3)

        rawText.lineSequence().forEach { rawLine ->
            val line = rawLine.substringBefore('#').trim()
            if (line.isEmpty()) return@forEach
            when {
                line.startsWith("TITLE", ignoreCase = true) -> {
                    val t = line.substringAfter(' ', "").trim().trim('"')
                    if (t.isNotBlank()) title = t
                }
                line.startsWith("LUT_3D_SIZE", ignoreCase = true) -> {
                    size = line.substringAfter(' ', "").trim().toIntOrNull() ?: 0
                }
                line.startsWith("DOMAIN_", ignoreCase = true) ||
                    line.startsWith("LUT_1D_SIZE", ignoreCase = true) -> {
                    // Ignore header metadata lines
                }
                else -> {
                    val parts = line.split(Regex("\\s+"))
                    if (parts.size >= 3) {
                        val r = parts[0].toFloatOrNull()
                        val g = parts[1].toFloatOrNull()
                        val b = parts[2].toFloatOrNull()
                        if (r != null && g != null && b != null) {
                            floats.add(r.coerceIn(0f, 1f))
                            floats.add(g.coerceIn(0f, 1f))
                            floats.add(b.coerceIn(0f, 1f))
                        }
                    }
                }
            }
        }

        require(size in 2..65) { "Unsupported or missing LUT_3D_SIZE in .cube file" }
        val expectedTriples = size * size * size
        require(floats.size >= expectedTriples * 3) {
            "Incomplete .cube LUT data (found ${floats.size / 3} entries, expected $expectedTriples)"
        }

        // Pack into RGB bytes (cap to max 33 for fast GLES 2.0 2D texture strip width <= 1089)
        val outSize = min(size, 33)
        val bytes = ByteArray(outSize * outSize * outSize * 3)
        var dst = 0
        for (bIdx in 0 until outSize) {
            val sb = ((bIdx.toFloat() / (outSize - 1)) * (size - 1)).toInt().coerceIn(0, size - 1)
            for (gIdx in 0 until outSize) {
                val sg = ((gIdx.toFloat() / (outSize - 1)) * (size - 1)).toInt().coerceIn(0, size - 1)
                for (rIdx in 0 until outSize) {
                    val sr = ((rIdx.toFloat() / (outSize - 1)) * (size - 1)).toInt().coerceIn(0, size - 1)
                    val srcIdx = ((sb * size * size) + (sg * size) + sr) * 3
                    bytes[dst++] = (floats[srcIdx] * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
                    bytes[dst++] = (floats[srcIdx + 1] * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
                    bytes[dst++] = (floats[srcIdx + 2] * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
                }
            }
        }
        return ParsedCubeLut(title = title, size = outSize, rgbBytes = bytes)
    }

    /**
     * Generates genuine 17x17x17 3D LUT tables for built-in cinematic film looks.
     */
    private fun generateBuiltInLut(id: String): ParsedCubeLut {
        val size = 17
        val bytes = ByteArray(size * size * size * 3)
        val presetName = builtInLuts.firstOrNull { it.id == id }?.name ?: "Cinema LUT"
        var idx = 0
        for (b in 0 until size) {
            val fb = b.toFloat() / (size - 1)
            for (g in 0 until size) {
                val fg = g.toFloat() / (size - 1)
                for (r in 0 until size) {
                    val fr = r.toFloat() / (size - 1)
                    val luma = 0.299f * fr + 0.587f * fg + 0.114f * fb
                    var nr = fr
                    var ng = fg
                    var nb = fb
                    when (id) {
                        "builtin:teal_orange" -> {
                            val shadowWeight = (1f - luma).pow(1.4f)
                            val highWeight = luma.pow(1.2f)
                            nr = (fr * (1f + 0.14f * highWeight) - 0.08f * shadowWeight).coerceIn(0f, 1f)
                            ng = (fg * 1.02f + 0.02f * shadowWeight).coerceIn(0f, 1f)
                            nb = (fb * (1f - 0.12f * highWeight) + 0.14f * shadowWeight).coerceIn(0f, 1f)
                            // Gentle S-curve contrast
                            nr = sCurve(nr, 0.22f)
                            ng = sCurve(ng, 0.20f)
                            nb = sCurve(nb, 0.18f)
                        }
                        "builtin:kodak_2383" -> {
                            nr = sCurve((fr * 1.06f + 0.015f).coerceIn(0f, 1f), 0.30f)
                            ng = sCurve((fg * 1.01f).coerceIn(0f, 1f), 0.28f)
                            nb = sCurve((fb * 0.94f + 0.025f * (1f - luma)).coerceIn(0f, 1f), 0.26f)
                        }
                        "builtin:fuji_eterna" -> {
                            // Lifted blacks, soft pastel highlights, emerald greens
                            nr = (0.04f + fr * 0.92f).coerceIn(0f, 1f)
                            ng = (0.045f + fg * 0.95f).coerceIn(0f, 1f)
                            nb = (0.05f + fb * 0.91f).coerceIn(0f, 1f)
                            val desat = 0.14f
                            nr = nr + (luma - nr) * desat
                            ng = ng + (luma - ng) * (desat * 0.4f)
                            nb = nb + (luma - nb) * desat
                        }
                        "builtin:cyber_tokyo" -> {
                            val shadowW = (1f - luma).pow(1.3f)
                            val highW = luma.pow(1.1f)
                            nr = sCurve((fr + 0.14f * shadowW - 0.04f * highW).coerceIn(0f, 1f), 0.28f)
                            ng = sCurve((fg - 0.05f * shadowW + 0.12f * highW).coerceIn(0f, 1f), 0.22f)
                            nb = sCurve((fb + 0.18f * shadowW + 0.10f * highW).coerceIn(0f, 1f), 0.28f)
                        }
                        "builtin:noir_film" -> {
                            val mono = sCurve((0.36f * fr + 0.54f * fg + 0.10f * fb).coerceIn(0f, 1f), 0.42f)
                            nr = mono
                            ng = mono
                            nb = (mono * 1.03f).coerceIn(0f, 1f)
                        }
                    }
                    bytes[idx++] = (nr * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
                    bytes[idx++] = (ng * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
                    bytes[idx++] = (nb * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
                }
            }
        }
        return ParsedCubeLut(title = presetName, size = size, rgbBytes = bytes)
    }

    private fun sCurve(x: Float, amount: Float): Float {
        val smooth = x * x * (3f - 2f * x)
        return (x * (1f - amount) + smooth * amount).coerceIn(0f, 1f)
    }

    /**
     * Computes a fast live preview RGB color tint/saturation/contrast approximation for active
     * `.cube` LUTs and 8-channel HSL adjustments so the Compose preview responds instantaneously.
     */
    fun estimatePreviewColorAdjustment(grade: ColorGrade): ColorGrade {
        var eff = grade
        if (grade.hasLut()) {
            val k = grade.lutIntensity.coerceIn(0f, 1f)
            eff = when (grade.lutPath) {
                "builtin:teal_orange" -> eff.copy(
                    contrast = (eff.contrast + 0.18f * k).coerceIn(-1f, 1f),
                    temperature = (eff.temperature + 0.14f * k).coerceIn(-1f, 1f),
                    saturation = (eff.saturation + 0.16f * k).coerceIn(-1f, 1f)
                )
                "builtin:kodak_2383" -> eff.copy(
                    contrast = (eff.contrast + 0.24f * k).coerceIn(-1f, 1f),
                    temperature = (eff.temperature + 0.18f * k).coerceIn(-1f, 1f),
                    shadows = (eff.shadows - 0.12f * k).coerceIn(-1f, 1f)
                )
                "builtin:fuji_eterna" -> eff.copy(
                    fade = (eff.fade + 0.22f * k).coerceIn(0f, 1f),
                    saturation = (eff.saturation - 0.16f * k).coerceIn(-1f, 1f),
                    tint = (eff.tint + 0.10f * k).coerceIn(-1f, 1f)
                )
                "builtin:cyber_tokyo" -> eff.copy(
                    contrast = (eff.contrast + 0.22f * k).coerceIn(-1f, 1f),
                    saturation = (eff.saturation + 0.28f * k).coerceIn(-1f, 1f),
                    temperature = (eff.temperature - 0.20f * k).coerceIn(-1f, 1f),
                    tint = (eff.tint - 0.18f * k).coerceIn(-1f, 1f)
                )
                "builtin:noir_film" -> eff.copy(
                    saturation = (eff.saturation - 1.0f * k).coerceIn(-1f, 1f),
                    contrast = (eff.contrast + 0.34f * k).coerceIn(-1f, 1f)
                )
                else -> {
                    // For imported custom .cube LUTs, sample the LUT center & corners to approximate preview look
                    val parsed = loadLut(grade.lutPath)
                    if (parsed != null) {
                        val s = parsed.size
                        val mid = s / 2
                        val midIdx = ((mid * s * s) + (mid * s) + mid) * 3
                        val mr = (parsed.rgbBytes[midIdx].toInt() and 0xFF) / 255f
                        val mg = (parsed.rgbBytes[midIdx + 1].toInt() and 0xFF) / 255f
                        val mb = (parsed.rgbBytes[midIdx + 2].toInt() and 0xFF) / 255f
                        val tempDelta = ((mr - mb) * 1.4f * k)
                        val tintDelta = ((mg - (mr + mb) * 0.5f) * 1.4f * k)
                        val brightDelta = (((mr + mg + mb) / 3f - 0.5f) * 1.1f * k)
                        eff.copy(
                            temperature = (eff.temperature + tempDelta).coerceIn(-1f, 1f),
                            tint = (eff.tint + tintDelta).coerceIn(-1f, 1f),
                            brightness = (eff.brightness + brightDelta).coerceIn(-1f, 1f)
                        )
                    } else eff
                }
            }
        }
        if (grade.hasHslAdjustments()) {
            var satSum = 0f
            var lumSum = 0f
            var tempShift = 0f
            var tintShift = 0f
            grade.hslChannels.forEach { (key, adj) ->
                satSum += adj.saturation * 0.22f
                lumSum += adj.luminance * 0.16f
                when (key) {
                    "RED", "ORANGE", "YELLOW" -> tempShift += (adj.saturation * 0.16f - adj.hue * 0.12f)
                    "CYAN", "BLUE" -> tempShift -= (adj.saturation * 0.16f + adj.hue * 0.10f)
                    "GREEN" -> tintShift += adj.saturation * 0.18f
                    "PURPLE", "MAGENTA" -> tintShift -= adj.saturation * 0.16f
                }
            }
            eff = eff.copy(
                saturation = (eff.saturation + satSum).coerceIn(-1f, 1f),
                brightness = (eff.brightness + lumSum).coerceIn(-1f, 1f),
                temperature = (eff.temperature + tempShift).coerceIn(-1f, 1f),
                tint = (eff.tint + tintShift).coerceIn(-1f, 1f)
            )
        }
        return eff
    }

    /**
     * Scans a clip's audio energy (using existing waveform or extracting packet energies via MediaExtractor)
     * and returns a list of (startLocalMs, endLocalMs) speech/sound segments with silent gaps removed.
     */
    suspend fun detectNonSilentSegments(
        context: Context,
        clip: Clip,
        silenceThreshold: Float = 0.14f,
        minSilenceMs: Long = 550L,
        paddingMs: Long = 120L
    ): List<Pair<Long, Long>> = withContext(Dispatchers.IO) {
        val clipDur = clip.durationMs.coerceAtLeast(500L)
        val buckets: FloatArray = if (clip.waveform.size >= 16) {
            clip.waveform.toFloatArray()
        } else {
            extractAudioEnergyBuckets(context, clip, bucketCount = 96)
        }

        if (buckets.isEmpty()) return@withContext emptyList()
        val maxAmp = buckets.maxOrNull()?.coerceAtLeast(0.001f) ?: 1f
        val norm = FloatArray(buckets.size) { (buckets[it] / maxAmp).coerceIn(0f, 1f) }
        val msPerBucket = clipDur.toFloat() / norm.size.toFloat()

        // Find active speech/sound runs
        val rawSegments = mutableListOf<Pair<Long, Long>>()
        var inSound = false
        var segStartMs = 0L

        for (i in norm.indices) {
            val loud = norm[i] >= silenceThreshold
            val tMs = (i * msPerBucket).toLong()
            if (loud && !inSound) {
                inSound = true
                segStartMs = (tMs - paddingMs).coerceAtLeast(0L)
            } else if (!loud && inSound) {
                // Check if silence continues for at least minSilenceMs
                var silentBucketsAhead = 0
                val minSilentBuckets = (minSilenceMs / msPerBucket).toInt().coerceAtLeast(2)
                var j = i
                while (j < norm.size && norm[j] < silenceThreshold && silentBucketsAhead < minSilentBuckets) {
                    silentBucketsAhead++
                    j++
                }
                if (silentBucketsAhead >= minSilentBuckets) {
                    val segEndMs = (tMs + paddingMs).coerceAtMost(clipDur)
                    if (segEndMs - segStartMs >= 260L) {
                        rawSegments.add(segStartMs to segEndMs)
                    }
                    inSound = false
                }
            }
        }
        if (inSound) {
            val segEndMs = clipDur
            if (segEndMs - segStartMs >= 260L) {
                rawSegments.add(segStartMs to segEndMs)
            }
        }

        // Merge overlapping/adjacent segments
        val merged = mutableListOf<Pair<Long, Long>>()
        for (seg in rawSegments) {
            val last = merged.lastOrNull()
            if (last != null && seg.first <= last.second + 180L) {
                merged[merged.lastIndex] = last.first to max(last.second, seg.second)
            } else {
                merged.add(seg)
            }
        }
        merged
    }

    private fun extractAudioEnergyBuckets(
        context: Context,
        clip: Clip,
        bucketCount: Int
    ): FloatArray {
        val buckets = FloatArray(bucketCount)
        val counts = IntArray(bucketCount)
        val extractor = MediaExtractor()
        try {
            if (clip.mediaUri.startsWith("/")) {
                extractor.setDataSource(clip.mediaUri)
            } else {
                extractor.setDataSource(context, Uri.parse(clip.mediaUri), null)
            }
            var audioIdx = -1
            for (i in 0 until extractor.trackCount) {
                val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioIdx = i
                    break
                }
            }
            if (audioIdx < 0) return FloatArray(0)
            extractor.selectTrack(audioIdx)
            val startUs = clip.trimStartMs * 1000L
            val endUs = (clip.trimStartMs + (clip.durationMs * clip.speed).toLong()).coerceAtLeast(clip.trimStartMs + 500L) * 1000L
            val spanUs = (endUs - startUs).coerceAtLeast(100_000L)
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

            val buf = ByteBuffer.allocate(32 * 1024)
            var samplesRead = 0
            while (samplesRead < 4000) {
                val sz = extractor.readSampleData(buf, 0)
                if (sz < 0) break
                val pts = extractor.sampleTime
                if (pts > endUs) break
                if (pts >= startUs) {
                    val idx = (((pts - startUs).toFloat() / spanUs.toFloat()) * bucketCount).toInt()
                        .coerceIn(0, bucketCount - 1)
                    // Encoded audio packet size correlates closely with speech energy vs silence frames
                    buckets[idx] += sz.toFloat()
                    counts[idx]++
                }
                samplesRead++
                extractor.advance()
            }
            for (i in buckets.indices) {
                if (counts[i] > 0) buckets[i] /= counts[i].toFloat()
            }
        } catch (_: Exception) {
            return FloatArray(0)
        } finally {
            runCatching { extractor.release() }
        }
        return buckets
    }
}

/**
 * Real OpenGL ES 2.0 GPU Shader Effect for Media3 Transformer Export that executes:
 * 1. 8-Channel HSL Selective Color grading
 * 2. 3D `.cube` LUT trilinear texture lookup
 * 3. Chroma Key (Green/Blue Screen) with soft edge feathering & spill suppression
 */
@UnstableApi
class ProColorAndKeyGlEffect(
    private val clip: Clip
) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        return ProColorAndKeyShaderProgram(clip, useHdr)
    }

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean {
        val g = clip.colorGrade
        val hasHsl = g.hasHslAdjustments()
        val hasLut = g.hasLut() && ProColorAndLutEngine.loadLut(g.lutPath) != null
        val hasChroma = clip.chromaKey.enabled
        return !hasHsl && !hasLut && !hasChroma
    }
}

@UnstableApi
private class ProColorAndKeyShaderProgram(
    private val clip: Clip,
    useHdr: Boolean
) : BaseGlShaderProgram(useHdr, /* texturePoolCapacity = */ 1) {

    private val glProgram: GlProgram
    private var lutTexId: Int = 0
    private var lutSize: Int = 0
    private val lutIntensity: Float

    private val hslHue = FloatArray(8)
    private val hslSat = FloatArray(8)
    private val hslLum = FloatArray(8)
    private val hasHsl: Boolean

    private val chroma: ChromaKeyConfig = clip.chromaKey
    private val keyR: Float
    private val keyG: Float
    private val keyB: Float

    init {
        val grade = clip.colorGrade
        hasHsl = grade.hasHslAdjustments()
        val channelKeys = ProColorAndLutEngine.hslChannels.map { it.key }
        channelKeys.forEachIndexed { idx, key ->
            val adj = grade.hslChannels[key] ?: HslChannelAdjustment()
            hslHue[idx] = adj.hue.coerceIn(-1f, 1f)
            hslSat[idx] = adj.saturation.coerceIn(-1f, 1f)
            hslLum[idx] = adj.luminance.coerceIn(-1f, 1f)
        }

        val argb = chroma.keyColor.toInt()
        keyR = Color.red(argb) / 255f
        keyG = Color.green(argb) / 255f
        keyB = Color.blue(argb) / 255f

        val parsedLut = if (grade.hasLut()) ProColorAndLutEngine.loadLut(grade.lutPath) else null
        lutIntensity = if (parsedLut != null) (grade.lutIntensity * clip.filterIntensity).coerceIn(0f, 1f) else 0f

        try {
            glProgram = GlProgram(VERTEX_SHADER, FRAGMENT_SHADER)
            glProgram.setBufferAttribute(
                "aFramePosition",
                GlUtil.getNormalizedCoordinateBounds(),
                GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE
            )
            if (parsedLut != null) {
                uploadLutStripTexture(parsedLut)
            }
        } catch (e: Exception) {
            throw VideoFrameProcessingException("Failed to initialize ProColorAndKey GL shader", e)
        }
    }

    private fun uploadLutStripTexture(lut: ParsedCubeLut) {
        val s = lut.size
        lutSize = s
        // Pack 3D LUT (s x s x s) into a 2D GLES 2.0 texture strip: width = s * s, height = s
        // Row y = g, Column x = b * s + r
        val stripWidth = s * s
        val stripHeight = s
        val stripBytes = ByteArray(stripWidth * stripHeight * 3)
        for (g in 0 until s) {
            for (b in 0 until s) {
                for (r in 0 until s) {
                    val src = ((b * s * s) + (g * s) + r) * 3
                    val dst = ((g * stripWidth) + (b * s + r)) * 3
                    stripBytes[dst] = lut.rgbBytes[src]
                    stripBytes[dst + 1] = lut.rgbBytes[src + 1]
                    stripBytes[dst + 2] = lut.rgbBytes[src + 2]
                }
            }
        }
        val buf = ByteBuffer.allocateDirect(stripBytes.size).apply {
            put(stripBytes)
            position(0)
        }
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        lutTexId = ids[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTexId)
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexImage2D(
            GLES20.GL_TEXTURE_2D,
            0,
            GLES20.GL_RGB,
            stripWidth,
            stripHeight,
            0,
            GLES20.GL_RGB,
            GLES20.GL_UNSIGNED_BYTE,
            buf
        )
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size = Size(inputWidth, inputHeight)

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        glProgram.use()
        glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
        if (lutTexId != 0 && lutSize > 0) {
            glProgram.setSamplerTexIdUniform("uLutSampler", lutTexId, 1)
            glProgram.setFloatUniform("uLutSize", lutSize.toFloat())
            glProgram.setFloatUniform("uLutIntensity", lutIntensity)
        } else {
            glProgram.setSamplerTexIdUniform("uLutSampler", inputTexId, 1)
            glProgram.setFloatUniform("uLutSize", 0f)
            glProgram.setFloatUniform("uLutIntensity", 0f)
        }

        glProgram.setFloatUniform("uHslEnabled", if (hasHsl) 1f else 0f)
        glProgram.setFloatsUniform("uHslHue", hslHue)
        glProgram.setFloatsUniform("uHslSat", hslSat)
        glProgram.setFloatsUniform("uHslLum", hslLum)

        glProgram.setFloatUniform("uChromaEnabled", if (chroma.enabled) 1f else 0f)
        glProgram.setFloatsUniform("uKeyColor", floatArrayOf(keyR, keyG, keyB))
        glProgram.setFloatUniform("uChromaStrength", chroma.strength.coerceIn(0.02f, 0.95f))
        glProgram.setFloatUniform("uChromaFeather", chroma.feather.coerceIn(0.01f, 0.65f))
        glProgram.setFloatUniform("uChromaSpill", chroma.spillSuppression.coerceIn(0f, 1f))

        glProgram.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
    }

    override fun release() {
        super.release()
        if (lutTexId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(lutTexId), 0)
            lutTexId = 0
        }
        runCatching { glProgram.delete() }
    }

    companion object {
        private const val VERTEX_SHADER = """
            attribute vec4 aFramePosition;
            varying vec2 vTexSamplingCoord;
            void main() {
                gl_Position = aFramePosition;
                vTexSamplingCoord = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);
            }
        """

        private const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uTexSampler;
            uniform sampler2D uLutSampler;
            uniform float uLutSize;
            uniform float uLutIntensity;

            uniform float uHslEnabled;
            uniform float uHslHue[8];
            uniform float uHslSat[8];
            uniform float uHslLum[8];

            uniform float uChromaEnabled;
            uniform vec3 uKeyColor;
            uniform float uChromaStrength;
            uniform float uChromaFeather;
            uniform float uChromaSpill;

            varying vec2 vTexSamplingCoord;

            vec3 rgbToHsl(vec3 c) {
                float maxC = max(c.r, max(c.g, c.b));
                float minC = min(c.r, min(c.g, c.b));
                float l = (maxC + minC) * 0.5;
                float d = maxC - minC;
                if (d < 0.0001) return vec3(0.0, 0.0, l);
                float s = l > 0.5 ? d / (2.0 - maxC - minC) : d / (maxC + minC);
                float h;
                if (maxC == c.r) h = (c.g - c.b) / d + (c.g < c.b ? 6.0 : 0.0);
                else if (maxC == c.g) h = (c.b - c.r) / d + 2.0;
                else h = (c.r - c.g) / d + 4.0;
                return vec3(h / 6.0, s, l);
            }

            float hue2rgb(float p, float q, float t) {
                if (t < 0.0) t += 1.0;
                if (t > 1.0) t -= 1.0;
                if (t < 1.0 / 6.0) return p + (q - p) * 6.0 * t;
                if (t < 0.5) return q;
                if (t < 2.0 / 3.0) return p + (q - p) * (2.0 / 3.0 - t) * 6.0;
                return p;
            }

            vec3 hslToRgb(vec3 hsl) {
                if (hsl.y <= 0.0001) return vec3(hsl.z);
                float q = hsl.z < 0.5 ? hsl.z * (1.0 + hsl.y) : hsl.z + hsl.y - hsl.z * hsl.y;
                float p = 2.0 * hsl.z - q;
                return vec3(
                    hue2rgb(p, q, hsl.x + 1.0 / 3.0),
                    hue2rgb(p, q, hsl.x),
                    hue2rgb(p, q, hsl.x - 1.0 / 3.0)
                );
            }

            float hueWeight(float hDeg, float centerDeg, float widthDeg) {
                float diff = abs(hDeg - centerDeg);
                if (diff > 180.0) diff = 360.0 - diff;
                return clamp(1.0 - diff / widthDeg, 0.0, 1.0);
            }

            vec3 applyLut3D(vec3 color, float size) {
                float slice = color.b * (size - 1.0);
                float slice0 = floor(slice);
                float slice1 = min(size - 1.0, slice0 + 1.0);
                float frac = slice - slice0;

                float rCoord = (color.r * (size - 1.0) + 0.5) / size;
                float gCoord = (color.g * (size - 1.0) + 0.5) / size;

                vec2 uv0 = vec2((slice0 + rCoord) / size, gCoord);
                vec2 uv1 = vec2((slice1 + rCoord) / size, gCoord);

                vec3 c0 = texture2D(uLutSampler, uv0).rgb;
                vec3 c1 = texture2D(uLutSampler, uv1).rgb;
                return mix(c0, c1, frac);
            }

            void main() {
                vec4 tex = texture2D(uTexSampler, vTexSamplingCoord);
                vec3 col = tex.rgb;
                float alpha = tex.a;

                // 1. 8-Channel Selective HSL Color Grading
                if (uHslEnabled > 0.5) {
                    vec3 hsl = rgbToHsl(col);
                    float hDeg = hsl.x * 360.0;
                    float centers[8];
                    centers[0] = 0.0;   centers[1] = 28.0;  centers[2] = 58.0;  centers[3] = 120.0;
                    centers[4] = 180.0; centers[5] = 230.0; centers[6] = 275.0; centers[7] = 320.0;
                    float dH = 0.0;
                    float dS = 0.0;
                    float dL = 0.0;
                    for (int i = 0; i < 8; i++) {
                        float w = hueWeight(hDeg, centers[i], 38.0);
                        dH += uHslHue[i] * w;
                        dS += uHslSat[i] * w;
                        dL += uHslLum[i] * w;
                    }
                    float satGate = smoothstep(0.04, 0.18, hsl.y);
                    hsl.x = fract(hsl.x + (dH * 30.0 / 360.0) * satGate);
                    hsl.y = clamp(hsl.y * (1.0 + dS * 0.85), 0.0, 1.0);
                    hsl.z = clamp(hsl.z + dL * 0.28 * satGate, 0.0, 1.0);
                    col = hslToRgb(hsl);
                }

                // 2. 3D .cube LUT Trilinear Lookup
                if (uLutSize > 1.5 && uLutIntensity > 0.005) {
                    vec3 lutCol = applyLut3D(clamp(col, 0.0, 1.0), uLutSize);
                    col = mix(col, lutCol, uLutIntensity);
                }

                // 3. Chroma Key (YCbCr color distance + spill suppression)
                if (uChromaEnabled > 0.5) {
                    float cb = -0.168736 * col.r - 0.331264 * col.g + 0.5 * col.b;
                    float cr =  0.5 * col.r - 0.418688 * col.g - 0.081312 * col.b;
                    float kcb = -0.168736 * uKeyColor.r - 0.331264 * uKeyColor.g + 0.5 * uKeyColor.b;
                    float kcr =  0.5 * uKeyColor.r - 0.418688 * uKeyColor.g - 0.081312 * uKeyColor.b;
                    float dist = distance(vec2(cb, cr), vec2(kcb, kcr));
                    float mask = smoothstep(uChromaStrength * 0.48, uChromaStrength * 0.48 + uChromaFeather * 0.25 + 0.01, dist);
                    alpha *= mask;

                    // Despill edge tint
                    float spillFactor = (1.0 - mask) * uChromaSpill;
                    float luma = dot(col, vec3(0.299, 0.587, 0.114));
                    col = mix(col, vec3(luma), spillFactor * 0.65);
                    col *= mask;
                }

                gl_FragColor = vec4(col, alpha);
            }
        """
    }
}
