package com.hambalapps.chameleon.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val abiLabel: String = ""
)

data class UpdateInfo(
    val tagName: String,
    val versionName: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val matchedAsset: ReleaseAsset?,
    val checksumUrl: String?
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(
        val info: UpdateInfo,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : UpdateState
    data class Verifying(val info: UpdateInfo) : UpdateState
    data class NeedsInstallPermission(val info: UpdateInfo, val apkFile: File) : UpdateState
    data class ReadyToInstall(val info: UpdateInfo, val apkFile: File) : UpdateState
    data class UpToDate(val currentVersion: String) : UpdateState
    data class Error(
        val message: String,
        val fallbackUrl: String = AppUpdater.RELEASES_PAGE_URL
    ) : UpdateState
}

object AppUpdater {
    const val LATEST_RELEASE_API = "https://api.github.com/repos/Rabkaps/Chameleon/releases/latest"
    const val RELEASES_PAGE_URL = "https://github.com/Rabkaps/Chameleon/releases"
    const val AUTO_CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L

    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000
    private const val DOWNLOAD_READ_TIMEOUT_MS = 30_000
    private const val MAX_REDIRECTS = 6
    private const val BUFFER_SIZE = 16 * 1024
    private const val PROGRESS_EMIT_INTERVAL_MS = 100L
    private const val PROGRESS_EMIT_BYTES = 64 * 1024L
    private const val UPDATES_DIR = "updates"
    private const val CHECKSUM_FILE_NAME = "SHA256SUMS.txt"

    /**
     * Compares two version strings numerically after stripping any leading "v"/"V"
     * and trailing "-suffix" or "+build" metadata.
     * Returns > 0 if [latest] is newer than [current], 0 if equal, < 0 if older.
     */
    fun compareVersions(latest: String, current: String): Int {
        val latestParts = parseNumericParts(latest)
        val currentParts = parseNumericParts(current)
        val maxLen = maxOf(latestParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val l = latestParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (l != c) return l.compareTo(c)
        }
        return 0
    }

    private fun parseNumericParts(raw: String): List<Int> {
        val cleaned = raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
            .trim()
        if (cleaned.isEmpty()) return listOf(0)
        return cleaned.split('.').map { it.trim().toIntOrNull() ?: 0 }
    }

    /**
     * Selects the best APK asset for the device's [supportedAbis] and build flavor.
     * Never returns a `standard` APK for a `special` build (or vice versa).
     */
    fun selectBestApkAsset(
        assets: List<ReleaseAsset>,
        supportedAbis: List<String>,
        isSpecial: Boolean
    ): ReleaseAsset? {
        val flavor = if (isSpecial) "special" else "standard"
        val flavorApks = assets.filter { asset ->
            val lower = asset.name.lowercase(Locale.ROOT)
            if (!lower.endsWith(".apk")) return@filter false
            val matchesFlavor = lower.contains("-$flavor-") || lower.contains("_${flavor}_")
            if (!matchesFlavor) return@filter false
            if (!isSpecial && lower.contains("special")) return@filter false
            true
        }
        if (flavorApks.isEmpty()) return null

        for (abi in supportedAbis) {
            val abiLower = abi.lowercase(Locale.ROOT)
            val match = flavorApks.firstOrNull { asset ->
                matchesAbi(asset.name.lowercase(Locale.ROOT), abiLower)
            }
            if (match != null) {
                return match.copy(abiLabel = abi)
            }
        }

        val universal = flavorApks.firstOrNull { it.name.lowercase(Locale.ROOT).contains("universal") }
        return universal?.copy(abiLabel = "universal")
    }

    private fun matchesAbi(lowerFileName: String, abiLower: String): Boolean {
        // Prevent "x86" from accidentally matching "x86_64".
        if (abiLower == "x86" && lowerFileName.contains("x86_64")) return false
        return lowerFileName.contains("-$abiLower-") ||
            lowerFileName.contains("-$abiLower.") ||
            lowerFileName.contains("_${abiLower}_") ||
            lowerFileName.contains("_${abiLower}.")
    }

    /**
     * Parses `sha256sum` formatted text and returns the lowercase hex SHA-256
     * digest for [fileName], or null if not found.
     */
    fun parseSha256Sums(content: String, fileName: String): String? {
        val target = fileName.trim()
        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith('#')) continue
            val parts = line.split(Regex("\\s+"), limit = 2)
            if (parts.size < 2) continue
            val hash = parts[0].lowercase(Locale.ROOT)
            val entryName = parts[1].trim().removePrefix("*").substringAfterLast('/')
            if (hash.length == 64 && hash.all { it in '0'..'9' || it in 'a'..'f' } && entryName == target) {
                return hash
            }
        }
        return null
    }

    /**
     * Parses GitHub's `/releases/latest` JSON payload and returns [UpdateInfo]
     * only if the release version is strictly newer than [currentVersion].
     */
    fun parseLatestRelease(
        jsonText: String,
        currentVersion: String,
        supportedAbis: List<String>,
        isSpecial: Boolean
    ): UpdateInfo? {
        val json = JSONObject(jsonText)
        val tagName = json.optString("tag_name", "").trim()
        if (tagName.isEmpty()) return null
        if (compareVersions(tagName, currentVersion) <= 0) return null

        val releaseNotes = json.optString("body", "").trim()
        val htmlUrl = json.optString("html_url", "").ifBlank {
            "$RELEASES_PAGE_URL/tag/$tagName"
        }

        val assetsArray = json.optJSONArray("assets")
        val allAssets = mutableListOf<ReleaseAsset>()
        var checksumUrl: String? = null
        if (assetsArray != null) {
            for (i in 0 until assetsArray.length()) {
                val obj = assetsArray.optJSONObject(i) ?: continue
                val name = obj.optString("name", "").trim()
                val url = obj.optString("browser_download_url", "").trim()
                val size = obj.optLong("size", -1L)
                if (name.isEmpty() || url.isEmpty()) continue
                if (name.equals(CHECKSUM_FILE_NAME, ignoreCase = true)) {
                    checksumUrl = url
                } else {
                    allAssets.add(ReleaseAsset(name = name, downloadUrl = url, sizeBytes = size))
                }
            }
        }

        val matchedAsset = selectBestApkAsset(allAssets, supportedAbis, isSpecial)
        return UpdateInfo(
            tagName = tagName,
            versionName = tagName.removePrefix("v").removePrefix("V"),
            releaseNotes = releaseNotes,
            htmlUrl = htmlUrl,
            matchedAsset = matchedAsset,
            checksumUrl = checksumUrl
        )
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format(Locale.US, "%.1f MB", mb)
        } else {
            val kb = bytes / 1024.0
            String.format(Locale.US, "%.0f KB", kb)
        }
    }

    suspend fun checkForUpdate(
        currentVersion: String,
        isSpecial: Boolean,
        supportedAbis: List<String> = Build.SUPPORTED_ABIS.toList()
    ): Result<UpdateInfo?> = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            conn = openFollowingRedirects(
                urlString = LATEST_RELEASE_API,
                accept = "application/vnd.github+json",
                readTimeoutMs = READ_TIMEOUT_MS
            )
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                return@withContext Result.failure(Exception("GitHub API returned HTTP $code"))
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val info = parseLatestRelease(
                jsonText = body,
                currentVersion = currentVersion,
                supportedAbis = supportedAbis,
                isSpecial = isSpecial
            )
            Result.success(info)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun downloadAndVerifyApk(
        context: Context,
        info: UpdateInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
        onVerifying: () -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val asset = info.matchedAsset
            ?: return@withContext Result.failure(Exception("No compatible APK asset found for this device."))

        val updatesDir = File(context.cacheDir, UPDATES_DIR).apply { mkdirs() }
        val tmpFile = File(updatesDir, "${asset.name}.tmp")
        val finalFile = File(updatesDir, asset.name)
        var conn: HttpURLConnection? = null

        try {
            if (tmpFile.exists()) tmpFile.delete()
            conn = openFollowingRedirects(
                urlString = asset.downloadUrl,
                accept = "application/octet-stream",
                readTimeoutMs = DOWNLOAD_READ_TIMEOUT_MS
            )
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                return@withContext Result.failure(Exception("Download failed with HTTP $code"))
            }

            val totalBytes = conn.contentLengthLong.takeIf { it > 0L } ?: asset.sizeBytes
            var downloaded = 0L
            var lastEmitTime = 0L
            var lastEmitBytes = 0L
            val buffer = ByteArray(BUFFER_SIZE)

            conn.inputStream.use { input ->
                FileOutputStream(tmpFile).use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmitTime >= PROGRESS_EMIT_INTERVAL_MS ||
                            downloaded - lastEmitBytes >= PROGRESS_EMIT_BYTES
                        ) {
                            lastEmitTime = now
                            lastEmitBytes = downloaded
                            onProgress(downloaded, totalBytes)
                        }
                    }
                    output.flush()
                }
            }
            onProgress(downloaded, totalBytes)

            val expectedBytes = asset.sizeBytes.takeIf { it > 0L } ?: conn.contentLengthLong
            val sizeError = validateDownloadedSize(downloaded, expectedBytes)
            if (sizeError != null) {
                tmpFile.delete()
                return@withContext Result.failure(Exception(sizeError))
            }

            val checksumUrl = info.checksumUrl
            if (checksumUrl.isNullOrBlank()) {
                tmpFile.delete()
                return@withContext Result.failure(
                    Exception("This release has no $CHECKSUM_FILE_NAME, so the update can't be verified.")
                )
            }

            currentCoroutineContext().ensureActive()
            onVerifying()
            val checksumText = fetchText(checksumUrl)
            val expectedHash = requireExpectedSha256(checksumText, asset.name)
            val actualHash = computeSha256(tmpFile)
            if (!actualHash.equals(expectedHash, ignoreCase = true)) {
                tmpFile.delete()
                return@withContext Result.failure(
                    Exception("Checksum verification failed. The downloaded file may be corrupted.")
                )
            }

            if (finalFile.exists()) finalFile.delete()
            if (!tmpFile.renameTo(finalFile)) {
                tmpFile.copyTo(finalFile, overwrite = true)
                tmpFile.delete()
            }
            Result.success(finalFile)
        } catch (e: kotlinx.coroutines.CancellationException) {
            tmpFile.delete()
            throw e
        } catch (e: Exception) {
            tmpFile.delete()
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    internal fun validateHttpsUrl(urlString: String): URL {
        val url = URL(urlString)
        if (!url.protocol.equals("https", ignoreCase = true)) {
            throw Exception("Refusing insecure non-HTTPS URL.")
        }
        return url
    }

    internal fun resolveHttpsRedirect(currentUrl: String, location: String?, statusCode: Int): String {
        if (location.isNullOrBlank()) {
            throw Exception("Redirect response missing Location header (HTTP $statusCode)")
        }
        val resolved = URL(URL(currentUrl), location)
        if (!resolved.protocol.equals("https", ignoreCase = true)) {
            throw Exception("Refusing insecure redirect to non-HTTPS URL.")
        }
        return resolved.toString()
    }

    internal fun validateDownloadedSize(downloadedBytes: Long, expectedBytes: Long): String? {
        if (downloadedBytes <= 0L) {
            return "Downloaded file is empty."
        }
        if (expectedBytes > 0L && downloadedBytes != expectedBytes) {
            return "Download incomplete ($downloadedBytes of $expectedBytes bytes)."
        }
        return null
    }

    internal fun requireExpectedSha256(checksumText: String, assetName: String): String {
        return parseSha256Sums(checksumText, assetName)
            ?: throw Exception("No checksum entry for $assetName in $CHECKSUM_FILE_NAME.")
    }

    private fun openFollowingRedirects(
        urlString: String,
        accept: String,
        readTimeoutMs: Int
    ): HttpURLConnection {
        var currentUrl = urlString
        repeat(MAX_REDIRECTS) {
            val parsedUrl = validateHttpsUrl(currentUrl)
            val conn = (parsedUrl.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                setRequestProperty("User-Agent", "Chameleon-App")
                setRequestProperty("Accept", accept)
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = readTimeoutMs
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_MOVED_PERM ||
                code == HttpURLConnection.HTTP_MOVED_TEMP ||
                code == HttpURLConnection.HTTP_SEE_OTHER ||
                code == 307 ||
                code == 308
            ) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                currentUrl = resolveHttpsRedirect(currentUrl, location, code)
            } else {
                return conn
            }
        }
        throw Exception("Too many redirects while downloading update")
    }

    private fun fetchText(urlString: String): String {
        var conn: HttpURLConnection? = null
        return try {
            conn = openFollowingRedirects(
                urlString = urlString,
                accept = "text/plain",
                readTimeoutMs = READ_TIMEOUT_MS
            )
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                throw Exception("Checksum file returned HTTP ${conn.responseCode}")
            }
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn?.disconnect()
        }
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER_SIZE)
        file.inputStream().use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun cleanupCachedApks(context: Context) {
        try {
            val dir = File(context.cacheDir, UPDATES_DIR)
            if (!dir.exists()) return
            dir.listFiles()?.forEach { file ->
                try {
                    file.delete()
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
        }
    }

    fun canInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File): Boolean {
        return try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
