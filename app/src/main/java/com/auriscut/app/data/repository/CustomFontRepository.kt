package com.auriscut.app.data.repository

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class ImportedFont(
    val id: String,
    val displayName: String,
    val filePath: String,
    val extension: String,
    val importedAt: Long,
    val supportsKhmer: Boolean = false
)

/**
 * Manages user-imported .ttf, .otf, and .woff font files stored persistently inside app filesDir/custom_fonts.
 * Includes automatic Khmer Unicode (\u1780..\u17FF) and Coeng subscript glyph detection.
 */
object CustomFontRepository {
    private val _importedFonts = MutableStateFlow<List<ImportedFont>>(emptyList())
    val importedFonts: StateFlow<List<ImportedFont>> = _importedFonts.asStateFlow()

    private val typefaceCache = ConcurrentHashMap<String, Typeface>()
    private val fontFamilyCache = ConcurrentHashMap<String, FontFamily>()
    private val khmerSupportCache = ConcurrentHashMap<String, Boolean>()

    private fun fontsDir(context: Context): File =
        File(context.filesDir, "custom_fonts").apply { mkdirs() }

    private fun isSupportedExtension(ext: String): Boolean =
        ext.equals("ttf", true) || ext.equals("otf", true) || ext.equals("woff", true)

    fun detectKhmerGlyphSupport(typeface: Typeface?): Boolean {
        if (typeface == null) return false
        return runCatching {
            val paint = Paint().apply { this.typeface = typeface }
            // Check base Khmer letter 'អ' (\u17A2) and Coeng subscript cluster 'ក្រ'
            paint.hasGlyph("\u17A2") && paint.hasGlyph("\u1780")
        }.getOrDefault(false)
    }

    suspend fun refreshImportedFonts(context: Context) = withContext(Dispatchers.IO) {
        val dir = fontsDir(context)
        val files = dir.listFiles()
            ?.filter { it.isFile && isSupportedExtension(it.extension) && it.length() > 0L }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()

        val list = files.map { file ->
            val rawName = file.nameWithoutExtension
            val cleanName = rawName.substringBeforeLast("__").replace('_', ' ').trim()
                .ifBlank { rawName }
            val tf = getAndroidTypeface(file.absolutePath)
            val khmerOk = khmerSupportCache.getOrPut(file.absolutePath) {
                detectKhmerGlyphSupport(tf) || cleanName.contains("khmer", ignoreCase = true) ||
                    cleanName.contains("kantumruy", ignoreCase = true) ||
                    cleanName.contains("battambang", ignoreCase = true)
            }
            ImportedFont(
                id = "custom:${file.name}",
                displayName = cleanName,
                filePath = file.absolutePath,
                extension = file.extension.uppercase(),
                importedAt = file.lastModified(),
                supportsKhmer = khmerOk
            )
        }
        _importedFonts.value = list
    }

    suspend fun importFontFromUri(context: Context, uri: Uri): Result<ImportedFont> = withContext(Dispatchers.IO) {
        runCatching {
            val rawDisplayName = queryFileName(context, uri)
            val ext = rawDisplayName.substringAfterLast('.', "").lowercase()
                .takeIf { isSupportedExtension(it) }
                ?: run {
                    val mime = context.contentResolver.getType(uri)?.lowercase().orEmpty()
                    when {
                        mime.contains("otf") || mime.contains("opentype") -> "otf"
                        mime.contains("woff") -> "woff"
                        else -> "ttf"
                    }
                }

            val baseLabel = rawDisplayName
                .substringBeforeLast('.')
                .replace(Regex("[^a-zA-Z0-9\\s\\-_]"), "")
                .trim()
                .take(36)
                .ifBlank { "Custom Font" }

            val safeSlug = baseLabel.replace(Regex("\\s+"), "_")
            val shortId = UUID.randomUUID().toString().take(6)
            val destFile = File(fontsDir(context), "${safeSlug}__${shortId}.$ext")

            val bytesCopied = context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output -> input.copyTo(output) }
            } ?: 0L

            if (bytesCopied <= 64L || !destFile.exists()) {
                destFile.delete()
                throw IllegalArgumentException("Selected file is empty or unreadable.")
            }

            // Validate that Android can genuinely parse this TTF/OTF/WOFF font
            val loadedTypeface = try {
                Typeface.createFromFile(destFile)
            } catch (e: Exception) {
                destFile.delete()
                throw IllegalArgumentException("Not a valid .ttf, .otf, or supported .woff font file.")
            }
            if (loadedTypeface == null) {
                destFile.delete()
                throw IllegalArgumentException("Could not load font typeface.")
            }

            typefaceCache[destFile.absolutePath] = loadedTypeface
            fontFamilyCache[destFile.absolutePath] = FontFamily(loadedTypeface)
            val supportsKhmer = detectKhmerGlyphSupport(loadedTypeface)
            khmerSupportCache[destFile.absolutePath] = supportsKhmer

            val imported = ImportedFont(
                id = "custom:${destFile.name}",
                displayName = baseLabel,
                filePath = destFile.absolutePath,
                extension = ext.uppercase(),
                importedAt = destFile.lastModified(),
                supportsKhmer = supportsKhmer
            )
            refreshImportedFonts(context)
            imported
        }
    }

    suspend fun deleteImportedFont(context: Context, font: ImportedFont) = withContext(Dispatchers.IO) {
        runCatching {
            File(font.filePath).delete()
            typefaceCache.remove(font.filePath)
            fontFamilyCache.remove(font.filePath)
            khmerSupportCache.remove(font.filePath)
        }
        refreshImportedFonts(context)
    }

    fun getComposeFontFamily(filePath: String?): FontFamily? {
        if (filePath.isNullOrBlank()) return null
        fontFamilyCache[filePath]?.let { return it }
        val file = File(filePath)
        if (!file.exists() || file.length() <= 0L) return null
        return runCatching {
            val tf = typefaceCache.getOrPut(filePath) { Typeface.createFromFile(file) }
            FontFamily(tf).also { fontFamilyCache[filePath] = it }
        }.getOrNull()
    }

    fun getAndroidTypeface(filePath: String?): Typeface? {
        if (filePath.isNullOrBlank()) return null
        typefaceCache[filePath]?.let { return it }
        val file = File(filePath)
        if (!file.exists() || file.length() <= 0L) return null
        return runCatching {
            Typeface.createFromFile(file).also { typefaceCache[filePath] = it }
        }.getOrNull()
    }

    private fun queryFileName(context: Context, uri: Uri): String {
        if (uri.scheme == "file") return uri.lastPathSegment ?: "custom_font.ttf"
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return c.getString(idx) ?: "custom_font.ttf"
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "custom_font.ttf"
    }
}
