package io.github.nikolaevichsmor.avel.model

data class VlessNode(
    val id: String,
    val name: String,
    val address: String,
    val port: Int,
    val uuid: String,
    val encryption: String = "none",
    val flow: String = "",
    val network: String = "tcp",
    val security: String = "none",
    val sni: String = "",
    val fingerprint: String = "",
    val publicKey: String = "",
    val shortId: String = "",
    val spiderX: String = "",
    val alpn: List<String> = emptyList(),
    val path: String = "",
    val host: String = "",
    val mode: String = "",
    val extraJson: String = "",
    val rawUri: String = "",
    val sourceSubId: String? = null,
    val lastTcpPingMs: Int? = null,
    val lastRealPingMs: Long? = null,
    val lastTcpPingFailed: Boolean = false,
    val lastRealPingFailed: Boolean = false,
    val lastPingSource: String? = null,
) {
    fun transportSummary(): String {
        val enc = if (encryption.isNotBlank() && encryption != "none") " + mlkem" else ""
        return "${network}/${security}$enc"
    }

    /** Returns (sourceLabel, valueText, isError) for the most recent probe (or fallback by mode). */
    fun displayLatency(preferReal: Boolean): Triple<String, String, Boolean> {
        fun tcpDisplay(): Triple<String, String, Boolean>? = when {
            lastTcpPingMs != null -> Triple("TCP", "$lastTcpPingMs ms", false)
            lastTcpPingFailed -> Triple("TCP", "Timeout", true)
            else -> null
        }
        fun realDisplay(): Triple<String, String, Boolean>? = when {
            lastRealPingMs != null -> Triple("Real", "$lastRealPingMs ms", false)
            lastRealPingFailed -> Triple("Real", "Timeout", true)
            else -> null
        }
        return when (lastPingSource) {
            "tcp" -> tcpDisplay() ?: realDisplay()
            "real" -> realDisplay() ?: tcpDisplay()
            else -> if (preferReal) {
                realDisplay() ?: tcpDisplay()
            } else {
                tcpDisplay() ?: realDisplay()
            }
        } ?: Triple("Latency", "—", false)
    }

    fun displayLatencySortMs(preferReal: Boolean): Long? = when (lastPingSource) {
        "tcp" -> lastTcpPingMs?.toLong() ?: if (lastTcpPingFailed) null else lastRealPingMs
        "real" -> lastRealPingMs ?: if (lastRealPingFailed) null else lastTcpPingMs?.toLong()
        else -> if (preferReal) {
            lastRealPingMs ?: lastTcpPingMs?.toLong()
        } else {
            lastTcpPingMs?.toLong() ?: lastRealPingMs
        }
    }
}

data class Subscription(
    val id: String,
    val url: String,
    val title: String = "",
    val uploadBytes: Long = 0L,
    val downloadBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val expireEpochSec: Long = 0L,
    val updateIntervalHours: Int = 0,
    val lastUpdatedEpochSec: Long = 0L,
    val sendHwid: Boolean = false,
    val etag: String? = null,
    val lastModified: String? = null,
)

enum class RoutingMode(val storageKey: String, val label: String) {
    GLOBAL("global", "Global"),
    BYPASS_RU("bypass_ru", "Bypass RU"),
    CUSTOM("custom", "Custom rules");

    companion object {
        fun fromStorage(raw: String?): RoutingMode =
            entries.firstOrNull { it.storageKey == raw } ?: GLOBAL
    }
}

enum class PerAppMode(val storageKey: String, val label: String) {
    ALL("all", "All apps"),
    BYPASS("bypass", "Bypass selected"),
    ONLY("only", "Only selected");

    companion object {
        fun fromStorage(raw: String?): PerAppMode =
            entries.firstOrNull { it.storageKey == raw } ?: ALL
    }
}

enum class ThemeMode(val storageKey: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun fromStorage(raw: String?): ThemeMode =
            entries.firstOrNull { it.storageKey == raw } ?: SYSTEM
    }
}

enum class Ipv6Mode(val storageKey: String, val label: String) {
    IGNORE("ignore", "Ignore"),
    BLOCK("block", "Block"),
    TUNNEL("tunnel", "Tunnel");

    companion object {
        fun fromStorage(raw: String?): Ipv6Mode =
            entries.firstOrNull { it.storageKey == raw } ?: BLOCK
    }
}

enum class DomainStrategyMode(val storageKey: String, val label: String) {
    AS_IS("AsIs", "AsIs"),
    IP_IF_NON_MATCH("IPIfNonMatch", "IPIfNonMatch");

    companion object {
        fun fromStorage(raw: String?): DomainStrategyMode =
            entries.firstOrNull { it.storageKey == raw } ?: AS_IS
    }
}

data class CustomRouteRule(
    val id: String,
    val pattern: String = "",
    val target: String, // "block" | "direct" | "proxy" | "node:<nodeId>"
    val enabled: Boolean = true,
    // Nullable for Gson compatibility with existing encrypted state files.
    val packages: List<String>? = null,
) {
    val effectivePackages: List<String> get() = packages.orEmpty()

    companion object {
        const val TARGET_BLOCK = "block"
        const val TARGET_DIRECT = "direct"
        const val TARGET_PROXY = "proxy"
        const val TARGET_NODE_PREFIX = "node:"

        fun nodeTarget(nodeId: String): String = "$TARGET_NODE_PREFIX$nodeId"
    }
}

data class AppSettings(
    val blockQuic: Boolean = true,
    val mtu: Int = 1500,
    val dnsServer: String = "1.1.1.1",
    val useRealPing: Boolean = false,
    val sortByLatency: Boolean = false,
    val collapsedSubIds: List<String>? = null,
    // Nullable for Gson compatibility with existing encrypted state files (missing Boolean -> false).
    val bypassLan: Boolean? = null,
    val bypassRu: Boolean? = null,
    val routingMode: String? = null,
    val customRules: List<CustomRouteRule>? = null,
    val customBlockRules: String? = null,
    val customDirectRules: String? = null,
    val customProxyRules: String? = null,
    val adBlockEnabled: Boolean = false,
    val adBlockDns: String? = null,
    val splitRuDns: Boolean? = null,
    val ipv6Mode: String? = null,
    val domainStrategy: String? = null,
    val perAppMode: String? = null,
    val perAppPackages: List<String>? = null,
    // Subscriptions
    val subAutoUpdate: Boolean? = null,
    val subUpdateIntervalHours: Int? = null, // 0 = use server header (fallback 24h)
    val subWifiOnly: Boolean? = null,
    val defaultSendHwid: Boolean? = null,
    // Appearance
    val themeMode: String? = null,
    val amoledBlack: Boolean? = null,
    val dynamicColor: Boolean? = null,
    // Ping
    val pingProbeUrl: String? = null,
    val tcpPingTimeoutMs: Int? = null,
    // Connection (item 5.1 only)
    val reconnectOnNetworkChange: Boolean? = null,
    // Diagnostics
    val debugLogEnabled: Boolean? = null,
    // App updates
    val appAutoUpdateCheck: Boolean? = null,
    val lastAppUpdateCheckEpochSec: Long? = null,
    val skippedUpdateVersionCode: Int? = null,
) {
    val isBypassLanEnabled: Boolean get() = bypassLan ?: true
    val isBypassRuEnabled: Boolean get() = bypassRu ?: (routingMode == RoutingMode.BYPASS_RU.storageKey)
    val effectiveRoutingMode: RoutingMode get() = RoutingMode.fromStorage(routingMode)
    val effectivePerAppMode: PerAppMode get() = PerAppMode.fromStorage(perAppMode)
    val effectivePerAppPackages: Set<String> get() = perAppPackages.orEmpty().toSet()
    val effectiveCustomBlockRules: String get() = customBlockRules.orEmpty()
    val effectiveCustomDirectRules: String get() = customDirectRules.orEmpty()
    val effectiveCustomProxyRules: String get() = customProxyRules.orEmpty()
    val effectiveAdBlockDns: String get() = adBlockDns?.trim()?.takeIf { it.isNotEmpty() } ?: "94.140.14.14"
    val isSplitRuDnsEnabled: Boolean get() = splitRuDns ?: false
    val effectiveIpv6Mode: Ipv6Mode get() = Ipv6Mode.fromStorage(ipv6Mode)
    val effectiveDomainStrategy: DomainStrategyMode get() = DomainStrategyMode.fromStorage(domainStrategy)
    val isSubAutoUpdateEnabled: Boolean get() = subAutoUpdate ?: false
    val effectiveSubUpdateIntervalHours: Int get() = (subUpdateIntervalHours ?: 0).let { if (it in listOf(0, 6, 12, 24)) it else 0 }
    val isSubWifiOnly: Boolean get() = subWifiOnly ?: true
    val isDefaultSendHwid: Boolean get() = defaultSendHwid ?: false
    val effectiveThemeMode: ThemeMode get() = ThemeMode.fromStorage(themeMode)
    val isAmoledBlack: Boolean get() = amoledBlack ?: false
    val isDynamicColor: Boolean get() = dynamicColor ?: true
    val effectivePingProbeUrl: String get() = pingProbeUrl?.trim()?.takeIf { it.startsWith("https://", ignoreCase = true) } ?: "https://www.gstatic.com/generate_204"
    val effectiveTcpPingTimeoutMs: Int get() = (tcpPingTimeoutMs ?: 2500).coerceIn(500, 10_000)
    val isReconnectOnNetworkChange: Boolean get() = reconnectOnNetworkChange ?: false
    val isDebugLogEnabled: Boolean get() = debugLogEnabled ?: false
    val isAppAutoUpdateCheckEnabled: Boolean get() = appAutoUpdateCheck ?: true
    val effectiveLastAppUpdateCheckEpochSec: Long get() = lastAppUpdateCheckEpochSec ?: 0L
    val effectiveSkippedUpdateVersionCode: Int get() = skippedUpdateVersionCode ?: 0

    fun effectiveCustomRules(): List<CustomRouteRule> {
        if (customRules != null) return customRules
        // One-way seamless view of legacy string rule fields from earlier 0.3.0 builds.
        val migrated = mutableListOf<CustomRouteRule>()
        fun addLegacy(raw: String?, target: String, prefix: String) {
            val cleaned = raw.orEmpty().trim()
            if (cleaned.isNotEmpty()) {
                migrated.add(CustomRouteRule(id = "legacy_$prefix", pattern = cleaned, target = target))
            }
        }
        addLegacy(customBlockRules, CustomRouteRule.TARGET_BLOCK, "block")
        addLegacy(customDirectRules, CustomRouteRule.TARGET_DIRECT, "direct")
        addLegacy(customProxyRules, CustomRouteRule.TARGET_PROXY, "proxy")
        return migrated
    }
}

data class AppState(
    val nodes: List<VlessNode> = emptyList(),
    val subscriptions: List<Subscription> = emptyList(),
    val selectedNodeId: String? = null,
    val settings: AppSettings = AppSettings(),
) {
    val selectedNode: VlessNode?
        get() = nodes.firstOrNull { it.id == selectedNodeId } ?: nodes.firstOrNull()
}
