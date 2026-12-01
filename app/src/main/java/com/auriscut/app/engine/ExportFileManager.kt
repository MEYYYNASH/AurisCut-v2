package com.auriscut.app.engine

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale

object ExportFileManager {

    private const val FREE_SPACE_BUFFER_BYTES = 10L * 1024L * 1024L // 10 MB headroom
    private const val BUFFER_SIZE = 64 * 1024

    /**
     * Saves the exported video into Movies/AURIScut using MediaStore (API 29+, zero permission)
     * or public Movies directory + MediaScannerConnection (API 26–28).
     */
    suspend fun saveToDeviceGallery(
        context: Context,
        sourceFile: File,
        displayName: String,
        mimeType: String,
        onProgress: (Float) -> Unit
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            if (!sourceFile.exists() || sourceFile.length() <= 0L) {
                throw IllegalStateException("Exported file no longer exists.")
            }

            val requiredBytes = sourceFile.length() + FREE_SPACE_BUFFER_BYTES
            val targetDirForStat = Environment.getExternalStorageDirectory()
            if (targetDirForStat != null && targetDirForStat.exists()) {
                val stat = StatFs(targetDirForStat.absolutePath)
                if (stat.availableBytes < requiredBytes) {
                    throw IllegalStateException("Not enough storage space to save this video.")
                }
            }

            val totalBytes = sourceFile.length().coerceAtLeast(1L)
            val safeDisplayName = sanitizeFileName(displayName, sourceFile.extension.ifBlank { "mp4" })

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, safeDisplayName)
                    put(MediaStore.Video.Media.MIME_TYPE, mimeType)
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/AURIScut")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val itemUri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Could not create MediaStore video entry.")

                try {
                    resolver.openOutputStream(itemUri)?.use { out ->
                        FileInputStream(sourceFile).use { input ->
                            val buf = ByteArray(BUFFER_SIZE)
                            var copied = 0L
                            var read: Int
                            while (input.read(buf).also { read = it } != -1) {
                                out.write(buf, 0, read)
                                copied += read
                                onProgress((copied.toFloat() / totalBytes).coerceIn(0.05f, 0.98f))
                            }
                            out.flush()
                        }
                    } ?: throw IllegalStateException("Could not open device output stream.")

                    val doneValues = ContentValues().apply {
                        put(MediaStore.Video.Media.IS_PENDING, 0)
                    }
                    resolver.update(itemUri, doneValues, null, null)
                    onProgress(1f)
                    itemUri
                } catch (e: Throwable) {
                    runCatching { resolver.delete(itemUri, null, null) }
                    throw e
                }
            } else {
                @Suppress("DEPRECATION")
                val moviesDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                    "AURIScut"
                ).apply { mkdirs() }
                val destFile = uniqueTargetFile(moviesDir, safeDisplayName)
                FileInputStream(sourceFile).use { input ->
                    FileOutputStream(destFile).use { out ->
                        val buf = ByteArray(BUFFER_SIZE)
                        var copied = 0L
                        var read: Int
                        while (input.read(buf).also { read = it } != -1) {
                            out.write(buf, 0, read)
                            copied += read
                            onProgress((copied.toFloat() / totalBytes).coerceIn(0.05f, 0.98f))
                        }
                        out.flush()
                    }
                }
                MediaScannerConnection.scanFile(context, arrayOf(destFile.absolutePath), arrayOf(mimeType), null)
                onProgress(1f)
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", destFile)
            }
        }
    }

    /**
     * Streams the exported file into a user-chosen Storage Access Framework (SAF) destination URI.
     */
    suspend fun saveToCustomUri(
        context: Context,
        sourceFile: File,
        destUri: Uri,
        onProgress: (Float) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (!sourceFile.exists() || sourceFile.length() <= 0L) {
                throw IllegalStateException("Exported file no longer exists.")
            }
            val totalBytes = sourceFile.length().coerceAtLeast(1L)
            context.contentResolver.openOutputStream(destUri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    val buf = ByteArray(BUFFER_SIZE)
                    var copied = 0L
                    var read: Int
                    while (input.read(buf).also { read = it } != -1) {
                        out.write(buf, 0, read)
                        copied += read
                        onProgress((copied.toFloat() / totalBytes).coerceIn(0.05f, 0.98f))
                    }
                    out.flush()
                }
            } ?: throw IllegalStateException("Could not write to chosen folder.")
            onProgress(1f)
        }
    }

    /**
     * Shares the actual exported video file using FileProvider/MediaStore URI and native Android share sheet.
     * When [targetPackages] is provided (Quick Share), tries matching an installed app first and falls back to the share sheet.
     */
    fun shareVideo(
        context: Context,
        file: File,
        savedUri: Uri?,
        mimeType: String,
        targetPackages: List<String> = emptyList(),
        chooserTitle: String = "Share Video"
    ): Result<String?> = runCatching {
        val shareUri = resolveShareableUri(context, file, savedUri)
        val baseIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, shareUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is android.app.Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        if (targetPackages.isNotEmpty()) {
            val pm = context.packageManager
            for (pkg in targetPackages) {
                val targeted = Intent(baseIntent).setPackage(pkg)
                if (targeted.resolveActivity(pm) != null) {
                    context.startActivity(targeted)
                    return@runCatching null
                }
            }
            val chooser = Intent.createChooser(baseIntent, chooserTitle).apply {
                if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            return@runCatching "App not installed — opened share sheet"
        } else {
            val chooser = Intent.createChooser(baseIntent, chooserTitle).apply {
                if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            null
        }
    }

    /**
     * Opens the video in an external Gallery/Video player app.
     * Returns false if no external player is installed so the caller can open the built-in preview player.
     */
    fun openVideoExternally(
        context: Context,
        file: File,
        savedUri: Uri?,
        mimeType: String
    ): Boolean {
        return try {
            val uri = resolveShareableUri(context, file, savedUri)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (context !is android.app.Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                true
            } else {
                false
            }
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Renames the exported video on disk while preserving the file extension and updates the saved MediaStore entry if present.
     */
    suspend fun renameExportedVideo(
        context: Context,
        file: File,
        savedUri: Uri?,
        newBaseName: String
    ): Result<Pair<File, Uri?>> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = newBaseName.trim()
            if (trimmed.isEmpty()) throw IllegalArgumentException("Filename cannot be empty.")
            if (trimmed.any { it in charArrayOf('/', '\\', ':', '*', '?', '"', '<', '>', '|') }) {
                throw IllegalArgumentException("Filename contains invalid characters.")
            }

            val ext = file.extension.ifBlank { "mp4" }
            val cleanBase = trimmed.removeSuffix(".$ext").trim()
            if (cleanBase.isEmpty()) throw IllegalArgumentException("Enter a valid name before .$ext.")
            val finalName = "$cleanBase.$ext"

            val parent = file.parentFile ?: throw IllegalStateException("Missing parent directory.")
            val targetFile = File(parent, finalName)
            if (targetFile.absolutePath != file.absolutePath && targetFile.exists()) {
                throw IllegalStateException("A file named $finalName already exists.")
            }

            val renamedFile = if (targetFile.absolutePath == file.absolutePath) {
                file
            } else {
                if (!file.renameTo(targetFile)) {
                    throw IllegalStateException("Could not rename exported file.")
                }
                targetFile
            }

            if (savedUri != null && savedUri.scheme == "content" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                runCatching {
                    val values = ContentValues().apply {
                        put(MediaStore.Video.Media.DISPLAY_NAME, finalName)
                    }
                    context.contentResolver.update(savedUri, values, null, null)
                }
            }
            renamedFile to savedUri
        }
    }

    /**
     * Deletes ONLY the exported video output (and its MediaStore copy if saved).
     * Never deletes project files or original imported source media.
     */
    suspend fun deleteExportedVideo(
        context: Context,
        file: File,
        savedUri: Uri?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (file.exists() && !file.delete()) {
                throw IllegalStateException("Could not delete exported file.")
            }
            if (savedUri != null && savedUri.scheme == "content") {
                runCatching { context.contentResolver.delete(savedUri, null, null) }
            }
        }
    }

    private fun resolveShareableUri(context: Context, file: File, savedUri: Uri?): Uri {
        if (savedUri != null && savedUri.scheme == "content") {
            return savedUri
        }
        if (!file.exists()) {
            throw IllegalStateException("Exported file is missing.")
        }
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    private fun sanitizeFileName(raw: String, ext: String): String {
        val base = raw.removeSuffix(".$ext")
            .replace(Regex("[/\\\\:*?\"<>|]"), "_")
            .trim()
            .take(64)
            .ifBlank { "AURIScut_export" }
        return "$base.$ext"
    }

    private fun uniqueTargetFile(dir: File, fileName: String): File {
        val initial = File(dir, fileName)
        if (!initial.exists()) return initial
        val base = initial.nameWithoutExtension
        val ext = initial.extension
        var counter = 1
        while (true) {
            val candidate = File(dir, "${base}_$counter.$ext")
            if (!candidate.exists()) return candidate
            counter++
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        return String.format(Locale.US, "%.2f GB", mb / 1024.0)
    }

    fun formatBitrate(bps: Long): String {
        if (bps <= 0L) return "Variable"
        val kbps = bps / 1000.0
        return if (kbps >= 1000.0) {
            String.format(Locale.US, "%.1f Mbps", kbps / 1000.0)
        } else {
            String.format(Locale.US, "%.0f kbps", kbps)
        }
    }

    fun formatDurationShort(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val hrs = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (hrs > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }

    /**
     * Generates the standard default filename: Video_YYYY-MM-DD_HH-MM.mp4
     */
    fun defaultExportFileName(ext: String = "mp4"): String {
        val formatter = java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US)
        val stamp = formatter.format(java.util.Date())
        val cleanExt = ext.trim().trimStart('.').ifBlank { "mp4" }
        return "Video_${stamp}.$cleanExt"
    }

    fun formatExportDate(epochMs: Long): String {
        val formatter = java.text.SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.US)
        return formatter.format(java.util.Date(epochMs))
    }

    /**
     * Duplicates the exported video file into a clean copy alongside it (for Copy File action).
     */
    suspend fun copyExportedVideo(sourceFile: File): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (!sourceFile.exists() || sourceFile.length() <= 0L) {
                throw IllegalStateException("Exported file is unavailable.")
            }
            val parent = sourceFile.parentFile ?: throw IllegalStateException("Missing export directory.")
            val ext = sourceFile.extension.ifBlank { "mp4" }
            val copyBase = "${sourceFile.nameWithoutExtension}_copy"
            val dest = uniqueTargetFile(parent, "$copyBase.$ext")
            FileInputStream(sourceFile).use { input ->
                FileOutputStream(dest).use { out ->
                    val buf = ByteArray(BUFFER_SIZE)
                    var read: Int
                    while (input.read(buf).also { read = it } != -1) {
                        out.write(buf, 0, read)
                    }
                    out.flush()
                }
            }
            dest
        }
    }
}
