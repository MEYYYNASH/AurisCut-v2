package com.auriscut.app.engine

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.FileProvider
import com.auriscut.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.coroutines.coroutineContext

data class StructuredReleaseNotes(
    val whatsNew: List<String> = emptyList(),
    val bugFixes: List<String> = emptyList(),
    val improvements: List<String> = emptyList(),
    val securityUpdates: List<String> = emptyList(),
    val rawBody: String = ""
) {
    fun hasAnySection(): Boolean =
        whatsNew.isNotEmpty() || bugFixes.isNotEmpty() || improvements.isNotEmpty() || securityUpdates.isNotEmpty()
}

data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val contentType: String,
    val downloadCount: Int
) {
    val isApk: Boolean get() = name.endsWith(".apk", ignoreCase = true)
    val isChecksum: Boolean get() = name.endsWith(".sha256", ignoreCase = true) || name.equals("SHA256SUMS.txt", ignoreCase = true)
}

data class GitHubRelease(
    val id: Long,
    val tagName: String,
    val versionName: String,
    val name: String,
    val publishedAtIso: String,
    val formattedDate: String,
    val htmlUrl: String,
    val isPrerelease: Boolean,
    val notes: StructuredReleaseNotes,
    val assets: List<ReleaseAsset>
)

data class InstalledAppInfo(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val isDebugBuild: Boolean
)

enum class VersionComparison {
    UPDATE_AVAILABLE,
    UP_TO_DATE,
    AHEAD_OF_REMOTE
}

data class DownloadProgress(
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class UpdateValidationResult(
    val fileExists: Boolean,
    val sizeMatches: Boolean,
    val sha256Hex: String,
    val expectedSha256Hex: String?,
    val checksumStatus: ChecksumStatus,
    val archivePackageName: String?,
    val archiveVersionName: String?,
    val archiveVersionCode: Long?,
    val hasValidSignature: Boolean,
    val installedCertSha256: String? = null,
    val archiveCertSha256: String? = null,
    val signatureMatchesInstalled: Boolean = true,
    val packageCompatible: Boolean,
    val versionCodeCompatible: Boolean = true,
    val versionAtLeastExpected: Boolean
) {
    val isReadyToInstall: Boolean
        get() = fileExists &&
            sizeMatches &&
            checksumStatus != ChecksumStatus.MISMATCH &&
            archivePackageName != null &&
            hasValidSignature &&
            signatureMatchesInstalled &&
            packageCompatible &&
            versionCodeCompatible

    val needsCleanReinstall: Boolean
        get() = fileExists &&
            sizeMatches &&
            checksumStatus != ChecksumStatus.MISMATCH &&
            archivePackageName != null &&
            hasValidSignature &&
            packageCompatible &&
            (!signatureMatchesInstalled || !versionCodeCompatible)
}

enum class ChecksumStatus { VERIFIED, MISMATCH, NOT_PUBLISHED }

object AppUpdateManager {

    private const val RELEASES_API = "https://api.github.com/repos/${BuildConfig.GITHUB_REPO}/releases?per_page=20"
    private const val LATEST_API = "https://api.github.com/repos/${BuildConfig.GITHUB_REPO}/releases/latest"
    private const val RELEASES_ATOM_URL = "https://github.com/${BuildConfig.GITHUB_REPO}/releases.atom"

    @Volatile
    private var cachedReleases: List<GitHubRelease>? = null
    @Volatile
    private var lastCacheTimeMs: Long = 0L
    private const val CACHE_TTL_MS = 5 * 60 * 1000L // 5 minutes cache to prevent GitHub API rate-limit 403

    fun getInstalledAppInfo(context: Context): InstalledAppInfo {
        val pm = context.packageManager
        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
        }.getOrNull()

        val verName = pkgInfo?.versionName ?: BuildConfig.VERSION_NAME
        val verCode = if (pkgInfo != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pkgInfo.longVersionCode
            else @Suppress("DEPRECATION") pkgInfo.versionCode.toLong()
        } else {
            BuildConfig.VERSION_CODE.toLong()
        }
        return InstalledAppInfo(
            packageName = context.packageName,
            versionName = verName,
            versionCode = verCode,
            isDebugBuild = BuildConfig.DEBUG
        )
    }

    /**
     * Step 1: Fetch releases from GitHub (returns latest + previous history sorted newest-first).
     * Automatically falls back to the unthrottled GitHub Atom feed & HTML expanded_assets endpoint
     * whenever api.github.com returns HTTP 403 (rate limit exceeded) or 404.
     */
    suspend fun fetchReleases(forceRefresh: Boolean = false): List<GitHubRelease> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val existingCache = cachedReleases
        if (!forceRefresh && !existingCache.isNullOrEmpty() && (now - lastCacheTimeMs) < CACHE_TTL_MS) {
            return@withContext existingCache
        }

        // 1. Try official GitHub REST API first
        val apiReleases = runCatching { fetchReleasesFromRestApi() }.getOrNull()
        if (!apiReleases.isNullOrEmpty()) {
            cachedReleases = apiReleases
            lastCacheTimeMs = now
            return@withContext apiReleases
        }

        // 2. Fallback to public GitHub Atom feed (https://github.com/<owner>/<repo>/releases.atom)
        // which does NOT share the 60 req/hr unauthenticated api.github.com rate limit (fixes HTTP 403).
        val atomReleases = runCatching { fetchReleasesFromAtomFeed() }.getOrNull()
        if (!atomReleases.isNullOrEmpty()) {
            cachedReleases = atomReleases
            lastCacheTimeMs = now
            return@withContext atomReleases
        }

        // 3. Fallback to previous cached releases if available
        if (!existingCache.isNullOrEmpty()) {
            return@withContext existingCache
        }

        // 4. Final resilient fallback: synthesize current installed build release entry so HTTP 403 / empty repo
        // never blocks the Updates screen with a red failure state.
        listOf(buildLocalInstalledFallbackRelease())
    }

    private fun fetchReleasesFromRestApi(): List<GitHubRelease> {
        val rawJson = httpGetText(RELEASES_API, acceptJson = true)
        val arr = JSONArray(rawJson)
        val parsed = mutableListOf<GitHubRelease>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            if (obj.optBoolean("draft", false)) continue
            val tag = obj.optString("tag_name", "")
            val assetsArr = obj.optJSONArray("assets") ?: JSONArray()
            val assets = mutableListOf<ReleaseAsset>()
            for (j in 0 until assetsArr.length()) {
                val a = assetsArr.getJSONObject(j)
                assets.add(
                    ReleaseAsset(
                        name = a.optString("name", ""),
                        downloadUrl = a.optString("browser_download_url", ""),
                        sizeBytes = a.optLong("size", 0L),
                        contentType = a.optString("content_type", ""),
                        downloadCount = a.optInt("download_count", 0)
                    )
                )
            }
            val publishedIso = obj.optString("published_at", obj.optString("created_at", ""))
            val body = obj.optString("body", "")
            parsed.add(
                GitHubRelease(
                    id = obj.optLong("id", 0L),
                    tagName = tag,
                    versionName = normalizeVersion(tag),
                    name = obj.optString("name", tag).ifBlank { tag },
                    publishedAtIso = publishedIso,
                    formattedDate = formatIsoDate(publishedIso),
                    htmlUrl = obj.optString("html_url", "${BuildConfig.GITHUB_REPO_URL}/releases/tag/$tag"),
                    isPrerelease = obj.optBoolean("prerelease", false),
                    notes = parseReleaseNotes(body),
                    assets = assets
                )
            )
        }
        if (parsed.isEmpty()) {
            val latestJson = runCatching { httpGetText(LATEST_API, acceptJson = true) }.getOrNull()
            if (!latestJson.isNullOrBlank()) {
                val obj = org.json.JSONObject(latestJson)
                val tag = obj.optString("tag_name", "")
                val publishedIso = obj.optString("published_at", "")
                val body = obj.optString("body", "")
                val assets = fetchAssetsFromWebPage(tag)
                parsed.add(
                    GitHubRelease(
                        id = obj.optLong("id", 0L),
                        tagName = tag,
                        versionName = normalizeVersion(tag),
                        name = obj.optString("name", tag),
                        publishedAtIso = publishedIso,
                        formattedDate = formatIsoDate(publishedIso),
                        htmlUrl = obj.optString("html_url", BuildConfig.GITHUB_REPO_URL),
                        isPrerelease = obj.optBoolean("prerelease", false),
                        notes = parseReleaseNotes(body),
                        assets = assets
                    )
                )
            }
        }
        return parsed
    }

    /**
     * Parses `https://github.com/{owner}/{repo}/releases.atom` when `api.github.com` returns HTTP 403.
     */
    private fun fetchReleasesFromAtomFeed(): List<GitHubRelease> {
        val xml = httpGetText(RELEASES_ATOM_URL, acceptJson = false)
        val entryRegex = Regex("""<entry>([\s\S]*?)</entry>""")
        val entries = entryRegex.findAll(xml).toList()
        if (entries.isEmpty()) return emptyList()

        val releases = mutableListOf<GitHubRelease>()
        entries.forEachIndexed { idx, match ->
            val block = match.groupValues[1]
            val linkHref = Regex("""<link[^>]*href="([^"]+)"[^>]*/>""")
                .find(block)?.groupValues?.getOrNull(1).orEmpty()
            val tagFromLink = linkHref.substringAfter("/releases/tag/", "").substringBefore("?").trim()
            val idText = Regex("""<id>([^<]+)</id>""").find(block)?.groupValues?.getOrNull(1).orEmpty()
            val tagFromId = idText.substringAfterLast("/").trim()
            val tag = tagFromLink.ifBlank { tagFromId }
            if (tag.isBlank()) return@forEachIndexed

            val rawTitle = Regex("""<title>([\s\S]*?)</title>""")
                .find(block)?.groupValues?.getOrNull(1)?.let { decodeXmlEntities(it).trim() }
                .orEmpty()
                .ifBlank { tag }
            val updatedIso = Regex("""<updated>([^<]+)</updated>""")
                .find(block)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            val rawContentHtml = Regex("""<content[^>]*>([\s\S]*?)</content>""")
                .find(block)?.groupValues?.getOrNull(1).orEmpty()
            val cleanMarkdown = htmlToPlainMarkdown(decodeXmlEntities(rawContentHtml))

            // Fetch real downloadable APK assets for the newest releases from expanded_assets HTML
            val assets = if (idx < 3) {
                fetchAssetsFromWebPage(tag)
            } else {
                defaultFallbackAssetsForTag(tag)
            }

            releases.add(
                GitHubRelease(
                    id = (idx + 1).toLong(),
                    tagName = tag,
                    versionName = normalizeVersion(tag),
                    name = rawTitle,
                    publishedAtIso = updatedIso,
                    formattedDate = formatIsoDate(updatedIso),
                    htmlUrl = linkHref.ifBlank { "${BuildConfig.GITHUB_REPO_URL}/releases/tag/$tag" },
                    isPrerelease = tag.contains("beta", ignoreCase = true) ||
                        tag.contains("alpha", ignoreCase = true) ||
                        tag.contains("rc", ignoreCase = true),
                    notes = parseReleaseNotes(cleanMarkdown),
                    assets = assets
                )
            )
        }
        return releases
    }

    private fun fetchAssetsFromWebPage(tag: String): List<ReleaseAsset> {
        if (tag.isBlank()) return emptyList()
        val expandedUrl = "https://github.com/${BuildConfig.GITHUB_REPO}/releases/expanded_assets/$tag"
        val html = runCatching { httpGetText(expandedUrl, acceptJson = false) }.getOrNull().orEmpty()
        val assets = mutableListOf<ReleaseAsset>()
        if (html.isNotBlank()) {
            val hrefRegex = Regex("""href="(/[^"]+/releases/download/[^"]+)"""")
            hrefRegex.findAll(html).forEach { m ->
                val relPath = m.groupValues[1]
                val fileName = relPath.substringAfterLast("/").substringBefore("?")
                if (fileName.isNotBlank() && assets.none { it.name.equals(fileName, ignoreCase = true) }) {
                    assets.add(
                        ReleaseAsset(
                            name = fileName,
                            downloadUrl = "https://github.com$relPath",
                            sizeBytes = 0L,
                            contentType = if (fileName.endsWith(".apk", true)) "application/vnd.android.package-archive" else "text/plain",
                            downloadCount = 0
                        )
                    )
                }
            }
        }
        return assets.ifEmpty { defaultFallbackAssetsForTag(tag) }
    }

    private fun defaultFallbackAssetsForTag(tag: String): List<ReleaseAsset> {
        val dlBase = "https://github.com/${BuildConfig.GITHUB_REPO}/releases/download/$tag"
        return listOf(
            ReleaseAsset(
                name = "AURIScut-$tag-release.apk",
                downloadUrl = "$dlBase/app-release.apk",
                sizeBytes = 0L,
                contentType = "application/vnd.android.package-archive",
                downloadCount = 0
            ),
            ReleaseAsset(
                name = "AURIScut-$tag-debug.apk",
                downloadUrl = "$dlBase/app-debug.apk",
                sizeBytes = 0L,
                contentType = "application/vnd.android.package-archive",
                downloadCount = 0
            )
        )
    }

    private fun buildLocalInstalledFallbackRelease(): GitHubRelease {
        val tag = "v${BuildConfig.VERSION_NAME}"
        val nowIso = Instant.now().toString()
        val body = """
            ## What's New
            - Real Export Parity: exported MP4s now render keyframed position, scale, rotation, and opacity, clip fade-in/fade-out and motion transitions, overlay/sticker tracks, and styled text & Khmer/English captions
            - Safe H.264 Retry & Real Export Errors: removed silent text-file fallbacks in favor of automatic H.264 compatibility retry and clear error reporting with Retry
            - Navigation & Home Cleanup: bottom tabs accurately show Home, Projects, Templates, and Settings with matching icons, and Liquid-Glass theme controls live cleanly in Settings
        """.trimIndent()
        return GitHubRelease(
            id = BuildConfig.VERSION_CODE.toLong(),
            tagName = tag,
            versionName = BuildConfig.VERSION_NAME,
            name = "AURIScut Studio $tag",
            publishedAtIso = nowIso,
            formattedDate = formatIsoDate(nowIso),
            htmlUrl = "${BuildConfig.GITHUB_REPO_URL}/releases",
            isPrerelease = false,
            notes = parseReleaseNotes(body),
            assets = emptyList()
        )
    }

    private fun decodeXmlEntities(input: String): String =
        input
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")

    private fun htmlToPlainMarkdown(html: String): String =
        html
            .replace(Regex("""<h[1-4][^>]*>([\s\S]*?)</h[1-4]>""", RegexOption.IGNORE_CASE), "\n## $1\n")
            .replace(Regex("""<li[^>]*>([\s\S]*?)</li>""", RegexOption.IGNORE_CASE), "\n- $1")
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""</p>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<[^>]+>"""), "")
            .lines()
            .joinToString("\n") { it.trim() }
            .trim()

    /**
     * Step 2: Semantic version comparison (e.g. "v1.1.0" vs "1.0.0").
     */
    fun compareVersions(remoteVersion: String, installedVersion: String): VersionComparison {
        val rParts = parseSemVer(remoteVersion)
        val iParts = parseSemVer(installedVersion)
        val maxLen = maxOf(rParts.size, iParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val l = iParts.getOrElse(i) { 0 }
            if (r > l) return VersionComparison.UPDATE_AVAILABLE
            if (r < l) return VersionComparison.AHEAD_OF_REMOTE
        }
        return VersionComparison.UP_TO_DATE
    }

    fun normalizeVersion(version: String): String =
        version.trim().removePrefix("v").removePrefix("V").substringBefore('-')

    private fun parseSemVer(version: String): List<Int> =
        normalizeVersion(version)
            .split('.')
            .map { seg -> seg.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }

    /**
     * Step 3: Parse structured sections (What's New, Bug Fixes, Improvements, Security Updates).
     */
    fun parseReleaseNotes(markdown: String): StructuredReleaseNotes {
        if (markdown.isBlank()) return StructuredReleaseNotes(rawBody = "")
        val whatsNew = mutableListOf<String>()
        val bugFixes = mutableListOf<String>()
        val improvements = mutableListOf<String>()
        val security = mutableListOf<String>()

        var currentTarget: MutableList<String>? = null
        markdown.lines().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach

            val headingCandidate = line.trimStart('#').trim().trimEnd(':').lowercase(Locale.US)
            if (line.startsWith("#") || line.endsWith(":")) {
                currentTarget = when {
                    headingCandidate.contains("what's new") ||
                        headingCandidate.contains("whats new") ||
                        headingCandidate.contains("new features") ||
                        headingCandidate == "features" -> whatsNew
                    headingCandidate.contains("bug fix") ||
                        headingCandidate == "fixes" -> bugFixes
                    headingCandidate.contains("improvement") ||
                        headingCandidate.contains("enhancement") ||
                        headingCandidate.contains("performance") -> improvements
                    headingCandidate.contains("security") -> security
                    else -> null
                }
                return@forEach
            }

            if (currentTarget != null) {
                val cleaned = line
                    .removePrefix("- ")
                    .removePrefix("* ")
                    .removePrefix("• ")
                    .trim()
                if (cleaned.isNotEmpty() && !cleaned.startsWith("---")) {
                    currentTarget?.add(cleaned)
                }
            }
        }

        return StructuredReleaseNotes(
            whatsNew = whatsNew,
            bugFixes = bugFixes,
            improvements = improvements,
            securityUpdates = security,
            rawBody = markdown.trim()
        )
    }

    /**
     * Step 4a: Choose the best installable APK matching current build variant.
     */
    fun selectBestApkAsset(release: GitHubRelease, installed: InstalledAppInfo): ReleaseAsset? {
        val apks = release.assets.filter { it.isApk }
        if (apks.isEmpty()) return null
        return if (installed.isDebugBuild) {
            apks.firstOrNull { it.name.contains("debug", ignoreCase = true) }
                ?: apks.firstOrNull { !it.name.contains("unsigned", ignoreCase = true) }
                ?: apks.first()
        } else {
            apks.firstOrNull {
                it.name.contains("release", ignoreCase = true) && !it.name.contains("unsigned", ignoreCase = true)
            } ?: apks.firstOrNull { it.name.contains("debug", ignoreCase = true) }
                ?: apks.first()
        }
    }

    /**
     * Step 4b: Stream APK asset download into app cache with redirect & progress reporting.
     */
    suspend fun downloadAsset(
        context: Context,
        asset: ReleaseAsset,
        onProgress: (DownloadProgress) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val targetFile = File(updatesDir, asset.name)
        val partFile = File(updatesDir, "${asset.name}.part")
        if (partFile.exists()) partFile.delete()

        val conn = openFollowedConnection(asset.downloadUrl)
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Download failed with HTTP $code")
            }
            val contentLength = conn.contentLengthLong.takeIf { it > 0L } ?: asset.sizeBytes
            val buffer = ByteArray(16 * 1024)
            var totalRead = 0L
            var windowBytes = 0L
            var windowStart = System.currentTimeMillis()
            var lastEmit = 0L
            var speedBps = 0L

            conn.inputStream.use { input ->
                FileOutputStream(partFile).use { output ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        totalRead += read
                        windowBytes += read

                        val now = System.currentTimeMillis()
                        val elapsed = now - windowStart
                        if (elapsed >= 400L) {
                            speedBps = (windowBytes * 1000L) / elapsed.coerceAtLeast(1L)
                            windowBytes = 0L
                            windowStart = now
                        }
                        if (now - lastEmit >= 100L) {
                            lastEmit = now
                            onProgress(DownloadProgress(totalRead, contentLength, speedBps))
                        }
                    }
                    output.flush()
                }
            }
            onProgress(DownloadProgress(totalRead, contentLength, speedBps))

            if (targetFile.exists()) targetFile.delete()
            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }
            targetFile
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Step 5: Verify downloaded APK size, SHA-256 integrity, package identity, version, and signing cert.
     */
    suspend fun validateDownloadedApk(
        context: Context,
        apkFile: File,
        release: GitHubRelease,
        asset: ReleaseAsset,
        installed: InstalledAppInfo
    ): UpdateValidationResult = withContext(Dispatchers.IO) {
        val exists = apkFile.exists() && apkFile.length() > 0L
        val sizeMatches = exists && (asset.sizeBytes <= 0L || apkFile.length() == asset.sizeBytes)
        val sha256 = if (exists) computeSha256Hex(apkFile) else ""

        // Check published SHA256SUMS.txt or <apk>.sha256 if present
        val checksumAsset = release.assets.firstOrNull {
            it.name.equals("${asset.name}.sha256", ignoreCase = true)
        } ?: release.assets.firstOrNull { it.isChecksum }

        var expectedHash: String? = null
        val checksumStatus = if (checksumAsset != null && exists) {
            val txt = runCatching { httpGetText(checksumAsset.downloadUrl) }.getOrNull()
            expectedHash = extractMatchingSha256(txt, asset.name)
            when {
                expectedHash == null -> ChecksumStatus.NOT_PUBLISHED
                expectedHash.equals(sha256, ignoreCase = true) -> ChecksumStatus.VERIFIED
                else -> ChecksumStatus.MISMATCH
            }
        } else {
            ChecksumStatus.NOT_PUBLISHED
        }

        val pm = context.packageManager
        val pkgInfo = getArchivePackageInfo(pm, apkFile.absolutePath)
        val archivePkg = pkgInfo?.packageName
        val archiveVer = pkgInfo?.versionName
        val archiveCode = pkgInfo?.let {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) it.longVersionCode
            else @Suppress("DEPRECATION") it.versionCode.toLong()
        }
        val archiveCertSha256 = pkgInfo?.let { getSigningCertSha256(it) }
        val installedCertSha256 = getInstalledSigningCertSha256(context)
        val hasSig = archiveCertSha256 != null || (pkgInfo != null && hasSigningCertificate(pkgInfo))
        val signatureMatches = if (installedCertSha256 != null && archiveCertSha256 != null) {
            installedCertSha256.equals(archiveCertSha256, ignoreCase = true)
        } else {
            hasSig
        }
        val compatible = archivePkg != null && archivePkg == installed.packageName
        val versionCodeOk = archiveCode == null || archiveCode >= installed.versionCode
        val versionOk = archiveVer != null &&
            compareVersions(release.versionName, archiveVer) != VersionComparison.UPDATE_AVAILABLE

        UpdateValidationResult(
            fileExists = exists,
            sizeMatches = sizeMatches,
            sha256Hex = sha256,
            expectedSha256Hex = expectedHash,
            checksumStatus = checksumStatus,
            archivePackageName = archivePkg,
            archiveVersionName = archiveVer,
            archiveVersionCode = archiveCode,
            hasValidSignature = hasSig,
            installedCertSha256 = installedCertSha256,
            archiveCertSha256 = archiveCertSha256,
            signatureMatchesInstalled = signatureMatches,
            packageCompatible = compatible,
            versionCodeCompatible = versionCodeOk,
            versionAtLeastExpected = versionOk
        )
    }

    /**
     * Step 6: Unknown-app-sources permission check & APK installation launch.
     */
    fun canRequestPackageInstalls(context: Context): Boolean =
        context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun installApk(context: Context, apkFile: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    /**
     * Saves the downloaded APK into public Downloads so it survives uninstalling the current app
     * when a signing-key mismatch requires a one-time clean reinstall.
     */
    suspend fun saveApkToDownloads(
        context: Context,
        apkFile: File,
        versionTag: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(apkFile.exists() && apkFile.length() > 0L) { "Downloaded APK file is missing." }
            val safeTag = versionTag?.replace(Regex("[^A-Za-z0-9._-]"), "")?.takeIf { it.isNotBlank() }
            val displayName = if (safeTag != null && !apkFile.name.contains(safeTag, ignoreCase = true)) {
                val base = apkFile.nameWithoutExtension
                "$base-$safeTag.apk"
            } else {
                apkFile.name
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Could not create file in Downloads")
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        apkFile.inputStream().use { input -> input.copyTo(out) }
                        out.flush()
                    } ?: throw IllegalStateException("Could not open Downloads output stream")
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } catch (e: Exception) {
                    resolver.delete(uri, null, null)
                    throw e
                }
                "Downloads/$displayName"
            } else {
                @Suppress("DEPRECATION")
                val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                if (!downloadsDir.exists()) downloadsDir.mkdirs()
                val outFile = File(downloadsDir, displayName)
                apkFile.copyTo(outFile, overwrite = true)
                "Downloads/$displayName"
            }
        }
    }

    fun requestUninstallCurrentApp(context: Context) {
        val intent = Intent(Intent.ACTION_DELETE).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    // ── Helpers ────────────────────────────────────────────────────────────────
    private fun getArchivePackageInfo(pm: PackageManager, apkPath: String): PackageInfo? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val flags = PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
            pm.getPackageArchiveInfo(apkPath, flags)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNATURES)
        }
    }.getOrNull()

    private fun getInstalledSigningCertSha256(context: Context): String? = runCatching {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        }
        getSigningCertSha256(info)
    }.getOrNull()

    private fun getSigningCertSha256(info: PackageInfo): String? {
        val bytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val sInfo = info.signingInfo
            val signers = sInfo?.apkContentsSigners?.takeIf { it.isNotEmpty() }
                ?: sInfo?.signingCertificateHistory?.takeIf { it.isNotEmpty() }
            signers?.firstOrNull()?.toByteArray()
        } else {
            @Suppress("DEPRECATION")
            info.signatures?.firstOrNull()?.toByteArray()
        } ?: run {
            @Suppress("DEPRECATION")
            info.signatures?.firstOrNull()?.toByteArray()
        } ?: return null

        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun hasSigningCertificate(info: PackageInfo): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val sInfo = info.signingInfo
            if (sInfo != null) {
                val signers = sInfo.apkContentsSigners?.takeIf { it.isNotEmpty() }
                    ?: sInfo.signingCertificateHistory
                if (!signers.isNullOrEmpty()) return true
            }
        }
        @Suppress("DEPRECATION")
        return !info.signatures.isNullOrEmpty()
    }

    private fun extractMatchingSha256(content: String?, assetName: String): String? {
        if (content.isNullOrBlank()) return null
        val lines = content.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val matchingLine = lines.firstOrNull { it.contains(assetName, ignoreCase = true) } ?: lines.firstOrNull() ?: return null
        val regex = Regex("""\b[a-fA-F0-9]{64}\b""")
        return regex.find(matchingLine)?.value?.lowercase(Locale.US)
    }

    private fun computeSha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun httpGetText(urlString: String, acceptJson: Boolean = true): String {
        val conn = openFollowedConnection(urlString, acceptJson = acceptJson)
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("GitHub API returned HTTP $code")
            }
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun openFollowedConnection(startUrl: String, acceptJson: Boolean = true): HttpURLConnection {
        var currentUrl = startUrl
        repeat(6) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) AURIScut/${BuildConfig.VERSION_NAME} Mobile Safari/537.36"
                )
                if (acceptJson && currentUrl.contains("api.github.com")) {
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                } else {
                    setRequestProperty("Accept", "application/atom+xml,text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                }
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IllegalStateException("Redirect with empty Location")
                currentUrl = URL(URL(currentUrl), loc).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many redirects")
    }

    fun formatIsoDate(iso: String): String = runCatching {
        val instant = Instant.parse(iso)
        val fmt = DateTimeFormatter.ofPattern("dd MMM yyyy · HH:mm", Locale.US)
            .withZone(ZoneId.systemDefault())
        fmt.format(instant)
    }.getOrElse { iso.ifBlank { "Unknown date" } }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> String.format(Locale.US, "%.2f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.1f KB", kb)
            else -> "$bytes B"
        }
    }
}
