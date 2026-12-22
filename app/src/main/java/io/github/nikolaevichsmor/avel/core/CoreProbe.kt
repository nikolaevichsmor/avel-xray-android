package io.github.nikolaevichsmor.avel.core

import android.os.SystemClock
import io.github.nikolaevichsmor.avel.model.VlessNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import libv2ray.Libv2ray
import java.net.InetSocketAddress
import java.net.Socket

object CoreProbe {
    const val DEFAULT_PROBE_URL = "https://www.gstatic.com/generate_204"
    const val CLOUDFLARE_PROBE_URL = "https://cp.cloudflare.com/generate_204"
    const val FIREFOX_PROBE_URL = "https://detectportal.firefox.com/success.txt"
    const val DEFAULT_TCP_TIMEOUT_MS = 2500

    suspend fun tcpPingMs(
        host: String,
        port: Int,
        timeoutMs: Int = DEFAULT_TCP_TIMEOUT_MS,
    ): Int? = withContext(Dispatchers.IO) {
        val bounded = timeoutMs.coerceIn(500, 10_000)
        val socket = Socket()
        try {
            withTimeoutOrNull(bounded + 500L) {
                val start = SystemClock.elapsedRealtime()
                socket.connect(InetSocketAddress(host, port), bounded)
                (SystemClock.elapsedRealtime() - start).toInt().coerceAtLeast(1)
            }
        } catch (_: Exception) {
            null
        } finally {
            try {
                socket.close()
            } catch (_: Exception) {
            }
        }
    }

    suspend fun realDelayMs(node: VlessNode, url: String = DEFAULT_PROBE_URL): Long? = withContext(Dispatchers.IO) {
        try {
            val safeUrl = url.trim().takeIf { it.startsWith("https://", ignoreCase = true) } ?: DEFAULT_PROBE_URL
            val cfg = XrayConfigBuilder.buildProbeConfig(node)
            val delay = Libv2ray.measureOutboundDelay(cfg, safeUrl)
            if (delay >= 0L) delay else null
        } catch (_: Exception) {
            null
        }
    }
}
