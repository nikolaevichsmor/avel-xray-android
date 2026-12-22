package io.github.nikolaevichsmor.avel.model

import io.github.nikolaevichsmor.avel.core.XrayConfigBuilder
import java.net.URI

sealed interface DeepLinkTarget {
    data class SubscriptionUrl(
        val url: String,
        val host: String,
        val title: String? = null,
    ) : DeepLinkTarget

    data class VlessLink(
        val rawUri: String,
        val nodeName: String,
        val host: String,
    ) : DeepLinkTarget
}

object DeepLinkParser {
    private val ALLOWED_ACTIONS = setOf("import", "add", "install-config")

    fun parse(raw: String?): DeepLinkTarget? {
        val input = raw?.trim().orEmpty()
        if (!input.startsWith("avel://", ignoreCase = true)) return null

        val rest = input.substring(7)
        val slashIdx = rest.indexOf('/')
        val qIdx = rest.indexOf('?')
        val actionEnd = when {
            slashIdx >= 0 && qIdx >= 0 -> minOf(slashIdx, qIdx)
            slashIdx >= 0 -> slashIdx
            qIdx >= 0 -> qIdx
            else -> rest.length
        }
        val action = rest.substring(0, actionEnd).lowercase()
        if (action !in ALLOWED_ACTIONS) return null

        // Format: avel://import/https://... or avel://add/vless://...
        if (slashIdx >= 0 && (qIdx < 0 || slashIdx < qIdx)) {
            val payload = rest.substring(slashIdx + 1).trim()
            if (payload.isEmpty()) return null
            val candidate = if (payload.startsWith("https://", ignoreCase = true) ||
                payload.startsWith("vless://", ignoreCase = true)
            ) {
                payload
            } else {
                VlessParser.percentDecode(payload).trim()
            }
            return toTarget(candidate, title = null)
        }

        // Format: avel://import?url=...&name=... or avel://install-config?url=...
        if (qIdx >= 0) {
            val query = rest.substring(qIdx + 1).substringBefore('#')
            val params = LinkedHashMap<String, String>()
            for (part in query.split('&')) {
                if (part.isEmpty()) continue
                val eq = part.indexOf('=')
                val k = if (eq >= 0) VlessParser.percentDecode(part.substring(0, eq)).lowercase() else VlessParser.percentDecode(part).lowercase()
                val v = if (eq >= 0) VlessParser.percentDecode(part.substring(eq + 1)) else ""
                if (k.isNotEmpty()) params[k] = v
            }
            val urlParam = params["url"]?.trim().orEmpty()
            if (urlParam.isEmpty()) return null
            val titleParam = params["name"]?.trim()?.takeIf { it.isNotEmpty() }
            return toTarget(urlParam, title = titleParam)
        }

        return null
    }

    private fun toTarget(candidate: String, title: String?): DeepLinkTarget? {
        if (XrayConfigBuilder.isValidHttpsUrl(candidate)) {
            val host = try {
                URI(candidate).host.orEmpty()
            } catch (_: Exception) {
                return null
            }
            if (host.isBlank()) return null
            return DeepLinkTarget.SubscriptionUrl(url = candidate, host = host, title = title)
        }
        if (candidate.startsWith("vless://", ignoreCase = true)) {
            val node = VlessParser.parseUri(candidate) ?: return null
            return DeepLinkTarget.VlessLink(rawUri = candidate, nodeName = node.name, host = node.address)
        }
        return null
    }
}
