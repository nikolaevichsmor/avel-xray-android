package io.github.nikolaevichsmor.avel.core

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import io.github.nikolaevichsmor.avel.model.CustomRouteRule
import io.github.nikolaevichsmor.avel.model.DomainStrategyMode
import io.github.nikolaevichsmor.avel.model.Ipv6Mode
import io.github.nikolaevichsmor.avel.model.VlessNode
import java.net.InetAddress
import java.net.URI

object XrayConfigBuilder {
    const val VPN_IPV4_CLIENT = "10.77.77.1"
    const val VPN_IPV4_PREFIX = 30
    const val VPN_IPV6_CLIENT = "fdfe:dcba:9876::1"
    const val VPN_IPV6_PREFIX = 126
    const val DEFAULT_DNS = "1.1.1.1"
    const val ADBLOCK_DNS = "94.140.14.14"
    const val RU_DIRECT_DNS = "77.88.8.8"

    private val LAN_CIDRS_V4 = listOf(
        "10.0.0.0/8",
        "127.0.0.0/8",
        "169.254.0.0/16",
        "172.16.0.0/12",
        "192.168.0.0/16",
        "224.0.0.0/4",
        "240.0.0.0/4",
    )
    private val LAN_CIDRS_V6 = listOf(
        "::1/128",
        "fc00::/7",
        "fe80::/10",
    )

    // Compact Zero-Geo RU TLD + major non-.ru service list (no geoip.dat / geosite.dat).
    private val RU_DOMAINS = listOf(
        "domain:ru",
        "domain:su",
        "domain:xn--p1ai",
        "domain:yandex.com",
        "domain:yandex.net",
        "domain:yastatic.net",
        "domain:vk.com",
        "domain:vk.me",
        "domain:vk.cc",
        "domain:userapi.com",
        "domain:vk-cdn.net",
        "domain:mycdn.me",
        "domain:ozon.com",
        "domain:wbstatic.net",
        "domain:2gis.com",
        "domain:avito.st",
        "domain:mradx.net",
    )

    private val DOMAIN_LABEL_REGEX = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$")
    private val IPV4_LITERAL_REGEX = Regex("^\\d{1,3}(?:\\.\\d{1,3}){3}$")
    private val XRAY_PREFIXES = listOf("domain:", "full:", "keyword:", "regexp:")

    private val GSON = GsonBuilder().disableHtmlEscaping().create()

    data class ParsedRules(
        val domains: List<String> = emptyList(),
        val ips: List<String> = emptyList(),
        val invalidLines: List<String> = emptyList(),
        val geoLines: List<String> = emptyList(),
    ) {
        val count: Int get() = domains.size + ips.size
        val hasErrors: Boolean get() = invalidLines.isNotEmpty() || geoLines.isNotEmpty()
    }

    fun effectiveDnsServer(
        dnsServer: String,
        adBlockEnabled: Boolean,
        adBlockDns: String = ADBLOCK_DNS,
    ): String {
        if (adBlockEnabled) {
            val cleanAd = adBlockDns.trim()
            return if (isValidIpLiteral(cleanAd)) cleanAd else ADBLOCK_DNS
        }
        val clean = dnsServer.trim()
        return if (isValidIpLiteral(clean)) clean else DEFAULT_DNS
    }

    fun isValidHttpsUrl(raw: String): Boolean {
        val s = raw.trim()
        if (!s.startsWith("https://", ignoreCase = true) || s.any { it.isWhitespace() || it.isISOControl() }) {
            return false
        }
        return try {
            val uri = URI(s)
            uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    fun isValidIpLiteral(raw: String): Boolean {
        val s = raw.trim()
        if (s.isEmpty()) return false
        if (IPV4_LITERAL_REGEX.matches(s)) {
            return s.split('.').all { part ->
                val v = part.toIntOrNull() ?: return@all false
                v in 0..255
            }
        }
        if (':' !in s || s.any { !it.isDigit() && it !in 'a'..'f' && it !in 'A'..'F' && it != ':' && it != '.' }) {
            return false
        }
        return try {
            InetAddress.getByName(s)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun isValidIpOrCidr(raw: String): Boolean {
        val parts = raw.split('/')
        if (parts.size > 2) return false
        val ipPart = parts[0]
        if (!isValidIpLiteral(ipPart)) return false
        if (parts.size == 1) return true
        val prefix = parts[1].toIntOrNull() ?: return false
        val maxPrefix = if (':' in ipPart) 128 else 32
        return prefix in 0..maxPrefix
    }

    fun parseRuleEntries(raw: String): ParsedRules {
        val domains = LinkedHashSet<String>()
        val ips = LinkedHashSet<String>()
        val invalid = mutableListOf<String>()
        val geo = mutableListOf<String>()

        raw.lineSequence().forEach { originalLine ->
            val trimmed = originalLine.substringBefore('#').trim()
            if (trimmed.isEmpty()) return@forEach

            trimmed.split(',').forEach { tokenRaw ->
                val token = tokenRaw.trim()
                if (token.isEmpty()) return@forEach
                val lower = token.lowercase()
                when {
                    lower.startsWith("geoip:") || lower.startsWith("geosite:") -> geo.add(token)
                    XRAY_PREFIXES.any { lower.startsWith(it) } -> {
                        val value = token.substringAfter(':').trim()
                        if (value.isEmpty()) invalid.add(token) else domains.add(token)
                    }
                    isValidIpOrCidr(token) -> ips.add(token)
                    else -> {
                        val bare = lower.removePrefix("*.").removePrefix(".")
                        if (DOMAIN_LABEL_REGEX.matches(bare)) {
                            domains.add("domain:$bare")
                        } else {
                            invalid.add(token)
                        }
                    }
                }
            }
        }
        return ParsedRules(
            domains = domains.toList(),
            ips = ips.toList(),
            invalidLines = invalid,
            geoLines = geo,
        )
    }

    fun buildTunnelConfig(
        node: VlessNode,
        blockQuic: Boolean,
        mtu: Int,
        bypassLan: Boolean = true,
        bypassRu: Boolean = false,
        customRules: List<CustomRouteRule> = emptyList(),
        allNodes: List<VlessNode> = emptyList(),
        appUids: Map<String, Int> = emptyMap(),
        ipv6Mode: Ipv6Mode = Ipv6Mode.BLOCK,
        domainStrategy: DomainStrategyMode = DomainStrategyMode.AS_IS,
        effectiveDns: String = DEFAULT_DNS,
        splitRuDns: Boolean = false,
        debugLogEnabled: Boolean = false,
    ): String {
        val nodeById = allNodes.associateBy { it.id }
        val extraOutbounds = LinkedHashMap<String, VlessNode>()
        customRules.forEach { rule ->
            if (!rule.enabled || !rule.target.startsWith(CustomRouteRule.TARGET_NODE_PREFIX)) return@forEach
            val targetId = rule.target.removePrefix(CustomRouteRule.TARGET_NODE_PREFIX)
            if (targetId == node.id) return@forEach
            val targetNode = nodeById[targetId] ?: return@forEach
            val tag = outboundTagForNode(targetNode.id)
            extraOutbounds.putIfAbsent(tag, targetNode)
        }

        val root = JsonObject()
        // access="none" prevents logging every destination IP to Android logcat and cuts CPU/I/O overhead.
        root.add("log", JsonObject().apply {
            addProperty("access", "none")
            addProperty("error", "")
            addProperty("loglevel", if (debugLogEnabled) "debug" else "warning")
        })

        if (splitRuDns) {
            val safeFallbackDns = effectiveDns.trim().takeIf { isValidIpLiteral(it) } ?: DEFAULT_DNS
            root.add("dns", JsonObject().apply {
                addProperty("queryStrategy", if (ipv6Mode == Ipv6Mode.TUNNEL) "UseIP" else "UseIPv4")
                add("servers", JsonArray().apply {
                    add(JsonObject().apply {
                        addProperty("address", RU_DIRECT_DNS)
                        add("domains", JsonArray().apply { RU_DOMAINS.forEach { add(it) } })
                        addProperty("skipFallback", true)
                    })
                    add(safeFallbackDns)
                })
            })
        }

        root.add("inbounds", JsonArray().apply {
            add(JsonObject().apply {
                addProperty("tag", "tun-in")
                addProperty("protocol", "tun")
                add("settings", JsonObject().apply {
                    addProperty("name", "xray0")
                    addProperty("MTU", mtu.coerceAtLeast(1400))
                    addProperty("userLevel", 0)
                })
                add("sniffing", buildSniffing())
            })
        })
        root.add("outbounds", buildOutbounds(node, extraOutbounds, includeDnsOut = splitRuDns))
        root.add(
            "routing",
            buildRouting(
                activeNodeId = node.id,
                blockQuic = blockQuic,
                bypassLan = bypassLan,
                bypassRu = bypassRu,
                customRules = customRules,
                nodeById = nodeById,
                appUids = appUids,
                ipv6Mode = ipv6Mode,
                domainStrategy = domainStrategy,
                splitRuDns = splitRuDns,
            ),
        )
        return GSON.toJson(root)
    }

    fun outboundTagForNode(nodeId: String): String =
        "node_" + nodeId.replace(Regex("[^a-zA-Z0-9_-]"), "_")

    /** Probe config with no inbound listener (used by Libv2ray.measureOutboundDelay). */
    fun buildProbeConfig(node: VlessNode): String {
        val root = JsonObject()
        root.add("log", JsonObject().apply {
            addProperty("access", "none")
            addProperty("loglevel", "none")
        })
        root.add("outbounds", JsonArray().apply {
            add(buildVlessOutbound(node))
        })
        return GSON.toJson(root)
    }

    private fun buildSniffing(): JsonObject = JsonObject().apply {
        addProperty("enabled", true)
        add("destOverride", JsonArray().apply {
            add("http")
            add("tls")
            add("quic")
        })
        addProperty("routeOnly", true)
    }

    private fun buildOutbounds(
        node: VlessNode,
        extraOutbounds: Map<String, VlessNode>,
        includeDnsOut: Boolean = false,
    ): JsonArray = JsonArray().apply {
        add(buildVlessOutbound(node, tag = "proxy"))
        add(JsonObject().apply {
            addProperty("tag", "direct")
            addProperty("protocol", "freedom")
        })
        add(JsonObject().apply {
            addProperty("tag", "block")
            addProperty("protocol", "blackhole")
        })
        if (includeDnsOut) {
            add(JsonObject().apply {
                addProperty("tag", "dns-out")
                addProperty("protocol", "dns")
            })
        }
        extraOutbounds.forEach { (tag, extraNode) ->
            add(buildVlessOutbound(extraNode, tag = tag))
        }
    }

    private fun buildVlessOutbound(node: VlessNode, tag: String = "proxy"): JsonObject = JsonObject().apply {
        addProperty("tag", tag)
        addProperty("protocol", "vless")
        add("settings", JsonObject().apply {
            add("vnext", JsonArray().apply {
                add(JsonObject().apply {
                    addProperty("address", node.address)
                    addProperty("port", node.port)
                    add("users", JsonArray().apply {
                        add(JsonObject().apply {
                            addProperty("id", node.uuid)
                            addProperty("encryption", node.encryption.ifBlank { "none" })
                            if ((node.network == "tcp" || node.network == "raw") && node.flow.isNotBlank()) {
                                addProperty("flow", node.flow)
                            }
                        })
                    })
                })
            })
        })
        add("streamSettings", buildStreamSettings(node))
    }

    private fun buildStreamSettings(node: VlessNode): JsonObject = JsonObject().apply {
        addProperty("network", node.network)
        addProperty("security", node.security)

        when (node.security) {
            "reality" -> add("realitySettings", JsonObject().apply {
                if (node.sni.isNotBlank()) addProperty("serverName", node.sni)
                addProperty("fingerprint", node.fingerprint.ifBlank { "firefox" })
                if (node.publicKey.isNotBlank()) addProperty("publicKey", node.publicKey)
                if (node.shortId.isNotBlank()) addProperty("shortId", node.shortId)
                addProperty("spiderX", node.spiderX.ifBlank { "/" })
            })

            "tls" -> add("tlsSettings", JsonObject().apply {
                if (node.sni.isNotBlank()) addProperty("serverName", node.sni)
                if (node.fingerprint.isNotBlank()) addProperty("fingerprint", node.fingerprint)
                if (node.alpn.isNotEmpty()) {
                    add("alpn", JsonArray().apply { node.alpn.forEach { add(it) } })
                }
                addProperty("allowInsecure", false)
            })
        }

        if (node.network == "xhttp") {
            add("xhttpSettings", JsonObject().apply {
                addProperty("path", node.path.ifBlank { "/" })
                if (node.host.isNotBlank()) addProperty("host", node.host)
                addProperty("mode", node.mode.ifBlank { "auto" })
                if (node.extraJson.isNotBlank()) {
                    try {
                        val el = JsonParser.parseString(node.extraJson)
                        if (el.isJsonObject) add("extra", el.asJsonObject)
                    } catch (_: Exception) {
                    }
                }
            })
        }

        add("sockopt", JsonObject().apply {
            addProperty("tcpFastOpen", true)
            addProperty("tcpNoDelay", true)
            addProperty("tcpKeepAliveIdle", 45)
            addProperty("tcpKeepAliveInterval", 15)
        })
    }

    /**
     * Composable Zero-Geo routing with fixed precedence:
     * Custom Block -> Bypass LAN -> Custom Direct -> Block QUIC ->
     * Custom Specific server -> Custom Active server -> Bypass RU -> Proxy.
     */
    private fun buildRouting(
        activeNodeId: String,
        blockQuic: Boolean,
        bypassLan: Boolean,
        bypassRu: Boolean,
        customRules: List<CustomRouteRule>,
        nodeById: Map<String, VlessNode>,
        appUids: Map<String, Int>,
        ipv6Mode: Ipv6Mode,
        domainStrategy: DomainStrategyMode,
        splitRuDns: Boolean,
    ): JsonObject = JsonObject().apply {
        val enabledRules = customRules.filter { it.enabled }
        addProperty("domainStrategy", domainStrategy.storageKey)
        add("rules", JsonArray().apply {
            enabledRules
                .filter { it.target == CustomRouteRule.TARGET_BLOCK }
                .forEach { addCustomRuleEntries(this, it, "block", appUids) }

            if (bypassLan) {
                val lanList = if (ipv6Mode == Ipv6Mode.IGNORE) LAN_CIDRS_V4 else LAN_CIDRS_V4 + LAN_CIDRS_V6
                add(ipRule(lanList, "direct"))
            }

            if (ipv6Mode == Ipv6Mode.BLOCK) {
                add(ipRule(listOf("::/0"), "block"))
            }

            enabledRules
                .filter { it.target == CustomRouteRule.TARGET_DIRECT }
                .forEach { addCustomRuleEntries(this, it, "direct", appUids) }

            if (splitRuDns) {
                // Scope hijack to tun-in so Xray's own internal DNS client does not loop.
                add(JsonObject().apply {
                    addProperty("type", "field")
                    add("inboundTag", JsonArray().apply { add("tun-in") })
                    addProperty("port", "53")
                    addProperty("outboundTag", "dns-out")
                })
                add(JsonObject().apply {
                    addProperty("type", "field")
                    add("ip", JsonArray().apply { add(RU_DIRECT_DNS) })
                    addProperty("port", "53")
                    addProperty("outboundTag", "direct")
                })
            }

            // Block QUIC before domain/app server overrides so video apps fall back to TCP/TLS.
            if (blockQuic) {
                add(JsonObject().apply {
                    addProperty("type", "field")
                    addProperty("network", "udp")
                    addProperty("port", "443")
                    addProperty("outboundTag", "block")
                })
            }

            enabledRules
                .filter { it.target.startsWith(CustomRouteRule.TARGET_NODE_PREFIX) }
                .forEach { rule ->
                    val targetId = rule.target.removePrefix(CustomRouteRule.TARGET_NODE_PREFIX)
                    val tag = when {
                        targetId == activeNodeId -> "proxy"
                        nodeById.containsKey(targetId) -> outboundTagForNode(targetId)
                        else -> return@forEach // Missing node falls through cleanly to default proxy.
                    }
                    addCustomRuleEntries(this, rule, tag, appUids)
                }

            enabledRules
                .filter { it.target == CustomRouteRule.TARGET_PROXY }
                .forEach { addCustomRuleEntries(this, it, "proxy", appUids) }

            if (bypassRu) {
                add(domainRule(RU_DOMAINS, "direct"))
            }

            add(JsonObject().apply {
                addProperty("type", "field")
                addProperty("network", "tcp,udp")
                addProperty("outboundTag", "proxy")
            })
        })
    }

    // Emit domains, IPs, and app UIDs as separate rules (OR semantics; Xray ANDs fields in one rule).
    private fun addCustomRuleEntries(
        target: JsonArray,
        rule: CustomRouteRule,
        outboundTag: String,
        appUids: Map<String, Int>,
    ) {
        val parsed = parseRuleEntries(rule.pattern)
        if (parsed.domains.isNotEmpty()) target.add(domainRule(parsed.domains, outboundTag))
        if (parsed.ips.isNotEmpty()) target.add(ipRule(parsed.ips, outboundTag))
        val uids = rule.effectivePackages
            .mapNotNull { appUids[it]?.takeIf { uid -> uid >= 0 }?.toString() }
            .distinct()
        if (uids.isNotEmpty()) target.add(processRule(uids, outboundTag))
    }

    private fun domainRule(domains: List<String>, outboundTag: String): JsonObject = JsonObject().apply {
        addProperty("type", "field")
        add("domain", JsonArray().apply { domains.forEach { add(it) } })
        addProperty("outboundTag", outboundTag)
    }

    private fun ipRule(ips: List<String>, outboundTag: String): JsonObject = JsonObject().apply {
        addProperty("type", "field")
        add("ip", JsonArray().apply { ips.forEach { add(it) } })
        addProperty("outboundTag", outboundTag)
    }

    private fun processRule(uids: List<String>, outboundTag: String): JsonObject = JsonObject().apply {
        addProperty("type", "field")
        add("process", JsonArray().apply { uids.forEach { add(it) } })
        addProperty("outboundTag", outboundTag)
    }
}
