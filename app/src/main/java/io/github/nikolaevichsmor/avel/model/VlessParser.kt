package io.github.nikolaevichsmor.avel.model

import com.google.gson.JsonParser
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

object VlessParser {
    private val SUPPORTED_NETWORKS = setOf("tcp", "xhttp")

    fun unsupportedTransport(raw: String): String? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("vless://", ignoreCase = true)) return null
        val rest = trimmed.substring(8)
        val withoutFragment = rest.substringBefore('#')
        val qIdx = withoutFragment.indexOf('?')
        if (qIdx < 0) return null
        val params = parseQuery(withoutFragment.substring(qIdx + 1))
        val rawNet = (params["type"] ?: "tcp").lowercase()
        val normalized = if (rawNet == "raw") "tcp" else rawNet
        return if (normalized !in SUPPORTED_NETWORKS) rawNet else null
    }

    fun parseUri(raw: String, sourceSubId: String? = null): VlessNode? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("vless://", ignoreCase = true)) return null

        val rest = trimmed.substring(8)
        val hashIdx = rest.indexOf('#')
        val withoutFragment = if (hashIdx >= 0) rest.substring(0, hashIdx) else rest
        val fragment = if (hashIdx >= 0) percentDecode(rest.substring(hashIdx + 1)) else ""

        val qIdx = withoutFragment.indexOf('?')
        val authority = if (qIdx >= 0) withoutFragment.substring(0, qIdx) else withoutFragment
        val query = if (qIdx >= 0) withoutFragment.substring(qIdx + 1) else ""

        val atIdx = authority.lastIndexOf('@')
        if (atIdx <= 0 || atIdx == authority.lastIndex) return null
        val uuid = percentDecode(authority.substring(0, atIdx)).trim()
        if (uuid.isEmpty()) return null

        val hostPort = authority.substring(atIdx + 1)
        val (host, port) = parseHostPort(hostPort) ?: return null
        if (host.isEmpty() || port !in 1..65535) return null

        val params = parseQuery(query)
        val rawNet = (params["type"] ?: "tcp").lowercase()
        val network = if (rawNet == "raw") "tcp" else rawNet
        if (network !in SUPPORTED_NETWORKS) return null
        val security = (params["security"] ?: "none").lowercase()
        val encryption = params["encryption"]?.ifBlank { "none" } ?: "none"
        val flow = if (network == "tcp") params["flow"].orEmpty() else ""
        val alpn = params["alpn"]
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
        val extraRaw = params["extra"].orEmpty().trim()
        val extraValid = if (extraRaw.isNotEmpty()) {
            try {
                if (JsonParser.parseString(extraRaw).isJsonObject) extraRaw else ""
            } catch (_: Exception) {
                ""
            }
        } else {
            ""
        }

        val name = fragment.ifBlank { "$host:$port" }
        val id = stableId(
            subId = sourceSubId,
            uuid = uuid,
            host = host,
            port = port,
            network = network,
            security = security,
            sni = params["sni"].orEmpty(),
            path = params["path"].orEmpty(),
            headerHost = params["host"].orEmpty(),
            mode = params["mode"].orEmpty(),
        )

        return VlessNode(
            id = id,
            name = name,
            address = host,
            port = port,
            uuid = uuid,
            encryption = encryption,
            flow = flow,
            network = network,
            security = security,
            sni = params["sni"].orEmpty(),
            fingerprint = params["fp"].orEmpty(),
            publicKey = params["pbk"].orEmpty(),
            shortId = params["sid"].orEmpty(),
            spiderX = params["spx"].orEmpty(),
            alpn = alpn,
            path = params["path"].orEmpty(),
            host = params["host"].orEmpty(),
            mode = params["mode"].orEmpty(),
            extraJson = extraValid,
            rawUri = trimmed,
            sourceSubId = sourceSubId,
        )
    }

    fun parseList(text: String, sourceSubId: String? = null): List<VlessNode> {
        val out = mutableListOf<VlessNode>()
        val seen = mutableSetOf<String>()
        for (line in text.lineSequence()) {
            val node = parseUri(line, sourceSubId) ?: continue
            if (seen.add(node.id)) {
                out.add(node)
            }
        }
        return out
    }

    private fun parseHostPort(hostPort: String): Pair<String, Int>? {
        return if (hostPort.startsWith("[")) {
            val close = hostPort.indexOf(']')
            if (close < 0) return null
            val host = hostPort.substring(1, close)
            val tail = hostPort.substring(close + 1)
            if (!tail.startsWith(":")) return null
            val port = tail.substring(1).toIntOrNull() ?: return null
            host to port
        } else {
            val colon = hostPort.lastIndexOf(':')
            if (colon <= 0 || colon == hostPort.lastIndex) return null
            val host = hostPort.substring(0, colon).trim()
            val port = hostPort.substring(colon + 1).trim().toIntOrNull() ?: return null
            host to port
        }
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        for (part in query.split('&')) {
            if (part.isEmpty()) continue
            val eq = part.indexOf('=')
            val key = if (eq >= 0) percentDecode(part.substring(0, eq)).lowercase() else percentDecode(part).lowercase()
            val value = if (eq >= 0) percentDecode(part.substring(eq + 1)) else ""
            if (key.isNotEmpty()) {
                map[key] = value
            }
        }
        return map
    }

    /** RFC 3986 percent-decoding: preserves literal '+' inside base64 keys/params. */
    fun percentDecode(input: String): String {
        if (!input.contains('%')) return input
        val out = ByteArrayOutputStream(input.length)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '%' && i + 2 < input.length) {
                val hi = input[i + 1].digitToIntOrNull(16)
                val lo = input[i + 2].digitToIntOrNull(16)
                if (hi != null && lo != null) {
                    out.write((hi shl 4) or lo)
                    i += 3
                    continue
                }
            }
            val bytes = ch.toString().toByteArray(Charsets.UTF_8)
            out.write(bytes)
            i += 1
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun stableId(
        subId: String?,
        uuid: String,
        host: String,
        port: Int,
        network: String,
        security: String,
        sni: String,
        path: String,
        headerHost: String,
        mode: String,
    ): String {
        val raw = listOf(subId.orEmpty(), uuid, host, port.toString(), network, security, sni, path, headerHost, mode).joinToString("|")
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }
}
