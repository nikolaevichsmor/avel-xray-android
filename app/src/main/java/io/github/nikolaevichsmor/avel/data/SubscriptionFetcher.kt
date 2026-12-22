package io.github.nikolaevichsmor.avel.data

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import io.github.nikolaevichsmor.avel.BuildConfig
import io.github.nikolaevichsmor.avel.model.Subscription
import io.github.nikolaevichsmor.avel.model.VlessNode
import io.github.nikolaevichsmor.avel.model.VlessParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

data class SubscriptionFetchResult(
    val nodes: List<VlessNode>,
    val updatedSub: Subscription,
    val rawError: String? = null,
    val notModified: Boolean = false,
) {
    val isSuccess: Boolean get() = rawError == null && (notModified || nodes.isNotEmpty())
}

object SubscriptionFetcher {
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000
    private const val MAX_BODY_BYTES = 2 * 1024 * 1024
    private const val MAX_REDIRECTS = 3

    const val USER_AGENT = "Avel/${BuildConfig.VERSION_NAME} (Android)"

    suspend fun fetch(
        context: Context,
        sub: Subscription,
        allowConditional: Boolean = true,
    ): SubscriptionFetchResult = withContext(Dispatchers.IO) {
        val url = sub.url.trim()
        if (!url.startsWith("https://", ignoreCase = true)) {
            return@withContext SubscriptionFetchResult(emptyList(), sub, "Only HTTPS subscription URLs are allowed")
        }

        try {
            var currentUrl = url
            var redirects = 0
            while (true) {
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", USER_AGENT)
                    setRequestProperty("Accept", "text/plain, */*")
                    if (allowConditional) {
                        val etag = sub.etag?.trim().orEmpty()
                        if (etag.isNotEmpty()) {
                            setRequestProperty("If-None-Match", etag)
                        }
                        val lastMod = sub.lastModified?.trim().orEmpty()
                        if (lastMod.isNotEmpty()) {
                            setRequestProperty("If-Modified-Since", lastMod)
                        }
                    }
                    if (sub.sendHwid) {
                        val hwid = readOptionalHwid(context)
                        if (hwid.isNotEmpty()) {
                            setRequestProperty("x-hwid", hwid)
                        }
                    }
                }
                try {
                    val code = conn.responseCode
                    if (code in listOf(301, 302, 303, 307, 308)) {
                        val loc = conn.getHeaderField("Location").orEmpty().trim()
                        val resolved = try {
                            URL(URL(currentUrl), loc).toString()
                        } catch (_: Exception) {
                            ""
                        }
                        if (!resolved.startsWith("https://", ignoreCase = true)) {
                            return@withContext SubscriptionFetchResult(emptyList(), sub, "Blocked redirect to non-HTTPS URL")
                        }
                        if (redirects++ >= MAX_REDIRECTS) {
                            return@withContext SubscriptionFetchResult(emptyList(), sub, "Too many redirects")
                        }
                        currentUrl = resolved
                        continue
                    }
                    if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                        val updated = sub.copy(
                            lastUpdatedEpochSec = System.currentTimeMillis() / 1000L,
                        )
                        return@withContext SubscriptionFetchResult(emptyList(), updated, rawError = null, notModified = true)
                    }
                    if (code !in 200..299) {
                        return@withContext SubscriptionFetchResult(emptyList(), sub, "HTTP $code")
                    }

                    val body = readLimitedUtf8(conn)
                        ?: return@withContext SubscriptionFetchResult(emptyList(), sub, "Response exceeded 2 MB limit")
                    val decoded = decodeSubscriptionBody(body)
                    val parsedNodes = VlessParser.parseList(decoded, sourceSubId = sub.id)
                    if (parsedNodes.isEmpty()) {
                        return@withContext SubscriptionFetchResult(emptyList(), sub, "No valid vless:// entries returned")
                    }

                    val updated = parseHeaders(sub, conn.headerFields)
                    return@withContext SubscriptionFetchResult(parsedNodes, updated, null)
                } finally {
                    conn.disconnect()
                }
            }
            @Suppress("UNREACHABLE_CODE")
            SubscriptionFetchResult(emptyList(), sub, "Unexpected redirect state")
        } catch (e: Exception) {
            SubscriptionFetchResult(emptyList(), sub, e.javaClass.simpleName + ": " + (e.message ?: "network error"))
        }
    }

    @OptIn(ExperimentalEncodingApi::class)
    internal fun decodeSubscriptionBody(body: String): String {
        val trimmed = body.trim()
        if (trimmed.contains("vless://", ignoreCase = true)) return trimmed
        val compact = trimmed.replace("\r", "").replace("\n", "").replace(" ", "")
        return try {
            val std = Base64.Default.withPadding(Base64.PaddingOption.PRESENT_OPTIONAL)
            val urlSafe = Base64.UrlSafe.withPadding(Base64.PaddingOption.PRESENT_OPTIONAL)
            val bytes = try {
                std.decode(compact)
            } catch (_: IllegalArgumentException) {
                urlSafe.decode(compact)
            }
            String(bytes, Charsets.UTF_8)
        } catch (_: Exception) {
            trimmed
        }
    }

    @OptIn(ExperimentalEncodingApi::class)
    internal fun parseHeaders(sub: Subscription, headers: Map<String, List<String>>): Subscription {
        fun header(name: String): String? =
            headers.entries.firstOrNull { entry ->
                val key: String? = entry.key
                key != null && key.equals(name, ignoreCase = true)
            }?.value?.firstOrNull()?.trim()

        val titleRaw = header("profile-title").orEmpty()
        val title = if (titleRaw.startsWith("base64:", ignoreCase = true)) {
            try {
                val b64 = Base64.Default.withPadding(Base64.PaddingOption.PRESENT_OPTIONAL)
                String(b64.decode(titleRaw.substring(7).trim()), Charsets.UTF_8)
            } catch (_: Exception) {
                sub.title
            }
        } else {
            titleRaw.ifBlank { sub.title }
        }

        var up = sub.uploadBytes
        var down = sub.downloadBytes
        var total = sub.totalBytes
        var expire = sub.expireEpochSec
        header("subscription-userinfo")?.split(';')?.forEach { part ->
            val kv = part.trim().split('=', limit = 2)
            if (kv.size == 2) {
                val v = kv[1].trim().toLongOrNull() ?: return@forEach
                when (kv[0].trim().lowercase()) {
                    "upload" -> up = v
                    "download" -> down = v
                    "total" -> total = v
                    "expire" -> expire = v
                }
            }
        }

        val interval = header("profile-update-interval")?.toIntOrNull() ?: sub.updateIntervalHours
        return sub.copy(
            title = title,
            uploadBytes = up,
            downloadBytes = down,
            totalBytes = total,
            expireEpochSec = expire,
            updateIntervalHours = interval.coerceAtLeast(0),
            lastUpdatedEpochSec = System.currentTimeMillis() / 1000L,
            etag = header("etag"),
            lastModified = header("last-modified"),
        )
    }

    private fun readLimitedUtf8(conn: HttpURLConnection): String? {
        conn.inputStream.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > MAX_BODY_BYTES) return null
                out.write(buf, 0, n)
            }
            return out.toString(Charsets.UTF_8.name())
        }
    }

    @SuppressLint("HardwareIds")
    private fun readOptionalHwid(context: Context): String {
        return try {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID).orEmpty()
        } catch (_: Exception) {
            ""
        }
    }
}
