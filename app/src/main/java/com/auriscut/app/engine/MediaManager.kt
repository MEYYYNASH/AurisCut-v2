package com.auriscut.app.engine

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

data class ProbedMedia(
    val localUri: String,
    val displayName: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val hasVideo: Boolean,
    val hasAudio: Boolean,
    val waveform: List<Float> = emptyList(),
    val thumbnailPath: String? = null
)

object MediaManager {

    suspend fun importAndProbeMedia(
        context: Context,
        sourceUri: Uri,
        projectId: String,
        isImage: Boolean = false,
        isAudio: Boolean = false
    ): ProbedMedia = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.takePersistableUriPermission(
                sourceUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Exception) {
            // Not all pickers grant persistable permissions; we copy to app cache below
        }

        val displayName = queryDisplayName(context, sourceUri)
        val rawNameExt = displayName.substringAfterLast('.', "").lowercase()
        val mimeExt = context.contentResolver.getType(sourceUri)?.let { mime ->
            MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.lowercase()
        }
        val fallbackExt = if (isImage) "jpg" else if (isAudio) "mp3" else "mp4"
        val ext = when {
            rawNameExt.matches(Regex("[a-z0-9]{2,5}")) -> rawNameExt
            !mimeExt.isNullOrBlank() && mimeExt.matches(Regex("[a-z0-9]{2,5}")) -> mimeExt
            else -> fallbackExt
        }
        val mediaDir = File(context.filesDir, "media/$projectId").apply { mkdirs() }
        val localFile = File(mediaDir, "${UUID.randomUUID()}.$ext")

        val copiedBytes = context.contentResolver.openInputStream(sourceUri)?.use { input ->
            FileOutputStream(localFile).use { output ->
                input.copyTo(output)
            }
        } ?: 0L
        if (copiedBytes <= 0L || !localFile.exists() || localFile.length() <= 0L) {
            throw IllegalStateException("Could not read selected media file")
        }

        val localUri = Uri.fromFile(localFile).toString()

        if (isImage) {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(localFile.absolutePath, opts)
            return@withContext ProbedMedia(
                localUri = localUri,
                displayName = displayName,
                durationMs = 4000L, // default 4s for still images
                width = opts.outWidth.coerceAtLeast(1080),
                height = opts.outHeight.coerceAtLeast(1920),
                hasVideo = true,
                hasAudio = false,
                thumbnailPath = localFile.absolutePath
            )
        }

        val retriever = MediaMetadataRetriever()
        var durationMs = 5000L
        var width = 1080
        var height = 1920
        var hasVideo = !isAudio
        var hasAudio = true
        var thumbPath: String? = null

        try {
            retriever.setDataSource(localFile.absolutePath)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(500L) ?: 5000L
            var probedWidth = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 1080
            var probedHeight = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 1920
            val rotationDeg = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            if ((rotationDeg % 180) != 0) {
                val tmp = probedWidth
                probedWidth = probedHeight
                probedHeight = tmp
            }
            width = probedWidth
            height = probedHeight
            hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
            hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"

            if (hasVideo && !isAudio) {
                val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (frame != null) {
                    val thumbFile = File(mediaDir, "thumb_${localFile.nameWithoutExtension}.jpg")
                    FileOutputStream(thumbFile).use { out ->
                        frame.compress(Bitmap.CompressFormat.JPEG, 75, out)
                    }
                    frame.recycle()
                    thumbPath = thumbFile.absolutePath
                }
            }
        } catch (_: Exception) {
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }

        val waveform = if (hasAudio || isAudio) {
            extractWaveformPeaks(localFile.absolutePath, 64)
        } else emptyList()

        ProbedMedia(
            localUri = localUri,
            displayName = displayName,
            durationMs = durationMs,
            width = width,
            height = height,
            hasVideo = hasVideo && !isAudio,
            hasAudio = hasAudio || isAudio,
            waveform = waveform,
            thumbnailPath = thumbPath
        )
    }

    suspend fun extractFreezeFrame(
        context: Context,
        mediaUri: String,
        localTimeMs: Long,
        projectId: String
    ): String? = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            val uri = Uri.parse(mediaUri)
            if (uri.scheme == "file") {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }
            val bitmap = retriever.getFrameAtTime(
                localTimeMs.coerceAtLeast(0L) * 1000L,
                MediaMetadataRetriever.OPTION_CLOSEST
            ) ?: return@withContext null

            val mediaDir = File(context.filesDir, "media/$projectId").apply { mkdirs() }
            val outFile = File(mediaDir, "freeze_${UUID.randomUUID()}.jpg")
            FileOutputStream(outFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            bitmap.recycle()
            Uri.fromFile(outFile).toString()
        } catch (_: Exception) {
            null
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }

    /**
     * Extracts normalized audio peak bars (0f..1f) using MediaExtractor + MediaCodec.
     */
    fun extractWaveformPeaks(filePath: String, bucketCount: Int = 64): List<Float> {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(filePath)
            var audioTrackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val trackFormat = extractor.getTrackFormat(i)
                val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    format = trackFormat
                    break
                }
            }
            if (audioTrackIndex == -1 || format == null) return emptyList()

            extractor.selectTrack(audioTrackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return emptyList()
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(1L)
            } else 10_000_000L

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val peaks = FloatArray(bucketCount)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var samplesDecoded = 0

            // Sample periodically so extraction finishes fast even for long clips
            val stepUs = max(1L, durationUs / bucketCount)
            var currentTargetUs = 0L

            while (!outputDone && samplesDecoded < bucketCount * 4) {
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(5000)
                    if (inIndex >= 0) {
                        val buffer = codec.getInputBuffer(inIndex)
                        if (buffer != null) {
                            val sampleSize = extractor.readSampleData(buffer, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                val pts = extractor.sampleTime
                                codec.queueInputBuffer(inIndex, 0, sampleSize, pts, 0)
                                currentTargetUs += stepUs
                                if (currentTargetUs < durationUs) {
                                    extractor.seekTo(currentTargetUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                                } else {
                                    extractor.advance()
                                }
                            }
                        }
                    }
                }

                val outIndex = codec.dequeueOutputBuffer(info, 5000)
                if (outIndex >= 0) {
                    val outBuffer = codec.getOutputBuffer(outIndex)
                    if (outBuffer != null && info.size > 0) {
                        outBuffer.position(info.offset)
                        outBuffer.limit(info.offset + info.size)
                        val shortBuffer = outBuffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        var maxAmp = 0
                        while (shortBuffer.hasRemaining()) {
                            val v = abs(shortBuffer.get().toInt())
                            if (v > maxAmp) maxAmp = v
                        }
                        val bucket = ((info.presentationTimeUs.toDouble() / durationUs.toDouble()) * bucketCount)
                            .toInt().coerceIn(0, bucketCount - 1)
                        val norm = (maxAmp / 32768f).coerceIn(0.05f, 1f)
                        if (norm > peaks[bucket]) peaks[bucket] = norm
                        samplesDecoded++
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                } else if (outIndex == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone) {
                    break
                }
            }

            // Fill empty buckets smoothly
            return peaks.map { if (it <= 0f) 0.15f else it }
        } catch (_: Exception) {
            return List(bucketCount) { i -> 0.25f + 0.5f * abs(sin(i * 0.45f)).toFloat() }
        } finally {
            try { codec?.stop() } catch (_: Exception) {}
            try { codec?.release() } catch (_: Exception) {}
            try { extractor.release() } catch (_: Exception) {}
        }
    }

    /**
     * Generates a real playable WAV sound effect into app storage so built-in SFX work offline.
     */
    suspend fun generateBuiltInSfx(context: Context, sfxName: String): ProbedMedia = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "sfx").apply { mkdirs() }
        val file = File(dir, "sfx_${sfxName.lowercase().replace(" ", "_")}.wav")
        if (!file.exists()) {
            val sampleRate = 44100
            val durationSec = when (sfxName) {
                "Whoosh" -> 0.8
                "Riser" -> 1.5
                "Chime" -> 1.0
                else -> 0.35
            }
            val numSamples = (sampleRate * durationSec).toInt()
            val pcm = ShortArray(numSamples)
            for (i in 0 until numSamples) {
                val t = i.toDouble() / sampleRate
                val env = when (sfxName) {
                    "Riser" -> (t / durationSec).coerceIn(0.0, 1.0)
                    "Whoosh" -> sin(PI * (t / durationSec))
                    else -> (1.0 - (t / durationSec)).coerceIn(0.0, 1.0)
                }
                val freq = when (sfxName) {
                    "Pop" -> 320.0 + 480.0 * (1.0 - t / durationSec)
                    "Chime" -> 880.0
                    "Riser" -> 180.0 + 900.0 * (t / durationSec)
                    "Whoosh" -> 160.0 + 240.0 * sin(PI * t / durationSec)
                    else -> 660.0
                }
                val sample = if (sfxName == "Whoosh") {
                    (sin(2.0 * PI * freq * t) * 0.35 + ((Math.random() * 2 - 1) * 0.45)) * env
                } else {
                    sin(2.0 * PI * freq * t) * 0.7 * env
                }
                pcm[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(-32768, 32767).toShort()
            }
            writeWav(file, pcm, sampleRate)
        }
        val durationMs = when (sfxName) {
            "Whoosh" -> 800L
            "Riser" -> 1500L
            "Chime" -> 1000L
            else -> 350L
        }
        ProbedMedia(
            localUri = Uri.fromFile(file).toString(),
            displayName = "$sfxName.wav",
            durationMs = durationMs,
            width = 0,
            height = 0,
            hasVideo = false,
            hasAudio = true,
            waveform = List(32) { i -> 0.3f + 0.6f * abs(sin(i * 0.4)).toFloat() }
        )
    }

    private fun writeWav(outFile: File, pcm: ShortArray, sampleRate: Int) {
        val byteData = ByteArrayOutputStream()
        val dataSize = pcm.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + dataSize)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16) // PCM chunk size
            putShort(1) // PCM format
            putShort(1) // mono
            putInt(sampleRate)
            putInt(sampleRate * 2)
            putShort(2) // block align
            putShort(16) // bits per sample
            put("data".toByteArray())
            putInt(dataSize)
        }
        byteData.write(header.array())
        val sampleBuf = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        pcm.forEach { sampleBuf.putShort(it) }
        byteData.write(sampleBuf.array())
        FileOutputStream(outFile).use { it.write(byteData.toByteArray()) }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String {
        if (uri.scheme == "file") return uri.lastPathSegment ?: "media"
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return cursor.getString(idx) ?: "media"
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "media_${System.currentTimeMillis()}"
    }
}
