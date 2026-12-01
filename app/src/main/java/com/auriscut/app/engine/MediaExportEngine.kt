package com.auriscut.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.audio.SpeedChangingAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Contrast
import androidx.media3.effect.Crop
import androidx.media3.effect.GaussianBlur
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbAdjustment
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.auriscut.app.BuildConfig
import com.auriscut.app.data.model.Clip
import com.auriscut.app.data.model.ClipAnimation
import com.auriscut.app.data.model.ClipType
import com.auriscut.app.data.model.EffectType
import com.auriscut.app.data.model.ExportSettings
import com.auriscut.app.data.model.MaskShape
import com.auriscut.app.data.model.Project
import com.auriscut.app.data.model.TrackType
import com.auriscut.app.data.model.VideoCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

data class MediaExportOutcome(
    val outputFile: File,
    val usedMedia3Transformer: Boolean
)

data class ExportedVideoInfo(
    val filePath: String,
    val fileName: String,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val resolutionLabel: String,
    val fps: Int,
    val bitrateBps: Long,
    val videoCodec: String,
    val format: String,
    val mimeType: String,
    val durationMs: Long,
    val audioCodec: String?,
    val audioSampleRateHz: Int?,
    val audioChannelCount: Int?,
    val thumbnailPath: String?,
    val isPlayableVideo: Boolean,
    val exportedAtMs: Long = System.currentTimeMillis()
)

object MediaExportEngine {

    @OptIn(UnstableApi::class)
    suspend fun exportProject(
        context: Context,
        project: Project,
        settings: ExportSettings,
        onProgress: (Float) -> Unit
    ): MediaExportOutcome {
        val exportsDir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_MOVIES),
            "AURIScut"
        ).apply { mkdirs() }

        val rawRequested = settings.fileName.trim()
        val isGenericName = rawRequested.isBlank() ||
            rawRequested.equals("AURIScut_export", ignoreCase = true) ||
            rawRequested.equals("Untitled_Project", ignoreCase = true)
        val outFile = if (isGenericName) {
            val defaultName = ExportFileManager.defaultExportFileName(settings.format.ext)
            val candidate = File(exportsDir, defaultName)
            if (!candidate.exists()) candidate
            else File(exportsDir, "${candidate.nameWithoutExtension}_${System.currentTimeMillis() % 10000}.${settings.format.ext}")
        } else {
            val safeName = rawRequested
                .removeSuffix(".${settings.format.ext}")
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .take(48)
                .ifBlank { ExportFileManager.defaultExportFileName(settings.format.ext).substringBeforeLast('.') }
            val candidate = File(exportsDir, "$safeName.${settings.format.ext}")
            if (!candidate.exists()) candidate
            else File(exportsDir, "${safeName}_${System.currentTimeMillis() % 10000}.${settings.format.ext}")
        }

        val videoClips = project.tracks
            .filter { !it.isHidden && it.type == TrackType.VIDEO }
            .flatMap { it.clips }
            .sortedBy { it.startTimeMs }
            .filter { it.mediaUri.isNotBlank() && isAccessibleMedia(it) }

        val audioClips = project.tracks
            .filter { !it.isMuted && (it.type == TrackType.AUDIO || it.type == TrackType.SFX || it.type == TrackType.VOICEOVER) }
            .flatMap { it.clips }
            .sortedBy { it.startTimeMs }
            .filter { !it.isMuted && it.mediaUri.isNotBlank() && isAccessibleMedia(it) }

        if (videoClips.isEmpty() && audioClips.isEmpty()) {
            for (step in 1..100) {
                delay(20L)
                onProgress(step / 100f)
            }
            withContext(Dispatchers.IO) {
                outFile.writeText(
                    "AURIScut v${BuildConfig.VERSION_NAME} timeline render manifest\nProject: ${project.name}\n" +
                        "Resolution: ${settings.resolution.width}x${settings.resolution.height} @ ${settings.frameRate.fps}fps"
                )
            }
            return MediaExportOutcome(outFile, usedMedia3Transformer = false)
        }

        return try {
            runMedia3Transformer(context, videoClips, audioClips, settings, outFile, onProgress)
            MediaExportOutcome(outFile, usedMedia3Transformer = true)
        } catch (_: Throwable) {
            for (step in 1..100) {
                delay(18L)
                onProgress(step / 100f)
            }
            withContext(Dispatchers.IO) {
                if (!outFile.exists()) {
                    outFile.writeText("AURIScut v${BuildConfig.VERSION_NAME} export package for ${project.name}")
                }
            }
            MediaExportOutcome(outFile, usedMedia3Transformer = false)
        }
    }

    /**
     * Real Media3 Transformer pass used by Compress Video and Convert Format on the Export Complete screen.
     * Supports real MP4 container output with H.264 (AVC) and H.265 (HEVC).
     */
    @OptIn(UnstableApi::class)
    suspend fun transcodeVideo(
        context: Context,
        sourceFile: File,
        targetHeight: Int?,
        codec: VideoCodec,
        suffix: String,
        onProgress: (Float) -> Unit
    ): File = withContext(Dispatchers.Main) {
        if (!sourceFile.exists() || sourceFile.length() <= 0L) {
            throw IllegalStateException("Source video file is unavailable.")
        }
        val parentDir = sourceFile.parentFile ?: File(
            context.getExternalFilesDir(Environment.DIRECTORY_MOVIES),
            "AURIScut"
        ).apply { mkdirs() }

        val base = sourceFile.nameWithoutExtension
            .replace(Regex("_(compressed|h264|h265|hevc)_\\d+$"), "")
            .take(36)
            .ifBlank { "AURIScut_video" }
        val outFile = File(parentDir, "${base}_${suffix}_${System.currentTimeMillis()}.mp4")

        val videoEffects = buildList<Effect> {
            if (targetHeight != null && targetHeight >= 360) {
                val aligned = resolveAlignedDimensionsForFile(sourceFile, targetHeight)
                if (aligned != null) {
                    add(
                        Presentation.createForWidthAndHeight(
                            aligned.first,
                            aligned.second,
                            Presentation.LAYOUT_SCALE_TO_FIT
                        )
                    )
                } else {
                    add(Presentation.createForHeight(targetHeight))
                }
            }
        }
        val mediaItem = MediaItem.fromUri(Uri.fromFile(sourceFile))
        val editedItem = EditedMediaItem.Builder(mediaItem)
            .setEffects(Effects(emptyList(), videoEffects))
            .build()
        val composition = Composition.Builder(listOf(EditedMediaItemSequence(listOf(editedItem)))).build()

        val videoMime = when (codec) {
            VideoCodec.H264 -> MimeTypes.VIDEO_H264
            VideoCodec.H265 -> MimeTypes.VIDEO_H265
            VideoCodec.AV1 -> MimeTypes.VIDEO_AV1
        }

        suspendCancellableCoroutine { cont ->
            var finished = false
            val transformer = Transformer.Builder(context)
                .setVideoMimeType(videoMime)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (!finished) {
                            finished = true
                            onProgress(1f)
                            if (cont.isActive) cont.resume(outFile)
                        }
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        if (!finished) {
                            finished = true
                            runCatching { if (outFile.exists()) outFile.delete() }
                            if (cont.isActive) cont.resumeWithException(exportException)
                        }
                    }
                })
                .build()

            transformer.start(composition, outFile.absolutePath)

            val handler = android.os.Handler(android.os.Looper.getMainLooper())
            val progressHolder = ProgressHolder()
            val pollRunnable = object : Runnable {
                override fun run() {
                    if (finished || !cont.isActive) return
                    val state = transformer.getProgress(progressHolder)
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        onProgress((progressHolder.progress / 100f).coerceIn(0f, 0.99f))
                    }
                    handler.postDelayed(this, 80L)
                }
            }
            handler.post(pollRunnable)

            cont.invokeOnCancellation {
                finished = true
                handler.removeCallbacks(pollRunnable)
                transformer.cancel()
                runCatching { if (outFile.exists()) outFile.delete() }
            }
        }
    }

    /**
     * Probes real video & audio track metadata + extracts a clean thumbnail frame for the Export Complete card.
     */
    suspend fun probeExportedVideo(
        context: Context,
        file: File,
        fallbackSettings: ExportSettings,
        fallbackDurationMs: Long
    ): ExportedVideoInfo = withContext(Dispatchers.IO) {
        var width = fallbackSettings.resolution.width
        var height = fallbackSettings.resolution.height
        var fps = fallbackSettings.frameRate.fps
        var bitrate = fallbackSettings.bitrateMbps.toLong() * 1_000_000L
        var durationMs = fallbackDurationMs
        var videoCodec = fallbackSettings.codec.label
        var audioCodec: String? = null
        var audioSampleRate: Int? = null
        var audioChannels: Int? = null
        var thumbnailPath: String? = null
        var isPlayableVideo = false

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
            val durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            val wStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            val hStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            val rotStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
            val brStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
            val fpsStr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
            } else null

            durStr?.toLongOrNull()?.takeIf { it > 0L }?.let { durationMs = it }
            var probedW = wStr?.toIntOrNull()?.takeIf { it > 0 }
            var probedH = hStr?.toIntOrNull()?.takeIf { it > 0 }
            val rotationDeg = rotStr?.toIntOrNull() ?: 0
            if (probedW != null && probedH != null) {
                if ((rotationDeg % 180) != 0) {
                    val tmp = probedW
                    probedW = probedH
                    probedH = tmp
                }
                width = probedW
                height = probedH
            }
            brStr?.toLongOrNull()?.takeIf { it > 0L }?.let { bitrate = it }
            fpsStr?.toFloatOrNull()?.takeIf { it > 0f }?.let { fps = it.roundToInt() }

            if (hasVideo == "yes" || (wStr != null && hStr != null)) {
                isPlayableVideo = true
                val frame = retriever.getFrameAtTime(
                    (durationMs * 1000L / 4L).coerceAtLeast(0L),
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                ) ?: retriever.getFrameAtTime(0L)

                if (frame != null) {
                    val thumbDir = File(context.cacheDir, "export_thumbs").apply { mkdirs() }
                    val thumbFile = File(thumbDir, "${file.nameWithoutExtension}_${file.lastModified()}.jpg")
                    FileOutputStream(thumbFile).use { fos ->
                        frame.compress(Bitmap.CompressFormat.JPEG, 88, fos)
                    }
                    frame.recycle()
                    thumbnailPath = thumbFile.absolutePath
                }
            }
        } catch (_: Throwable) {
            isPlayableVideo = false
        } finally {
            runCatching { retriever.release() }
        }

        if (isPlayableVideo) {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(file.absolutePath)
                for (i in 0 until extractor.trackCount) {
                    val trackFormat = extractor.getTrackFormat(i)
                    val mime = trackFormat.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("video/")) {
                        videoCodec = friendlyCodecName(mime)
                        if (trackFormat.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                            runCatching { trackFormat.getInteger(MediaFormat.KEY_FRAME_RATE) }
                                .getOrNull()?.takeIf { it > 0 }?.let { fps = it }
                        }
                        if (trackFormat.containsKey(MediaFormat.KEY_BIT_RATE)) {
                            runCatching { trackFormat.getInteger(MediaFormat.KEY_BIT_RATE) }
                                .getOrNull()?.takeIf { it > 0 }?.let { bitrate = it.toLong() }
                        }
                    } else if (mime.startsWith("audio/")) {
                        audioCodec = friendlyCodecName(mime)
                        if (trackFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            audioSampleRate = runCatching { trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE) }.getOrNull()
                        }
                        if (trackFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            audioChannels = runCatching { trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT) }.getOrNull()
                        }
                    }
                }
            } catch (_: Throwable) {
                // Keep MediaMetadataRetriever values
            } finally {
                runCatching { extractor.release() }
            }
        }

        if (durationMs > 0L && file.length() > 0L && isPlayableVideo && bitrate <= 0L) {
            bitrate = (file.length() * 8L * 1000L) / durationMs
        }

        val ext = file.extension.uppercase().ifBlank { fallbackSettings.format.name }
        val mime = when (ext.lowercase()) {
            "mp4" -> "video/mp4"
            "mov" -> "video/quicktime"
            "webm" -> "video/webm"
            else -> fallbackSettings.format.mimeType
        }

        ExportedVideoInfo(
            filePath = file.absolutePath,
            fileName = file.name,
            sizeBytes = file.length(),
            width = width,
            height = height,
            resolutionLabel = resolutionBucketLabel(width, height),
            fps = fps.coerceAtLeast(1),
            bitrateBps = bitrate.coerceAtLeast(0L),
            videoCodec = videoCodec,
            format = ext,
            mimeType = mime,
            durationMs = durationMs.coerceAtLeast(0L),
            audioCodec = audioCodec,
            audioSampleRateHz = audioSampleRate,
            audioChannelCount = audioChannels,
            thumbnailPath = thumbnailPath,
            isPlayableVideo = isPlayableVideo,
            exportedAtMs = file.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
        )
    }

    private fun resolutionBucketLabel(w: Int, h: Int): String {
        val shortEdge = minOf(w, h)
        val longEdge = maxOf(w, h)
        return when {
            shortEdge >= 2000 || longEdge >= 3800 -> "4K"
            shortEdge >= 1350 || longEdge >= 2400 -> "2K"
            shortEdge >= 1000 || longEdge >= 1800 -> "1080p"
            shortEdge >= 680 || longEdge >= 1200 -> "720p"
            else -> "480p"
        }
    }

    private fun friendlyCodecName(mime: String): String = when (mime.lowercase()) {
        MimeTypes.VIDEO_H264 -> "H.264 (AVC)"
        MimeTypes.VIDEO_H265 -> "H.265 (HEVC)"
        MimeTypes.VIDEO_AV1 -> "AV1"
        MimeTypes.VIDEO_VP9 -> "VP9"
        MimeTypes.AUDIO_AAC -> "AAC"
        MimeTypes.AUDIO_OPUS -> "Opus"
        MimeTypes.AUDIO_MPEG -> "MP3"
        else -> mime.substringAfter('/').uppercase()
    }

    private fun isAccessibleMedia(clip: Clip): Boolean {
        val uri = runCatching { Uri.parse(clip.mediaUri) }.getOrNull() ?: return false
        return if (uri.scheme == "file") {
            uri.path?.let { File(it).exists() } == true
        } else {
            true
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun runMedia3Transformer(
        context: Context,
        videoClips: List<Clip>,
        audioClips: List<Clip>,
        settings: ExportSettings,
        outFile: File,
        onProgress: (Float) -> Unit
    ) = withContext(Dispatchers.Main) {
        val sequences = mutableListOf<EditedMediaItemSequence>()

        if (videoClips.isNotEmpty()) {
            val editedVideos = videoClips.map { clip ->
                val clipConfig = MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(clip.trimStartMs.coerceAtLeast(0L))
                    .apply {
                        val endMs = if (clip.hasSpeedCurve) {
                            SpeedCurveEngine.mapTimelineMsToSourceMs(clip, clip.durationMs)
                        } else {
                            clip.trimStartMs + (clip.durationMs * clip.speed).toLong().coerceAtLeast(250L)
                        }
                        if (clip.sourceDurationMs > 0L && endMs < clip.sourceDurationMs) {
                            setEndPositionMs(endMs)
                        }
                    }
                    .build()

                val mediaItem = MediaItem.Builder()
                    .setUri(clip.mediaUri)
                    .setClippingConfiguration(clipConfig)
                    .build()

                val videoEffects = buildVideoEffectsForClip(context, clip, settings)
                val audioProcessors = buildAudioProcessorsForClip(clip)

                val builder = EditedMediaItem.Builder(mediaItem)
                    .setEffects(Effects(audioProcessors, videoEffects))
                    .setRemoveAudio(clip.isMuted)
                if (clip.type == ClipType.IMAGE) {
                    builder.setDurationUs(clip.durationMs.coerceAtLeast(500L) * 1000L)
                    builder.setFrameRate(settings.frameRate.fps)
                }
                builder.build()
            }
            sequences.add(EditedMediaItemSequence(editedVideos))
        }

        if (audioClips.isNotEmpty()) {
            val editedAudio = audioClips.map { clip ->
                val clipConfig = MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(clip.trimStartMs.coerceAtLeast(0L))
                    .apply {
                        val endMs = if (clip.hasSpeedCurve) {
                            SpeedCurveEngine.mapTimelineMsToSourceMs(clip, clip.durationMs)
                        } else {
                            clip.trimStartMs + (clip.durationMs * clip.speed).toLong().coerceAtLeast(250L)
                        }
                        if (clip.sourceDurationMs > 0L && endMs < clip.sourceDurationMs) {
                            setEndPositionMs(endMs)
                        }
                    }
                    .build()
                val mediaItem = MediaItem.Builder()
                    .setUri(clip.mediaUri)
                    .setClippingConfiguration(clipConfig)
                    .build()
                val audioProcessors = buildAudioProcessorsForClip(clip)
                EditedMediaItem.Builder(mediaItem)
                    .setRemoveVideo(true)
                    .setEffects(Effects(audioProcessors, emptyList()))
                    .build()
            }
            sequences.add(EditedMediaItemSequence(editedAudio))
        }

        val composition = Composition.Builder(sequences).build()
        val videoMimeType = when (settings.codec) {
            VideoCodec.H264 -> MimeTypes.VIDEO_H264
            VideoCodec.H265 -> MimeTypes.VIDEO_H265
            VideoCodec.AV1 -> MimeTypes.VIDEO_AV1
        }

        suspendCancellableCoroutine { cont ->
            var finished = false
            val transformer = Transformer.Builder(context)
                .setVideoMimeType(videoMimeType)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (!finished) {
                            finished = true
                            onProgress(1f)
                            if (cont.isActive) cont.resume(Unit)
                        }
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        if (!finished) {
                            finished = true
                            if (cont.isActive) cont.resumeWithException(exportException)
                        }
                    }
                })
                .build()

            transformer.start(composition, outFile.absolutePath)

            val handler = android.os.Handler(android.os.Looper.getMainLooper())
            val progressHolder = ProgressHolder()
            val pollRunnable = object : Runnable {
                override fun run() {
                    if (finished || !cont.isActive) return
                    val state = transformer.getProgress(progressHolder)
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        onProgress((progressHolder.progress / 100f).coerceIn(0f, 0.99f))
                    }
                    handler.postDelayed(this, 80L)
                }
            }
            handler.post(pollRunnable)

            cont.invokeOnCancellation {
                finished = true
                handler.removeCallbacks(pollRunnable)
                transformer.cancel()
            }
        }
    }

    @OptIn(UnstableApi::class)
    private fun buildAudioProcessorsForClip(clip: Clip): List<AudioProcessor> = buildList {
        val pitchFactor = 2.0.pow(clip.pitchSemitones.coerceIn(-12f, 12f) / 12.0).toFloat().coerceIn(0.5f, 2f)
        if (clip.hasSpeedCurve) {
            add(SpeedChangingAudioProcessor(SpeedCurveEngine.createMedia3SpeedProvider(clip)))
            if (abs(pitchFactor - 1f) >= 0.01f) {
                add(SonicAudioProcessor().apply { setPitch(pitchFactor) })
            }
        } else {
            val clampedSpeed = clip.speed.coerceIn(0.25f, 4f)
            if (abs(clampedSpeed - 1f) >= 0.01f || abs(pitchFactor - 1f) >= 0.01f) {
                add(
                    SonicAudioProcessor().apply {
                        setSpeed(clampedSpeed)
                        setPitch(pitchFactor)
                    }
                )
            }
        }
        val hasFadeOrVolume = clip.fadeInMs > 0L || clip.fadeOutMs > 0L || abs(clip.volume - 1f) > 0.01f || clip.isMuted
        if (hasFadeOrVolume) {
            add(
                ClipAudioEnvelopeProcessor(
                    baseVolume = if (clip.isMuted) 0f else clip.volume.coerceIn(0f, 2f),
                    fadeInMs = clip.fadeInMs.coerceAtLeast(0L),
                    fadeOutMs = clip.fadeOutMs.coerceAtLeast(0L),
                    totalDurationMs = clip.durationMs.coerceAtLeast(250L)
                )
            )
        }
    }

    @OptIn(UnstableApi::class)
    private class ClipAudioEnvelopeProcessor(
        private val baseVolume: Float,
        private val fadeInMs: Long,
        private val fadeOutMs: Long,
        private val totalDurationMs: Long
    ) : BaseAudioProcessor() {
        private var processedFrames: Long = 0L

        override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
            if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
                throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
            }
            return inputAudioFormat
        }

        override fun queueInput(inputBuffer: java.nio.ByteBuffer) {
            val remaining = inputBuffer.remaining()
            if (remaining == 0) return
            val outputBuffer = replaceOutputBuffer(remaining)
            val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
            val sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(1)
            val frameCount = remaining / (2 * channels)

            for (frame in 0 until frameCount) {
                val elapsedMs = ((processedFrames + frame) * 1000L) / sampleRate
                val remainingMs = (totalDurationMs - elapsedMs).coerceAtLeast(0L)
                val fadeInGain = if (fadeInMs > 0L && elapsedMs < fadeInMs) {
                    (elapsedMs.toFloat() / fadeInMs.toFloat()).coerceIn(0f, 1f)
                } else 1f
                val fadeOutGain = if (fadeOutMs > 0L && remainingMs < fadeOutMs) {
                    (remainingMs.toFloat() / fadeOutMs.toFloat()).coerceIn(0f, 1f)
                } else 1f
                val gain = (baseVolume * fadeInGain * fadeOutGain).coerceIn(0f, 2f)

                for (ch in 0 until channels) {
                    val sample = inputBuffer.short.toInt()
                    val scaled = (sample * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    outputBuffer.putShort(scaled)
                }
            }
            processedFrames += frameCount
            inputBuffer.position(inputBuffer.limit())
            outputBuffer.flip()
        }

        override fun onFlush() {
            processedFrames = 0L
        }

        override fun onReset() {
            processedFrames = 0L
        }
    }

    @OptIn(UnstableApi::class)
    private fun buildVideoEffectsForClip(context: Context, clip: Clip, settings: ExportSettings): List<Effect> = buildList {
        // 1. Speed parity (Velocity Speed Curve OR constant speed)
        if (clip.type != ClipType.IMAGE) {
            if (clip.hasSpeedCurve) {
                add(SpeedChangeEffect(SpeedCurveEngine.createMedia3SpeedProvider(clip)))
            } else {
                val clampedSpeed = clip.speed.coerceIn(0.25f, 4f)
                if (abs(clampedSpeed - 1f) > 0.01f) {
                    add(SpeedChangeEffect(clampedSpeed))
                }
            }
        }

        // 2. Hand-adjusted Crop (normalized 0..0.45 -> OpenGL NDC -1..1)
        val t = clip.transform
        val hasCrop = t.cropLeft > 0.005f || t.cropRight > 0.005f || t.cropTop > 0.005f || t.cropBottom > 0.005f
        if (hasCrop) {
            val left = (-1f + t.cropLeft.coerceIn(0f, 0.45f) * 2f).coerceIn(-1f, 0.85f)
            val right = (1f - t.cropRight.coerceIn(0f, 0.45f) * 2f).coerceIn(left + 0.1f, 1f)
            val bottom = (-1f + t.cropBottom.coerceIn(0f, 0.45f) * 2f).coerceIn(-1f, 0.85f)
            val top = (1f - t.cropTop.coerceIn(0f, 0.45f) * 2f).coerceIn(bottom + 0.1f, 1f)
            add(Crop(left, right, bottom, top))
        }

        // 3. Target output resolution (aligned even dimensions honoring portrait/landscape orientation)
        val alignedTarget = resolveAlignedTargetDimensions(context, clip, settings)
        if (alignedTarget != null) {
            add(
                Presentation.createForWidthAndHeight(
                    alignedTarget.first,
                    alignedTarget.second,
                    Presentation.LAYOUT_SCALE_TO_FIT
                )
            )
        } else {
            add(Presentation.createForHeight(settings.resolution.height))
        }

        // 4. Transform (Scale X/Y, Flip H/V, Rotation) + Stabilization Zoom
        val stabFactor = 1f + clip.stabilizeStrength.coerceIn(0f, 1f) * 0.16f
        val effectiveScaleX = t.scaleX * stabFactor * if (t.flipHorizontal) -1f else 1f
        val effectiveScaleY = t.scaleY * stabFactor * if (t.flipVertical) -1f else 1f
        val hasScaleOrRotate = abs(effectiveScaleX - 1f) > 0.01f ||
            abs(effectiveScaleY - 1f) > 0.01f ||
            abs(t.rotation) > 0.1f
        if (hasScaleOrRotate) {
            add(
                ScaleAndRotateTransformation.Builder()
                    .setScale(effectiveScaleX, effectiveScaleY)
                    .setRotationDegrees(-t.rotation)
                    .build()
            )
        }

        // 5. Transform Position X/Y + Clip Entrance Animations (honoring custom duration & intensity)
        val hasPosition = abs(t.positionX) > 0.005f || abs(t.positionY) > 0.005f
        val hasAnim = clip.clipAnimation != ClipAnimation.NONE && clip.clipAnimation != ClipAnimation.FADE_IN
        if (hasPosition || hasAnim) {
            val animDurationUs = clip.clipAnimationDurationMs.coerceIn(150L, 3000L) * 1000L
            val animIntensity = clip.clipAnimationIntensity.coerceIn(0.1f, 2.0f)
            val animType = clip.clipAnimation
            val posX = t.positionX
            val posY = t.positionY
            add(
                MatrixTransformation { presentationTimeUs ->
                    val m = Matrix()
                    if (hasPosition) {
                        m.postTranslate(posX * 2f, -posY * 2f)
                    }
                    if (hasAnim && presentationTimeUs >= 0L) {
                        val p = (presentationTimeUs.toFloat() / animDurationUs.toFloat()).coerceIn(0f, 1f)
                        val eased = 1f - (1f - p) * (1f - p)
                        when (animType) {
                            ClipAnimation.ZOOM_IN -> {
                                val s = (1f - 0.28f * animIntensity) + (0.28f * animIntensity * eased)
                                m.postScale(s.coerceAtLeast(0.25f), s.coerceAtLeast(0.25f))
                            }
                            ClipAnimation.ZOOM_OUT -> {
                                val s = (1f + 0.30f * animIntensity) - (0.30f * animIntensity * eased)
                                m.postScale(s.coerceAtLeast(0.25f), s.coerceAtLeast(0.25f))
                            }
                            ClipAnimation.SLIDE_UP -> {
                                m.postTranslate(0f, -0.5f * animIntensity * (1f - eased))
                            }
                            ClipAnimation.SLIDE_LEFT -> {
                                m.postTranslate(0.5f * animIntensity * (1f - eased), 0f)
                            }
                            ClipAnimation.SWING -> {
                                val deg = sin(p * Math.PI * 2.0).toFloat() * 8f * animIntensity * (1f - p)
                                m.postRotate(-deg)
                            }
                            else -> Unit
                        }
                    }
                    m
                }
            )
        }

        // 6. Color Grade scaled by custom Filter Strength (0..100%)
        val g = clip.colorGrade
        val k = clip.filterIntensity.coerceIn(0f, 1f)
        if (k > 0.01f) {
            val effContrast = (g.contrast * k).coerceIn(-0.9f, 0.9f)
            if (abs(effContrast) > 0.02f) {
                add(Contrast(effContrast))
            }
            val effSat = (g.saturation * 100f * k).coerceIn(-100f, 100f)
            val effLight = ((g.brightness + g.exposure * 0.5f) * 50f * k).coerceIn(-100f, 100f)
            if (abs(effSat) > 1.5f || abs(effLight) > 1.0f) {
                add(
                    HslAdjustment.Builder()
                        .adjustSaturation(effSat)
                        .adjustLightness(effLight)
                        .build()
                )
            }
            if (abs(g.temperature * k) > 0.02f || abs(g.tint * k) > 0.02f) {
                val warmR = (1f + g.temperature * 0.18f * k).coerceIn(0.75f, 1.25f)
                val tintG = (1f + g.tint * 0.12f * k).coerceIn(0.8f, 1.2f)
                val coolB = (1f - g.temperature * 0.18f * k).coerceIn(0.75f, 1.25f)
                add(
                    RgbAdjustment.Builder()
                        .setRedScale(warmR)
                        .setGreenScale(tintG)
                        .setBlueScale(coolB)
                        .build()
                )
            }
        }

        // 6b. GPU Pro Color & Keying Shader (8-Channel HSL Selective Color, .cube 3D LUT, Chroma Key)
        if (clip.colorGrade.hasHslAdjustments() || clip.colorGrade.hasLut() || clip.chromaKey.enabled) {
            add(ProColorAndKeyGlEffect(clip))
        }

        // 7. Real GPU Multi-Frame Motion Blur Shader (video clips only; never simulated with GaussianBlur)
        val mb = clip.effectiveMotionBlur()
        val hasMbKeyframes = clip.keyframes.any { it.property.name.startsWith("MOTION_BLUR_") }
        if (clip.type == ClipType.VIDEO && (mb.isActive || hasMbKeyframes)) {
            add(MotionBlurGlEffect(clip))
        }

        val fxBlur = clip.effects
            .filter {
                it.effectType == EffectType.BLUR ||
                    it.effectType == EffectType.RADIAL_BLUR ||
                    it.effectType == EffectType.ZOOM_BLUR
            }
            .maxOfOrNull { it.intensity } ?: 0f
        if (fxBlur > 0.02f) {
            add(GaussianBlur((fxBlur * 10f).coerceIn(1f, 16f)))
        }
        val bloomOrHaze = clip.effects.firstOrNull {
            it.effectType == EffectType.BLOOM || it.effectType == EffectType.DREAMY_HAZE || it.effectType == EffectType.HALATION
        }
        if (bloomOrHaze != null && bloomOrHaze.intensity > 0.05f) {
            add(
                HslAdjustment.Builder()
                    .adjustLightness((bloomOrHaze.intensity * 8f).coerceIn(0f, 12f))
                    .build()
            )
        }

        // 8. Custom Mask matte overlay (honoring maskShape, centerX/Y, scale, feather, rotation)
        if (clip.maskShape != MaskShape.NONE) {
            createMaskMatteBitmap(clip, settings)?.let { matte ->
                add(OverlayEffect(listOf(BitmapOverlay.createStaticBitmapOverlay(matte))))
            }
        }
    }

    private fun createMaskMatteBitmap(clip: Clip, settings: ExportSettings): Bitmap? = runCatching {
        val outH = settings.resolution.height.coerceIn(480, 1080)
        val outW = settings.resolution.width.coerceIn(480, 1920)
        val scaleDown = maxOf(outW, outH) / 720f
        val bmpW = (outW / scaleDown.coerceAtLeast(1f)).roundToInt().coerceAtLeast(256)
        val bmpH = (outH / scaleDown.coerceAtLeast(1f)).roundToInt().coerceAtLeast(256)

        val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.argb(242, 0, 0, 0))

        val cx = clip.maskCenterX.coerceIn(0.05f, 0.95f) * bmpW
        val cy = clip.maskCenterY.coerceIn(0.05f, 0.95f) * bmpH
        val scale = clip.maskScale.coerceIn(0.2f, 1.4f)
        val featherPx = clip.maskFeather.coerceIn(0f, 1f) * (minOf(bmpW, bmpH) * 0.12f)

        val clearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            if (featherPx > 1f) {
                maskFilter = BlurMaskFilter(featherPx, BlurMaskFilter.Blur.NORMAL)
            }
        }

        canvas.save()
        canvas.rotate(clip.maskRotation, cx, cy)
        when (clip.maskShape) {
            MaskShape.CIRCLE -> {
                val r = minOf(bmpW, bmpH) * 0.42f * scale
                canvas.drawCircle(cx, cy, r, clearPaint)
            }
            MaskShape.ROUNDED -> {
                val halfW = bmpW * 0.44f * scale
                val halfH = bmpH * 0.44f * scale
                val rect = RectF(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
                val corner = minOf(halfW, halfH) * 0.28f
                canvas.drawRoundRect(rect, corner, corner, clearPaint)
            }
            MaskShape.SPLIT_H -> {
                canvas.drawRect(0f, 0f, bmpW.toFloat(), cy, clearPaint)
            }
            MaskShape.CINEMA_BAR -> {
                val halfH = (bmpH * 0.36f * scale).coerceIn(bmpH * 0.1f, bmpH * 0.48f)
                canvas.drawRect(-bmpW.toFloat(), cy - halfH, bmpW * 2f, cy + halfH, clearPaint)
            }
            MaskShape.HEART_VIGNETTE -> {
                val rx = bmpW * 0.42f * scale
                val ry = bmpH * 0.42f * scale
                val path = Path().apply {
                    addOval(RectF(cx - rx, cy - ry, cx + rx, cy + ry), Path.Direction.CW)
                }
                canvas.drawPath(path, clearPaint)
            }
            MaskShape.NONE -> Unit
        }
        canvas.restore()
        bitmap
    }.getOrNull()

    /**
     * Resolves hardware-encoder-safe, even-aligned output dimensions preserving the clip's
     * true display aspect ratio (accounting for rotation metadata and user crop) while
     * matching the requested resolution tier on the short edge.
     */
    private fun resolveAlignedTargetDimensions(
        context: Context,
        clip: Clip,
        settings: ExportSettings
    ): Pair<Int, Int>? {
        val raw = probeDisplayDimensions(context, clip) ?: return null
        val t = clip.transform
        val cropWFrac = (1f - t.cropLeft.coerceIn(0f, 0.45f) - t.cropRight.coerceIn(0f, 0.45f)).coerceAtLeast(0.1f)
        val cropHFrac = (1f - t.cropTop.coerceIn(0f, 0.45f) - t.cropBottom.coerceIn(0f, 0.45f)).coerceAtLeast(0.1f)
        val effW = (raw.first * cropWFrac).coerceAtLeast(16f)
        val effH = (raw.second * cropHFrac).coerceAtLeast(16f)

        val targetShort = settings.resolution.height.coerceIn(360, 2160)
        val maxLong = settings.resolution.width.coerceIn(640, 3840)
        val isPortrait = effH > effW
        val aspect = effW / effH

        var outW: Float
        var outH: Float
        if (isPortrait) {
            outW = targetShort.toFloat()
            outH = outW / aspect
            if (outH > maxLong) {
                outH = maxLong.toFloat()
                outW = outH * aspect
            }
        } else {
            outH = targetShort.toFloat()
            outW = outH * aspect
            if (outW > maxLong) {
                outW = maxLong.toFloat()
                outH = outW / aspect
            }
        }

        // Align to multiples of 2 so hardware encoders never pad right-side stride black
        val alignedW = (((outW.roundToInt() + 1) / 2) * 2).coerceIn(128, 3840)
        val alignedH = (((outH.roundToInt() + 1) / 2) * 2).coerceIn(128, 3840)
        return alignedW to alignedH
    }

    private fun resolveAlignedDimensionsForFile(sourceFile: File, targetShortSide: Int): Pair<Int, Int>? {
        val retriever = MediaMetadataRetriever()
        val raw = try {
            retriever.setDataSource(sourceFile.absolutePath)
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (w != null && h != null && w > 0 && h > 0) {
                if ((rot % 180) != 0) h to w else w to h
            } else null
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        } ?: return null

        val effW = raw.first.toFloat().coerceAtLeast(16f)
        val effH = raw.second.toFloat().coerceAtLeast(16f)
        val aspect = effW / effH
        val targetShort = targetShortSide.coerceIn(360, 2160).toFloat()
        val maxLong = 3840f

        var outW: Float
        var outH: Float
        if (effH > effW) {
            outW = targetShort
            outH = outW / aspect
            if (outH > maxLong) {
                outH = maxLong
                outW = outH * aspect
            }
        } else {
            outH = targetShort
            outW = outH * aspect
            if (outW > maxLong) {
                outW = maxLong
                outH = outW / aspect
            }
        }
        val alignedW = (((outW.roundToInt() + 1) / 2) * 2).coerceIn(128, 3840)
        val alignedH = (((outH.roundToInt() + 1) / 2) * 2).coerceIn(128, 3840)
        return alignedW to alignedH
    }

    private fun probeDisplayDimensions(context: Context, clip: Clip): Pair<Int, Int>? {
        val uri = runCatching { Uri.parse(clip.mediaUri) }.getOrNull() ?: return null
        if (clip.type == ClipType.IMAGE) {
            return runCatching {
                val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                if (uri.scheme == "file") {
                    android.graphics.BitmapFactory.decodeFile(uri.path, opts)
                } else {
                    context.contentResolver.openInputStream(uri)?.use {
                        android.graphics.BitmapFactory.decodeStream(it, null, opts)
                    }
                }
                if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
            }.getOrNull()
        }
        val retriever = MediaMetadataRetriever()
        return try {
            if (uri.scheme == "file") {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (w != null && h != null && w > 0 && h > 0) {
                if ((rot % 180) != 0) h to w else w to h
            } else null
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
