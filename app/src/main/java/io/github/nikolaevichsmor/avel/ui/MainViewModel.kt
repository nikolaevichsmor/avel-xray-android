package io.github.nikolaevichsmor.avel.ui

import android.app.Application
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.Build
import android.os.Process
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.nikolaevichsmor.avel.AvelApp
import io.github.nikolaevichsmor.avel.BuildConfig
import io.github.nikolaevichsmor.avel.core.CoreProbe
import io.github.nikolaevichsmor.avel.core.DebugLogBuffer
import io.github.nikolaevichsmor.avel.core.XrayConfigBuilder
import io.github.nikolaevichsmor.avel.data.SubscriptionFetcher
import io.github.nikolaevichsmor.avel.model.AppState
import io.github.nikolaevichsmor.avel.model.CustomRouteRule
import io.github.nikolaevichsmor.avel.model.DeepLinkParser
import io.github.nikolaevichsmor.avel.model.DeepLinkTarget
import io.github.nikolaevichsmor.avel.model.DomainStrategyMode
import io.github.nikolaevichsmor.avel.model.Ipv6Mode
import io.github.nikolaevichsmor.avel.model.PerAppMode
import io.github.nikolaevichsmor.avel.model.Subscription
import io.github.nikolaevichsmor.avel.model.ThemeMode
import io.github.nikolaevichsmor.avel.model.VlessNode
import io.github.nikolaevichsmor.avel.model.VlessParser
import io.github.nikolaevichsmor.avel.update.AppUpdateInfo
import io.github.nikolaevichsmor.avel.update.AppUpdateManager
import io.github.nikolaevichsmor.avel.update.UpdateCheckResult
import io.github.nikolaevichsmor.avel.update.UpdateState
import java.util.UUID
import io.github.nikolaevichsmor.avel.service.AvelVpnService
import io.github.nikolaevichsmor.avel.service.TunnelPhase
import io.github.nikolaevichsmor.avel.service.TunnelSnapshot
import io.github.nikolaevichsmor.avel.service.TunnelState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import libv2ray.Libv2ray

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as AvelApp
    private val repo = app.repository

    val appState: StateFlow<AppState> = repo.state
    val tunnel: StateFlow<TunnelSnapshot> = TunnelState.snapshot

    private val _statusNote = MutableStateFlow("")
    val statusNote: StateFlow<String> = _statusNote.asStateFlow()

    private val _pingingNodeIds = MutableStateFlow<Set<String>>(emptySet())
    val pingingNodeIds: StateFlow<Set<String>> = _pingingNodeIds.asStateFlow()

    private val _isPingingAll = MutableStateFlow(false)
    val isPingingAll: StateFlow<Boolean> = _isPingingAll.asStateFlow()

    private val _isFindingBest = MutableStateFlow(false)
    val isFindingBest: StateFlow<Boolean> = _isFindingBest.asStateFlow()

    private val _refreshingSubIds = MutableStateFlow<Set<String>>(emptySet())
    val refreshingSubIds: StateFlow<Set<String>> = _refreshingSubIds.asStateFlow()

    private val _isRefreshingAll = MutableStateFlow(false)
    val isRefreshingAll: StateFlow<Boolean> = _isRefreshingAll.asStateFlow()

    private val _sessionSeconds = MutableStateFlow(0L)
    val sessionSeconds: StateFlow<Long> = _sessionSeconds.asStateFlow()

    private val _liveTraffic = MutableStateFlow(LiveTraffic())
    val liveTraffic: StateFlow<LiveTraffic> = _liveTraffic.asStateFlow()

    private val _rssMb = MutableStateFlow<Double?>(null)
    val rssMb: StateFlow<Double?> = _rssMb.asStateFlow()

    private val _pssMb = MutableStateFlow<Double?>(null)
    val pssMb: StateFlow<Double?> = _pssMb.asStateFlow()

    private val _subErrors = MutableStateFlow<Map<String, String>>(emptyMap())
    val subErrors: StateFlow<Map<String, String>> = _subErrors.asStateFlow()

    private val _needsReconnect = MutableStateFlow(false)
    val needsReconnect: StateFlow<Boolean> = _needsReconnect.asStateFlow()

    val storageLoadError: StateFlow<Boolean> = repo.storageLoadError

    private val _updateState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val updateState: StateFlow<UpdateState> = _updateState.asStateFlow()

    private val _pendingDeepLink = MutableStateFlow<DeepLinkTarget?>(null)
    val pendingDeepLink: StateFlow<DeepLinkTarget?> = _pendingDeepLink.asStateFlow()

    private var trafficSessionStartMs: Long? = null
    private var trafficBaseRx = 0L
    private var trafficBaseTx = 0L
    private var trafficPrevRx = 0L
    private var trafficPrevTx = 0L
    private var trafficPrevElapsedMs = 0L

    private var pingAllJob: Job? = null
    private var findBestJob: Job? = null
    private var updateCheckJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var lastAutoSubAttemptMs = 0L
    private var lastAutoUpdateErrorMs = 0L

    val coreVersion: String by lazy {
        try {
            Libv2ray.checkVersionX()
        } catch (e: Exception) {
            "unavailable: ${e.message}"
        }
    }

    val lastExitReason: String by lazy { TunnelState.readLastExitReason(app) }

    fun startVpn() {
        if (repo.current.selectedNode == null) {
            _statusNote.value = "Add and select a server first"
            return
        }
        _needsReconnect.value = false
        val intent = Intent(app, AvelVpnService::class.java).setAction(AvelVpnService.ACTION_START)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            app.startForegroundService(intent)
        } else {
            app.startService(intent)
        }
    }

    fun reconnectVpn() {
        if (repo.current.selectedNode == null) {
            _statusNote.value = "Add and select a server first"
            return
        }
        _needsReconnect.value = false
        val action = if (TunnelState.isActive) AvelVpnService.ACTION_SWITCH else AvelVpnService.ACTION_START
        val intent = Intent(app, AvelVpnService::class.java).setAction(action)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            app.startForegroundService(intent)
        } else {
            app.startService(intent)
        }
    }

    fun stopVpn() {
        _needsReconnect.value = false
        val intent = Intent(app, AvelVpnService::class.java).setAction(AvelVpnService.ACTION_STOP)
        try {
            app.startService(intent)
        } catch (_: Exception) {
        }
    }

    fun reportVpnPermissionDenied() {
        TunnelState.update {
            it.copy(
                phase = TunnelPhase.ERROR,
                message = "VPN permission denied. If the prompt does not open, check Always-on VPN in system settings.",
                connectedSinceElapsedMs = null,
            )
        }
    }

    fun selectNode(id: String, reconnectIfActive: Boolean = false) {
        val prevId = repo.current.selectedNode?.id
        repo.selectNode(id)
        if (reconnectIfActive && prevId != id && TunnelState.isActive) {
            val intent = Intent(app, AvelVpnService::class.java).setAction(AvelVpnService.ACTION_SWITCH)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                app.startForegroundService(intent)
            } else {
                app.startService(intent)
            }
            _statusNote.value = ""
        } else {
            _statusNote.value = "Server selected"
        }
    }

    fun removeNode(id: String) {
        repo.removeNode(id)
    }

    /** Auto-detects vless:// URI vs https:// subscription URL. Returns true only when accepted. */
    fun addSmartInput(raw: String, sendHwid: Boolean = false): Boolean {
        val clean = raw.replace("\r", "").replace("\n", "").trim()
        if (clean.isEmpty()) {
            _statusNote.value = "Input is empty"
            return false
        }
        if (clean.startsWith("https://", ignoreCase = true)) {
            val sub = repo.addOrGetSubscription(clean, sendHwid)
            _statusNote.value = "Subscription added, refreshing…"
            refreshSubscription(sub.id)
            return true
        }
        if (clean.startsWith("http://", ignoreCase = true)) {
            _statusNote.value = "Only HTTPS subscription URLs are allowed"
            return false
        }
        val node = VlessParser.parseUri(clean)
        if (node == null) {
            val badTransport = VlessParser.unsupportedTransport(clean)
            _statusNote.value = if (badTransport != null) {
                "Transport '$badTransport' is not supported yet (VLESS TCP/XHTTP only)"
            } else {
                "Expected a vless:// link or https:// subscription URL"
            }
            return false
        }
        repo.addManualNode(node)
        _statusNote.value = "Added: ${node.name}"
        return true
    }

    fun handleIncomingDeepLink(rawUri: String?) {
        if (rawUri.isNullOrBlank()) return
        val parsed = DeepLinkParser.parse(rawUri)
        if (parsed == null) {
            _statusNote.value = "Unsupported or invalid avel:// link"
            return
        }
        _pendingDeepLink.value = parsed
    }

    fun confirmPendingDeepLink(sendHwid: Boolean): Boolean {
        val target = _pendingDeepLink.value ?: return false
        _pendingDeepLink.value = null
        return when (target) {
            is DeepLinkTarget.SubscriptionUrl -> addSmartInput(target.url, sendHwid = sendHwid)
            is DeepLinkTarget.VlessLink -> addSmartInput(target.rawUri, sendHwid = false)
        }
    }

    fun dismissPendingDeepLink() {
        _pendingDeepLink.value = null
    }

    fun clearStatusNote() {
        _statusNote.value = ""
    }

    fun pingNode(node: VlessNode, real: Boolean) {
        if (node.id in _pingingNodeIds.value) return
        viewModelScope.launch {
            runSingleProbe(node, real, announce = true)
        }
    }

    fun pingAllNodes(targetIds: Set<String>? = null) {
        val existing = pingAllJob
        if (existing != null && existing.isActive) {
            existing.cancel()
            return
        }
        val nodes = if (targetIds != null) {
            repo.current.nodes.filter { it.id in targetIds }
        } else {
            repo.current.nodes
        }
        if (nodes.isEmpty()) {
            if (targetIds != null) {
                _statusNote.value = "No matching servers to ping"
            }
            return
        }

        pingAllJob = viewModelScope.launch {
            val useReal = repo.current.settings.useRealPing
            val modeLabel = if (useReal) "Real" else "TCP"
            _isPingingAll.value = true
            _statusNote.value = if (targetIds != null) {
                "Testing ${nodes.size} filtered ($modeLabel)…"
            } else {
                "Testing ${nodes.size} nodes ($modeLabel)…"
            }
            val sem = Semaphore(4)
            try {
                val results = supervisorScope {
                    nodes.map { node ->
                        async {
                            sem.withPermit {
                                runSingleProbe(node, real = useReal, announce = false)
                            }
                        }
                    }.awaitAll()
                }
                val okCount = results.count { it }
                val failCount = results.size - okCount
                _statusNote.value = if (failCount == 0) {
                    "Pinged $okCount nodes"
                } else {
                    "Pinged $okCount ok · $failCount timeout"
                }
            } catch (_: CancellationException) {
                _statusNote.value = "Ping cancelled"
            } finally {
                _isPingingAll.value = false
                pingAllJob = null
            }
        }
    }

    private suspend fun runSingleProbe(node: VlessNode, real: Boolean, announce: Boolean): Boolean {
        _pingingNodeIds.update { it + node.id }
        val settings = repo.current.settings
        return try {
            if (real) {
                val ms = CoreProbe.realDelayMs(node, url = settings.effectivePingProbeUrl)
                repo.recordRealPing(node.id, ms)
                if (announce) {
                    _statusNote.value = if (ms != null) {
                        "${node.name}: Real $ms ms"
                    } else {
                        "${node.name}: Real probe timeout"
                    }
                }
                ms != null
            } else {
                val ms = CoreProbe.tcpPingMs(
                    host = node.address,
                    port = node.port,
                    timeoutMs = settings.effectiveTcpPingTimeoutMs,
                )
                repo.recordTcpPing(node.id, ms)
                if (announce) {
                    _statusNote.value = if (ms != null) {
                        "${node.name}: TCP $ms ms"
                    } else {
                        "${node.name}: TCP timeout"
                    }
                }
                ms != null
            }
        } finally {
            _pingingNodeIds.update { it - node.id }
        }
    }

    fun refreshSubscription(subId: String) {
        val sub = repo.current.subscriptions.firstOrNull { it.id == subId } ?: return
        if (subId in _refreshingSubIds.value) return
        viewModelScope.launch {
            val outcome = fetchAndApplySub(sub)
            _statusNote.value = when (outcome) {
                SubRefreshOutcome.UPDATED -> "Subscription updated"
                SubRefreshOutcome.NOT_MODIFIED -> "Up to date"
                SubRefreshOutcome.FAILED -> "Cache kept (${_subErrors.value[subId] ?: "error"})"
            }
        }
    }

    fun refreshAllSubscriptions() {
        val subs = repo.current.subscriptions
        if (subs.isEmpty()) {
            _statusNote.value = "No subscriptions to refresh"
            return
        }
        if (_isRefreshingAll.value) return
        viewModelScope.launch {
            _isRefreshingAll.value = true
            val sem = Semaphore(3)
            try {
                val outcomes = supervisorScope {
                    subs.map { sub ->
                        async {
                            sem.withPermit {
                                fetchAndApplySub(sub)
                            }
                        }
                    }.awaitAll()
                }
                val updated = outcomes.count { it == SubRefreshOutcome.UPDATED }
                val same = outcomes.count { it == SubRefreshOutcome.NOT_MODIFIED }
                val failed = outcomes.count { it == SubRefreshOutcome.FAILED }
                _statusNote.value = when {
                    failed > 0 -> "Refresh failed for $failed (cache kept)"
                    updated > 0 -> "Updated $updated subscription${if (updated == 1) "" else "s"}"
                    same > 0 -> "All subscriptions up to date"
                    else -> ""
                }
            } finally {
                _isRefreshingAll.value = false
            }
        }
    }

    private suspend fun fetchAndApplySub(sub: Subscription): SubRefreshOutcome {
        _refreshingSubIds.update { it + sub.id }
        return try {
            val hasCachedNodes = repo.current.nodes.any { it.sourceSubId == sub.id }
            val res = SubscriptionFetcher.fetch(app, sub, allowConditional = hasCachedNodes)
            if (repo.applySubscriptionResult(res)) {
                _subErrors.update { it - sub.id }
                if (res.notModified) SubRefreshOutcome.NOT_MODIFIED else SubRefreshOutcome.UPDATED
            } else {
                val err = res.rawError ?: "empty response"
                _subErrors.update { it + (sub.id to err) }
                SubRefreshOutcome.FAILED
            }
        } finally {
            _refreshingSubIds.update { it - sub.id }
        }
    }

    private enum class SubRefreshOutcome {
        UPDATED,
        NOT_MODIFIED,
        FAILED,
    }

    fun toggleSubHwid(subId: String, enabled: Boolean) {
        repo.setSubscriptionHwid(subId, enabled)
    }

    fun removeSubscription(subId: String) {
        _subErrors.update { it - subId }
        repo.removeSubscription(subId)
        val collapsed = repo.current.settings.collapsedSubIds.orEmpty()
        if (subId in collapsed) {
            repo.updateSettings { it.copy(collapsedSubIds = collapsed - subId) }
        }
    }

    private fun markTunnelDirtyIfActive() {
        if (TunnelState.isActive) {
            _needsReconnect.value = true
        }
    }

    fun setBlockQuic(enabled: Boolean) {
        if (repo.current.settings.blockQuic == enabled) return
        repo.updateSettings { it.copy(blockQuic = enabled) }
        markTunnelDirtyIfActive()
    }

    fun setBypassLan(enabled: Boolean) {
        if (repo.current.settings.isBypassLanEnabled == enabled) return
        repo.updateSettings { it.copy(bypassLan = enabled) }
        markTunnelDirtyIfActive()
    }

    fun setBypassRu(enabled: Boolean) {
        if (repo.current.settings.isBypassRuEnabled == enabled) return
        repo.updateSettings { it.copy(bypassRu = enabled, routingMode = null) }
        markTunnelDirtyIfActive()
    }

    /** Returns an inline error string on validation failure, or null when saved. */
    fun saveCustomRule(
        existingId: String?,
        patternRaw: String,
        target: String,
        packages: List<String> = emptyList(),
    ): String? {
        val cleanPattern = patternRaw.trim()
        val cleanPackages = packages.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val parsed = XrayConfigBuilder.parseRuleEntries(cleanPattern)
        if (cleanPattern.isNotEmpty()) {
            if (parsed.geoLines.isNotEmpty()) {
                return "geoip:/geosite: databases are not bundled (Zero-Geo)"
            }
            if (parsed.invalidLines.isNotEmpty()) {
                val sample = parsed.invalidLines.take(2).joinToString(", ")
                return "Invalid entry ($sample)"
            }
        }
        if (parsed.count == 0 && cleanPackages.isEmpty()) {
            return "Enter a domain/IP or select at least one app"
        }
        if (target.startsWith(CustomRouteRule.TARGET_NODE_PREFIX)) {
            val nodeId = target.removePrefix(CustomRouteRule.TARGET_NODE_PREFIX)
            if (repo.current.nodes.none { it.id == nodeId }) {
                return "Selected server no longer exists"
            }
        }
        val currentRules = repo.current.settings.effectiveCustomRules()
        val nextRules = if (existingId == null) {
            currentRules + CustomRouteRule(
                id = "r_" + UUID.randomUUID().toString().take(8),
                pattern = cleanPattern,
                target = target,
                enabled = true,
                packages = cleanPackages.ifEmpty { null },
            )
        } else {
            currentRules.map {
                if (it.id == existingId) {
                    it.copy(
                        pattern = cleanPattern,
                        target = target,
                        packages = cleanPackages.ifEmpty { null },
                    )
                } else {
                    it
                }
            }
        }
        repo.updateSettings {
            it.copy(
                customRules = nextRules,
                customBlockRules = null,
                customDirectRules = null,
                customProxyRules = null,
                routingMode = null,
            )
        }
        markTunnelDirtyIfActive()
        return null
    }

    fun toggleCustomRule(ruleId: String, enabled: Boolean) {
        val nextRules = repo.current.settings.effectiveCustomRules().map {
            if (it.id == ruleId) it.copy(enabled = enabled) else it
        }
        repo.updateSettings {
            it.copy(
                customRules = nextRules,
                customBlockRules = null,
                customDirectRules = null,
                customProxyRules = null,
                routingMode = null,
            )
        }
        markTunnelDirtyIfActive()
    }

    fun removeCustomRule(ruleId: String) {
        val nextRules = repo.current.settings.effectiveCustomRules().filterNot { it.id == ruleId }
        repo.updateSettings {
            it.copy(
                customRules = nextRules,
                customBlockRules = null,
                customDirectRules = null,
                customProxyRules = null,
                routingMode = null,
            )
        }
        markTunnelDirtyIfActive()
    }

    fun setAdBlockEnabled(enabled: Boolean) {
        if (repo.current.settings.adBlockEnabled == enabled) return
        repo.updateSettings { it.copy(adBlockEnabled = enabled) }
        markTunnelDirtyIfActive()
    }

    fun setAdBlockDns(raw: String): String? {
        val clean = raw.trim()
        if (!XrayConfigBuilder.isValidIpLiteral(clean)) {
            return "Enter a valid IPv4 or IPv6 DNS address"
        }
        if (repo.current.settings.effectiveAdBlockDns != clean) {
            repo.updateSettings { it.copy(adBlockDns = clean) }
            markTunnelDirtyIfActive()
        }
        return null
    }

    fun setSplitRuDns(enabled: Boolean) {
        if (repo.current.settings.isSplitRuDnsEnabled == enabled) return
        repo.updateSettings { it.copy(splitRuDns = enabled) }
        markTunnelDirtyIfActive()
    }

    fun setIpv6Mode(mode: Ipv6Mode) {
        if (repo.current.settings.effectiveIpv6Mode == mode) return
        repo.updateSettings { it.copy(ipv6Mode = mode.storageKey) }
        markTunnelDirtyIfActive()
    }

    fun setDomainStrategy(strategy: DomainStrategyMode) {
        if (repo.current.settings.effectiveDomainStrategy == strategy) return
        repo.updateSettings { it.copy(domainStrategy = strategy.storageKey) }
        markTunnelDirtyIfActive()
    }

    fun setReconnectOnNetworkChange(enabled: Boolean) {
        repo.updateSettings { it.copy(reconnectOnNetworkChange = enabled) }
    }

    fun setSubAutoUpdate(enabled: Boolean) {
        repo.updateSettings { it.copy(subAutoUpdate = enabled) }
    }

    fun setSubUpdateIntervalHours(hours: Int) {
        val safe = if (hours in listOf(0, 6, 12, 24)) hours else 0
        repo.updateSettings { it.copy(subUpdateIntervalHours = safe) }
    }

    fun setSubWifiOnly(enabled: Boolean) {
        repo.updateSettings { it.copy(subWifiOnly = enabled) }
    }

    fun setDefaultSendHwid(enabled: Boolean) {
        repo.updateSettings { it.copy(defaultSendHwid = enabled) }
    }

    fun setThemeMode(mode: ThemeMode) {
        repo.updateSettings { it.copy(themeMode = mode.storageKey) }
    }

    fun setAmoledBlack(enabled: Boolean) {
        repo.updateSettings { it.copy(amoledBlack = enabled) }
    }

    fun setDynamicColor(enabled: Boolean) {
        repo.updateSettings { it.copy(dynamicColor = enabled) }
    }

    fun setPingProbeUrl(raw: String): String? {
        val clean = raw.trim()
        if (!XrayConfigBuilder.isValidHttpsUrl(clean)) {
            return "Enter a valid https:// URL"
        }
        repo.updateSettings { it.copy(pingProbeUrl = clean) }
        return null
    }

    fun setTcpPingTimeoutMs(timeoutMs: Int) {
        val safe = timeoutMs.coerceIn(500, 10_000)
        repo.updateSettings { it.copy(tcpPingTimeoutMs = safe) }
    }

    fun setDebugLogEnabled(enabled: Boolean) {
        if (repo.current.settings.isDebugLogEnabled == enabled) return
        repo.updateSettings { it.copy(debugLogEnabled = enabled) }
        if (!enabled) {
            DebugLogBuffer.clear()
        } else {
            DebugLogBuffer.record("debug log enabled (RAM only)")
        }
        markTunnelDirtyIfActive()
    }

    fun clearDebugLog() {
        DebugLogBuffer.clear()
    }

    fun buildDiagnosticsText(): String {
        val s = repo.current.settings
        val mem = "PSS ${_pssMb.value?.let { "%.1f".format(it) } ?: "—"} / RSS ${_rssMb.value?.let { "%.1f".format(it) } ?: "—"} MB"
        val sb = StringBuilder()
        sb.appendLine("Avel ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        sb.appendLine("Android API: ${Build.VERSION.SDK_INT} (${Build.MODEL})")
        sb.appendLine("Core: $coreVersion")
        sb.appendLine("TUN: Native (0 local ports)")
        sb.appendLine("Memory: $mem")
        sb.appendLine("Last exit: $lastExitReason")
        sb.appendLine("Tunnel phase: ${tunnel.value.phase}")
        sb.appendLine("Routing: LAN=${s.isBypassLanEnabled} RU=${s.isBypassRuEnabled} ds=${s.effectiveDomainStrategy.storageKey} rules=${s.effectiveCustomRules().count { it.enabled }}/${s.effectiveCustomRules().size}")
        sb.appendLine("Per-app: ${s.effectivePerAppMode.storageKey} (${s.effectivePerAppPackages.size})")
        sb.appendLine("Network: ipv6=${s.effectiveIpv6Mode.storageKey} adblock=${s.adBlockEnabled} splitRuDns=${s.isSplitRuDnsEnabled} quicBlock=${s.blockQuic} mtu=${s.mtu} netReconnect=${s.isReconnectOnNetworkChange}")
        sb.appendLine("Ping: defaultReal=${s.useRealPing} tcpTimeoutMs=${s.effectiveTcpPingTimeoutMs} url=${s.effectivePingProbeUrl}")
        sb.appendLine("Subs: count=${repo.current.subscriptions.size} nodes=${repo.current.nodes.size} autoUpdate=${s.isSubAutoUpdateEnabled} intervalH=${s.effectiveSubUpdateIntervalHours} wifiOnly=${s.isSubWifiOnly} defaultHwid=${s.isDefaultSendHwid}")
        if (s.isDebugLogEnabled) {
            sb.appendLine()
            sb.append(DebugLogBuffer.readCombinedLog())
        }
        return sb.toString().trimEnd()
    }

    fun maybeCheckAppUpdate() {
        val s = repo.current.settings
        if (!s.isAppAutoUpdateCheckEnabled) return
        if (updateCheckJob?.isActive == true || updateDownloadJob?.isActive == true) return
        val cur = _updateState.value
        if (cur is UpdateState.Available || cur is UpdateState.Downloading ||
            cur is UpdateState.Verifying || cur is UpdateState.ReadyToInstall
        ) {
            return
        }
        val nowSec = System.currentTimeMillis() / 1000L
        if (nowSec - s.effectiveLastAppUpdateCheckEpochSec < 86_400L) return
        val nowMs = SystemClock.elapsedRealtime()
        if (lastAutoUpdateErrorMs > 0L && nowMs - lastAutoUpdateErrorMs < 30 * 60_000L) return
        runUpdateCheck(manual = false)
    }

    fun checkAppUpdateManual() {
        if (updateCheckJob?.isActive == true || updateDownloadJob?.isActive == true) return
        runUpdateCheck(manual = true)
    }

    private fun runUpdateCheck(manual: Boolean) {
        updateCheckJob = viewModelScope.launch {
            _updateState.value = UpdateState.Checking(manual = manual)
            val nowSec = System.currentTimeMillis() / 1000L
            when (val res = AppUpdateManager.checkForUpdate()) {
                is UpdateCheckResult.UpdateAvailable -> {
                    lastAutoUpdateErrorMs = 0L
                    repo.updateSettings { it.copy(lastAppUpdateCheckEpochSec = nowSec) }
                    val skipped = repo.current.settings.effectiveSkippedUpdateVersionCode
                    if (!manual && res.info.versionCode <= skipped) {
                        _updateState.value = UpdateState.Idle
                    } else {
                        _updateState.value = UpdateState.Available(res.info)
                    }
                }
                UpdateCheckResult.UpToDate -> {
                    lastAutoUpdateErrorMs = 0L
                    repo.updateSettings { it.copy(lastAppUpdateCheckEpochSec = nowSec) }
                    _updateState.value = if (manual) {
                        UpdateState.UpToDate(checkedAtEpochSec = nowSec)
                    } else {
                        UpdateState.Idle
                    }
                }
                is UpdateCheckResult.Failure -> {
                    if (!manual) {
                        lastAutoUpdateErrorMs = SystemClock.elapsedRealtime()
                        _updateState.value = UpdateState.Idle
                    } else {
                        _updateState.value = UpdateState.Error(res.reason, manual = true)
                    }
                }
            }
            updateCheckJob = null
        }
    }

    fun startAppUpdateDownload(info: AppUpdateInfo) {
        if (updateDownloadJob?.isActive == true) return
        updateDownloadJob = viewModelScope.launch {
            _updateState.value = UpdateState.Downloading(info, 0L, info.asset.size)
            try {
                val apkFile = AppUpdateManager.downloadAndVerify(
                    context = app,
                    info = info,
                    onProgress = { downloaded, total ->
                        _updateState.value = UpdateState.Downloading(info, downloaded, total)
                    },
                    onVerifying = {
                        _updateState.value = UpdateState.Verifying(info)
                    },
                )
                _updateState.value = UpdateState.ReadyToInstall(info, apkFile.absolutePath)
            } catch (_: CancellationException) {
                _updateState.value = UpdateState.Available(info)
            } catch (e: Exception) {
                _updateState.value = UpdateState.Error(
                    message = e.message ?: e.javaClass.simpleName,
                    manual = true,
                )
            } finally {
                updateDownloadJob = null
            }
        }
    }

    fun cancelAppUpdateDownload() {
        updateDownloadJob?.cancel()
    }

    fun skipAvailableUpdate(versionCode: Int) {
        repo.updateSettings { it.copy(skippedUpdateVersionCode = versionCode) }
        _updateState.value = UpdateState.Idle
    }

    fun setAppAutoUpdateCheck(enabled: Boolean) {
        repo.updateSettings { it.copy(appAutoUpdateCheck = enabled) }
    }

    /** Refreshes due subscriptions on foreground entry without background wakeups. */
    fun maybeAutoUpdateSubscriptions() {
        val s = repo.current.settings
        if (!s.isSubAutoUpdateEnabled || _isRefreshingAll.value) return
        val subs = repo.current.subscriptions
        if (subs.isEmpty()) return
        if (s.isSubWifiOnly && !isOnWifi()) return

        val nowMs = SystemClock.elapsedRealtime()
        if (lastAutoSubAttemptMs > 0L && nowMs - lastAutoSubAttemptMs < 15 * 60_000L) return

        val nowSec = System.currentTimeMillis() / 1000L
        val due = subs.filter { sub ->
            val intervalHours = when {
                s.effectiveSubUpdateIntervalHours > 0 -> s.effectiveSubUpdateIntervalHours
                sub.updateIntervalHours > 0 -> sub.updateIntervalHours
                else -> 24
            }
            val elapsed = nowSec - sub.lastUpdatedEpochSec
            sub.lastUpdatedEpochSec <= 0L || elapsed >= intervalHours * 3600L
        }
        if (due.isEmpty()) return
        lastAutoSubAttemptMs = nowMs
        if (s.isDebugLogEnabled) {
            DebugLogBuffer.record("auto-update due=${due.size}")
        }
        viewModelScope.launch {
            val sem = Semaphore(2)
            supervisorScope {
                due.map { sub ->
                    async { sem.withPermit { fetchAndApplySub(sub) } }
                }.awaitAll()
            }
        }
    }

    private fun isOnWifi(): Boolean {
        return try {
            val cm = app.getSystemService(ConnectivityManager::class.java) ?: return false
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                !cm.isActiveNetworkMetered
            } else {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            }
        } catch (_: Exception) {
            false
        }
    }

    fun setPerAppProxy(mode: PerAppMode, packages: Set<String>): String? {
        val cleaned = packages.filterNot { it == app.packageName }.sorted()
        if (mode == PerAppMode.ONLY && cleaned.isEmpty()) {
            return "Select at least one app for Only selected mode"
        }
        repo.updateSettings {
            it.copy(
                perAppMode = mode.storageKey,
                perAppPackages = cleaned,
            )
        }
        markTunnelDirtyIfActive()
        return null
    }

    fun setMtu(raw: String): String? {
        val parsed = raw.trim().toIntOrNull()
        if (parsed == null || parsed < 1400 || parsed > 9000) {
            return "MTU must be between 1400 and 9000"
        }
        if (repo.current.settings.mtu != parsed) {
            repo.updateSettings { it.copy(mtu = parsed) }
            markTunnelDirtyIfActive()
        }
        return null
    }

    fun setDns(raw: String): String? {
        val clean = raw.trim()
        if (!XrayConfigBuilder.isValidIpLiteral(clean)) {
            return "Enter a valid IPv4 or IPv6 DNS address"
        }
        if (repo.current.settings.dnsServer != clean) {
            repo.updateSettings { it.copy(dnsServer = clean) }
            markTunnelDirtyIfActive()
        }
        return null
    }

    fun setUseRealPing(enabled: Boolean) {
        repo.updateSettings { it.copy(useRealPing = enabled) }
    }

    fun setSortByLatency(enabled: Boolean) {
        repo.updateSettings { it.copy(sortByLatency = enabled) }
    }

    fun toggleSubCollapsed(subId: String) {
        val current = repo.current.settings.collapsedSubIds.orEmpty()
        val next = if (subId in current) current - subId else current + subId
        repo.updateSettings { it.copy(collapsedSubIds = next) }
    }

    fun selectBestNode(targetIds: Set<String>? = null) {
        val existingBest = findBestJob
        if (existingBest != null && existingBest.isActive) {
            existingBest.cancel()
            return
        }
        val pool = if (targetIds != null) {
            repo.current.nodes.filter { it.id in targetIds }
        } else {
            repo.current.nodes
        }
        if (pool.isEmpty()) {
            _statusNote.value = if (targetIds != null) "No matching servers to test" else "Add a server first"
            return
        }
        pingAllJob?.cancel()

        findBestJob = viewModelScope.launch {
            _isFindingBest.value = true
            _statusNote.value = if (targetIds != null) {
                "Finding best of ${pool.size} (Real)…"
            } else {
                "Finding best server (Real)…"
            }
            val sem = Semaphore(4)
            try {
                val results = supervisorScope {
                    pool.map { node ->
                        async {
                            sem.withPermit {
                                _pingingNodeIds.update { it + node.id }
                                try {
                                    val ms = CoreProbe.realDelayMs(node, url = repo.current.settings.effectivePingProbeUrl)
                                    repo.recordRealPing(node.id, ms)
                                    node to ms
                                } finally {
                                    _pingingNodeIds.update { it - node.id }
                                }
                            }
                        }
                    }.awaitAll()
                }
                val best = results
                    .mapNotNull { (n, ms) -> ms?.let { n to it } }
                    .minByOrNull { it.second }
                if (best == null) {
                    _statusNote.value = "All servers timed out (Real)"
                } else {
                    selectNode(best.first.id, reconnectIfActive = true)
                    _statusNote.value = "Best: ${best.first.name} (${best.second} ms)"
                }
            } catch (_: CancellationException) {
                _statusNote.value = "Best check cancelled"
            } finally {
                _isFindingBest.value = false
                findBestJob = null
            }
        }
    }

    fun updateForegroundTick() {
        val snap = TunnelState.snapshot.value
        val started = snap.connectedSinceElapsedMs
        val nowMs = SystemClock.elapsedRealtime()
        _sessionSeconds.value = if (started != null) {
            ((nowMs - started) / 1000L).coerceAtLeast(0L)
        } else {
            0L
        }

        if (snap.phase != TunnelPhase.RUNNING || started == null) {
            trafficSessionStartMs = null
            _liveTraffic.value = LiveTraffic()
            return
        }

        val uid = Process.myUid()
        val rx = TrafficStats.getUidRxBytes(uid)
        val tx = TrafficStats.getUidTxBytes(uid)
        if (rx < 0L || tx < 0L) {
            _liveTraffic.value = LiveTraffic(supported = false)
            return
        }

        if (trafficSessionStartMs != started) {
            trafficSessionStartMs = started
            trafficBaseRx = rx
            trafficBaseTx = tx
            trafficPrevRx = rx
            trafficPrevTx = tx
            trafficPrevElapsedMs = nowMs
            _liveTraffic.value = LiveTraffic()
            return
        }

        val dtMs = (nowMs - trafficPrevElapsedMs).coerceAtLeast(1L)
        val rxRate = (((rx - trafficPrevRx).coerceAtLeast(0L)) * 1000L) / dtMs
        val txRate = (((tx - trafficPrevTx).coerceAtLeast(0L)) * 1000L) / dtMs
        trafficPrevRx = rx
        trafficPrevTx = tx
        trafficPrevElapsedMs = nowMs
        _liveTraffic.value = LiveTraffic(
            rxBytesPerSec = rxRate,
            txBytesPerSec = txRate,
            sessionRxBytes = (rx - trafficBaseRx).coerceAtLeast(0L),
            sessionTxBytes = (tx - trafficBaseTx).coerceAtLeast(0L),
            supported = true,
        )
    }

    fun pollForegroundDiagnostics() {
        _rssMb.value = TunnelState.readProcessRssMb()
        _pssMb.value = TunnelState.readProcessPssMb()
    }
}

data class LiveTraffic(
    val rxBytesPerSec: Long = 0L,
    val txBytesPerSec: Long = 0L,
    val sessionRxBytes: Long = 0L,
    val sessionTxBytes: Long = 0L,
    val supported: Boolean = true,
)
