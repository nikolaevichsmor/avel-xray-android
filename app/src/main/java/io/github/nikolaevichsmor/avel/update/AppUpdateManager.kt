package io.github.nikolaevichsmor.avel.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.google.gson.JsonParser
import io.github.nikolaevichsmor.avel.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val info: AppUpdateInfo) : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
    data class Failure(val reason: String) : UpdateCheckResult
}

object AppUpdateManager {
    private const val UPDATES_DIR = "updates"
    private const val MAX_MANIFEST_BYTES = 64 * 1024
    private const val MAX_APK_BYTES = 150L * 1024L * 1024L
    private const val MAX_REDIRECTS = 5
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val MANIFEST_READ_TIMEOUT_MS = 15_000
    private const val APK_READ_TIMEOUT_MS = 30_000

    private val SHA256_REGEX = Regex("^[0-9a-fA-F]{64}$")
    private val ALLOWED_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
    )
    private val USER_AGENT = "Avel/${BuildConfig.VERSION_NAME} (Android)"

    fun isAllowedUpdateUrl(raw: String): Boolean {
        val s = raw.trim()
        if (!s.startsWith("https://", ignoreCase = true) || s.any { it.isWhitespace() || it.isISOControl() }) {
            return false
        }
        return try {
            val uri = URI(s)
            if (!uri.scheme.equals("https", ignoreCase = true)) return false
            val host = uri.host?.lowercase(Locale.ROOT) ?: return false
            host in ALLOWED_HOSTS || host.endsWith(".githubusercontent.com")
        } catch (_: Exception) {
            false
        }
    }

    fun parseUpdateManifest(
        json: String,
        supportedAbis: Array<String>,
        currentVersionCode: Int,
        deviceSdk: Int,
    ): AppUpdateInfo? {
        val root = try {
            JsonParser.parseString(json).takeIf { it.isJsonObject }?.asJsonObject
        } catch (_: Exception) {
            null
        } ?: return null

        val versionCode = root.get("versionCode")?.takeIf { it.isJsonPrimitive }?.asInt ?: return null
        val versionName = root.get("versionName")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
        if (versionName.isEmpty()) return null
        val tag = root.get("tag")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty().ifEmpty { "v$versionName" }
        val minSdk = root.get("minSdk")?.takeIf { it.isJsonPrimitive }?.asInt ?: 24
        val notes = root.get("notes")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()

        if (versionCode <= currentVersionCode || deviceSdk < minSdk) return null

        val assetsObj = root.getAsJsonObject("assets") ?: return null
        val selectedKey = supportedAbis.firstOrNull { abi -> assetsObj.has(abi) }
            ?: if (assetsObj.has("universal")) "universal" else return null
        val assetObj = assetsObj.getAsJsonObject(selectedKey) ?: return null

        val name = assetObj.get("name")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
        val url = assetObj.get("url")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
        val sha256 = assetObj.get("sha256")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
        val size = assetObj.get("size")?.takeIf { it.isJsonPrimitive }?.asLong ?: 0L

        if (name.isEmpty() || !isAllowedUpdateUrl(url) || !SHA256_REGEX.matches(sha256)) return null
        if (size < 0L || size > MAX_APK_BYTES) return null

        return AppUpdateInfo(
            versionCode = versionCode,
            versionName = versionName,
            tag = tag,
            minSdk = minSdk,
            notes = notes,
            asset = UpdateAsset(
                name = name,
                url = url,
                sha256 = sha256.lowercase(Locale.ROOT),
                size = size,
            ),
        )
    }

    suspend fun checkForUpdate(
        manifestUrl: String = BuildConfig.UPDATE_MANIFEST_URL,
        currentVersionCode: Int = BuildConfig.VERSION_CODE,
        deviceSdk: Int = Build.VERSION.SDK_INT,
        supportedAbis: Array<String> = Build.SUPPORTED_ABIS,
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        if (!isAllowedUpdateUrl(manifestUrl)) {
            return@withContext UpdateCheckResult.Failure("Disallowed update URL")
        }
        try {
            val conn = openAllowedConnection(manifestUrl, MANIFEST_READ_TIMEOUT_MS, noCache = true)
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    return@withContext UpdateCheckResult.Failure("HTTP $code")
                }
                val body = readLimitedUtf8(conn, MAX_MANIFEST_BYTES)
                    ?: return@withContext UpdateCheckResult.Failure("Manifest exceeded size limit")
                val root = try {
                    JsonParser.parseString(body).takeIf { it.isJsonObject }?.asJsonObject
                } catch (_: Exception) {
                    null
                } ?: return@withContext UpdateCheckResult.Failure("Invalid update manifest")
                if (!root.has("versionCode") || !root.has("assets")) {
                    return@withContext UpdateCheckResult.Failure("Incomplete update manifest")
                }
                val parsed = parseUpdateManifest(body, supportedAbis, currentVersionCode, deviceSdk)
                if (parsed != null) {
                    UpdateCheckResult.UpdateAvailable(parsed)
                } else {
                    UpdateCheckResult.UpToDate
                }
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            UpdateCheckResult.Failure(e.message ?: e.javaClass.simpleName)
        }
    }

    suspend fun downloadAndVerify(
        context: Context,
        info: AppUpdateInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
        onVerifying: () -> Unit,
    ): File = withContext(Dispatchers.IO) {
        if (!isAllowedUpdateUrl(info.asset.url)) {
            throw SecurityException("Disallowed APK download URL")
        }

        val dir = File(context.cacheDir, UPDATES_DIR).apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }

        val partFile = File(dir, "avel-update.apk.part")
        val finalFile = File(dir, "avel-update-${info.versionCode}.apk")
        val digest = MessageDigest.getInstance("SHA-256")
        var downloaded = 0L

        val conn = openAllowedConnection(info.asset.url, APK_READ_TIMEOUT_MS, noCache = false)
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                error("Download failed (HTTP $code)")
            }
            val headerLen = conn.contentLengthLong
            val totalExpected = when {
                headerLen > 0L -> headerLen
                info.asset.size > 0L -> info.asset.size
                else -> -1L
            }
            if (totalExpected > MAX_APK_BYTES) {
                error("APK exceeds maximum allowed size")
            }

            conn.inputStream.use { input ->
                FileOutputStream(partFile).use { out ->
                    val buf = ByteArray(16 * 1024)
                    var lastEmit = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        downloaded += n
                        if (downloaded > MAX_APK_BYTES) {
                            partFile.delete()
                            error("APK exceeded maximum allowed size")
                        }
                        digest.update(buf, 0, n)
                        out.write(buf, 0, n)
                        if (downloaded - lastEmit >= 64 * 1024 || (totalExpected > 0 && downloaded >= totalExpected)) {
                            lastEmit = downloaded
                            onProgress(downloaded, totalExpected)
                        }
                    }
                    out.flush()
                    out.fd.sync()
                }
            }
        } catch (e: Exception) {
            partFile.delete()
            throw e
        } finally {
            conn.disconnect()
        }

        onVerifying()

        val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
        if (!actualSha.equals(info.asset.sha256, ignoreCase = true)) {
            partFile.delete()
            throw SecurityException("SHA-256 checksum mismatch")
        }

        if (!partFile.renameTo(finalFile)) {
            partFile.delete()
            error("Failed to finalize downloaded APK")
        }

        try {
            verifyApkSignature(context, finalFile, info)
        } catch (e: Exception) {
            finalFile.delete()
            throw e
        }

        finalFile
    }

    private fun verifyApkSignature(context: Context, apkFile: File, info: AppUpdateInfo) {
        val pm = context.packageManager
        val archiveInfo = readPackageArchiveInfo(pm, apkFile.absolutePath)
            ?: throw SecurityException("Unable to inspect downloaded APK")

        if (archiveInfo.packageName != context.packageName) {
            throw SecurityException("APK package name mismatch")
        }

        val installedInfo = readInstalledPackageInfo(pm, context.packageName)
        val installedCode = PackageInfoCompat.getLongVersionCode(installedInfo)
        val archiveCode = PackageInfoCompat.getLongVersionCode(archiveInfo)
        if (archiveCode <= installedCode || archiveCode < info.versionCode.toLong()) {
            throw SecurityException("APK version is not newer than installed app")
        }

        val archiveCerts = extractCertSha256Set(archiveInfo)
        if (archiveCerts.isEmpty()) {
            throw SecurityException("Downloaded APK has no signing certificate")
        }

        val expectedRelease = BuildConfig.RELEASE_CERT_SHA256.replace(":", "").uppercase(Locale.ROOT)
        val allowed = mutableSetOf(expectedRelease)
        if (BuildConfig.DEBUG) {
            allowed.addAll(extractCertSha256Set(installedInfo))
        }
        if (archiveCerts.none { it in allowed }) {
            throw SecurityException("APK signing certificate mismatch")
        }
    }

    @Suppress("DEPRECATION")
    private fun readPackageArchiveInfo(pm: PackageManager, path: String): PackageInfo? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(
                path,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNATURES)
        }
    }

    @Suppress("DEPRECATION")
    private fun readInstalledPackageInfo(pm: PackageManager, pkg: String): PackageInfo {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                pkg,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES)
        }
    }

    @Suppress("DEPRECATION")
    private fun extractCertSha256Set(info: PackageInfo): Set<String> {
        val rawSigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo ?: return emptySet()
            if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory
            }
        } else {
            info.signatures
        } ?: return emptySet()

        val md = MessageDigest.getInstance("SHA-256")
        return rawSigs.map { sig ->
            md.reset()
            md.digest(sig.toByteArray()).joinToString("") { "%02X".format(it) }
        }.toSet()
    }

    fun buildInstallIntent(context: Context, apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun cleanupOldApks(context: Context) {
        try {
            val dir = File(context.cacheDir, UPDATES_DIR)
            if (!dir.exists()) return
            dir.listFiles()?.forEach { it.delete() }
        } catch (_: Exception) {
        }
    }

    private fun openAllowedConnection(url: String, readTimeoutMs: Int, noCache: Boolean): HttpURLConnection {
        var currentUrl = url
        var redirects = 0
        while (true) {
            if (!isAllowedUpdateUrl(currentUrl)) {
                throw SecurityException("Blocked redirect to disallowed host")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = readTimeoutMs
                requestMethod = "GET"
                setRequestProperty("User-Agent", USER_AGENT)
                if (noCache) {
                    setRequestProperty("Cache-Control", "no-cache")
                }
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location").orEmpty().trim()
                conn.disconnect()
                val resolved = try {
                    URL(URL(currentUrl), loc).toString()
                } catch (_: Exception) {
                    ""
                }
                if (!isAllowedUpdateUrl(resolved)) {
                    throw SecurityException("Blocked redirect to disallowed URL")
                }
                if (redirects++ >= MAX_REDIRECTS) {
                    error("Too many redirects")
                }
                currentUrl = resolved
                continue
            }
            return conn
        }
    }

    private fun readLimitedUtf8(conn: HttpURLConnection, maxBytes: Int): String? {
        conn.inputStream.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > maxBytes) return null
                out.write(buf, 0, n)
            }
            return out.toString(Charsets.UTF_8.name())
        }
    }
}
