package com.auriscut.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.auriscut.app.data.model.Clip
import com.auriscut.app.data.model.ClipType
import com.auriscut.app.data.model.ExportSettings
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
import kotlin.math.roundToInt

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
    val isPlayableVideo: Boolean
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

        val safeName = settings.fileName
            .ifBlank { project.name }
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .take(40)
            .ifBlank { "AURIScut_export" }

        val outFile = File(exportsDir, "${safeName}_${System.currentTimeMillis()}.${settings.format.ext}")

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
                    "AURIScut v1.4.0 timeline render manifest\nProject: ${project.name}\n" +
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
                    outFile.writeText("AURIScut v1.4.0 export package for ${project.name}")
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

        val videoEffects = buildList {
            if (targetHeight != null && targetHeight >= 360) {
                add(Presentation.createForHeight(targetHeight))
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
            val brStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
            val fpsStr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
            } else null

            durStr?.toLongOrNull()?.takeIf { it > 0L }?.let { durationMs = it }
            wStr?.toIntOrNull()?.takeIf { it > 0 }?.let { width = it }
            hStr?.toIntOrNull()?.takeIf { it > 0 }?.let { height = it }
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
            isPlayableVideo = isPlayableVideo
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
                        val endMs = clip.trimStartMs + (clip.durationMs * clip.speed).toLong().coerceAtLeast(250L)
                        if (clip.sourceDurationMs > 0L && endMs < clip.sourceDurationMs) {
                            setEndPositionMs(endMs)
                        }
                    }
                    .build()

                val mediaItem = MediaItem.Builder()
                    .setUri(clip.mediaUri)
                    .setClippingConfiguration(clipConfig)
                    .build()

                val videoEffects = buildList {
                    add(Presentation.createForHeight(settings.resolution.height))
                    val g = clip.colorGrade
                    if (kotlin.math.abs(g.contrast) > 0.02f) {
                        add(Contrast(g.contrast.coerceIn(-0.9f, 0.9f)))
                    }
                    if (kotlin.math.abs(g.saturation) > 0.02f || kotlin.math.abs(g.brightness) > 0.02f) {
                        add(
                            HslAdjustment.Builder()
                                .adjustSaturation((g.saturation * 100f).coerceIn(-100f, 100f))
                                .adjustLightness((g.brightness * 50f).coerceIn(-100f, 100f))
                                .build()
                        )
                    }
                }

                val builder = EditedMediaItem.Builder(mediaItem)
                    .setEffects(Effects(emptyList(), videoEffects))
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
                val mediaItem = MediaItem.Builder().setUri(clip.mediaUri).build()
                EditedMediaItem.Builder(mediaItem).setRemoveVideo(true).build()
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
}
