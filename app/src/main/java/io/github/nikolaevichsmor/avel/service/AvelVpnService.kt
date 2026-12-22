package io.github.nikolaevichsmor.avel.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import android.service.quicksettings.TileService
import android.system.OsConstants
import io.github.nikolaevichsmor.avel.AvelApp
import io.github.nikolaevichsmor.avel.R
import io.github.nikolaevichsmor.avel.core.DebugLogBuffer
import io.github.nikolaevichsmor.avel.core.XrayConfigBuilder
import io.github.nikolaevichsmor.avel.model.Ipv6Mode
import io.github.nikolaevichsmor.avel.model.PerAppMode
import io.github.nikolaevichsmor.avel.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import libv2ray.ProcessFinder
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

class AvelVpnService : VpnService() {
    companion object {
        const val ACTION_START = "io.github.nikolaevichsmor.avel.START"
        const val ACTION_STOP = "io.github.nikolaevichsmor.avel.STOP"
        const val ACTION_SWITCH = "io.github.nikolaevichsmor.avel.SWITCH"
        private const val LEGACY_CHANNEL_ID = "avel_tunnel"
        private const val CHANNEL_ID = "avel_tunnel_v2"
        private const val NOTIF_ID = 1001
        private const val BRAND_COLOR = 0xFF1E40AF.toInt()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var vpnPfd: ParcelFileDescriptor? = null
    private var coreController: CoreController? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var lastNetwork: Network? = null
    private var reconnectJob: Job? = null
    private val lifecycleMutex = Mutex()
    private val cancelRequested = AtomicBoolean(false)
    private val intentionalStop = AtomicBoolean(false)

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                cancelRequested.set(true)
                intentionalStop.set(true)
                TunnelState.update { it.copy(phase = TunnelPhase.STOPPING, message = "Disconnecting…") }
                scope.launch {
                    lifecycleMutex.withLock {
                        stopTunnelLocked(removeForeground = true)
                    }
                    stopSelf()
                }
                return START_NOT_STICKY
            }
            ACTION_SWITCH -> {
                cancelRequested.set(false)
                startAsForeground("Switching…")
                scope.launch {
                    lifecycleMutex.withLock {
                        stopTunnelLocked(removeForeground = false)
                        startTunnelLocked()
                    }
                }
                return START_STICKY
            }
            else -> {
                cancelRequested.set(false)
                startAsForeground("Connecting…")
                scope.launch {
                    lifecycleMutex.withLock {
                        startTunnelLocked()
                    }
                }
                return START_STICKY
            }
        }
    }

    override fun onRevoke() {
        cancelRequested.set(true)
        intentionalStop.set(true)
        TunnelState.update { it.copy(phase = TunnelPhase.STOPPING, message = "Disconnecting…") }
        scope.launch {
            lifecycleMutex.withLock {
                stopTunnelLocked(removeForeground = true)
            }
            stopSelf()
        }
        super.onRevoke()
    }

    override fun onDestroy() {
        cancelRequested.set(true)
        intentionalStop.set(true)
        unregisterNetworkMonitor()
        val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        cleanupScope.launch {
            try {
                lifecycleMutex.withLock {
                    stopTunnelLocked(removeForeground = true)
                }
            } finally {
                scope.cancel()
                cleanupScope.cancel()
            }
        }
        super.onDestroy()
    }

    private fun startTunnelLocked() {
        if (cancelRequested.get()) return
        if (TunnelState.snapshot.value.phase == TunnelPhase.RUNNING) return

        val app = application as AvelApp
        val state = app.repository.current
        val node = state.selectedNode
        if (node == null) {
            fail("No server selected")
            stopSelf()
            return
        }

        val settings = state.settings
        val safeMtu = settings.mtu.coerceAtLeast(1400)
        TunnelState.update {
            it.copy(
                phase = TunnelPhase.STARTING,
                activeNodeName = node.name,
                mtu = safeMtu,
                message = "Creating tunnel…",
                connectedSinceElapsedMs = null,
            )
        }
        requestTileRefresh()

        try {
            val effectiveDns = XrayConfigBuilder.effectiveDnsServer(
                dnsServer = settings.dnsServer,
                adBlockEnabled = settings.adBlockEnabled,
                adBlockDns = settings.effectiveAdBlockDns,
            )
            val ipv6Mode = settings.effectiveIpv6Mode
            val builder = Builder()
                .setSession("Avel")
                .setMtu(safeMtu)
                .addAddress(XrayConfigBuilder.VPN_IPV4_CLIENT, XrayConfigBuilder.VPN_IPV4_PREFIX)
                .addRoute("0.0.0.0", 0)
            if (ipv6Mode != Ipv6Mode.IGNORE) {
                builder
                    .addAddress(XrayConfigBuilder.VPN_IPV6_CLIENT, XrayConfigBuilder.VPN_IPV6_PREFIX)
                    .addRoute("::", 0)
            }

            try {
                builder.addDnsServer(effectiveDns)
            } catch (_: Exception) {
                builder.addDnsServer(XrayConfigBuilder.DEFAULT_DNS)
            }

            // VpnService.Builder forbids mixing addAllowedApplication and addDisallowedApplication.
            val selectedApps = settings.effectivePerAppPackages.filterNot { it == packageName }
            when (settings.effectivePerAppMode) {
                PerAppMode.ALL -> builder.addDisallowedApplication(packageName)
                PerAppMode.BYPASS -> {
                    builder.addDisallowedApplication(packageName)
                    selectedApps.forEach { pkg ->
                        try {
                            builder.addDisallowedApplication(pkg)
                        } catch (_: PackageManager.NameNotFoundException) {
                        }
                    }
                }
                PerAppMode.ONLY -> {
                    var addedCount = 0
                    selectedApps.forEach { pkg ->
                        try {
                            builder.addAllowedApplication(pkg)
                            addedCount++
                        } catch (_: PackageManager.NameNotFoundException) {
                        }
                    }
                    if (addedCount == 0) {
                        fail("No installed apps selected for Only-selected proxy mode")
                        stopSelf()
                        return
                    }
                }
            }

            val cm = getSystemService(ConnectivityManager::class.java)
            val activeNet = cm?.activeNetwork
            val activeCaps = try {
                activeNet?.let { cm.getNetworkCapabilities(it) }
            } catch (_: Exception) {
                null
            }
            if (activeNet != null && activeCaps != null && !activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                builder.setUnderlyingNetworks(arrayOf(activeNet))
                lastNetwork = activeNet
            } else {
                lastNetwork = null
            }

            if (cancelRequested.get()) {
                stopTunnelLocked(removeForeground = true)
                return
            }

            val pfd = builder.establish() ?: error("System did not grant a VPN interface (check Always-on VPN)")
            vpnPfd = pfd

            val customRules = settings.effectiveCustomRules()
            val appUids = resolveRuleAppUids(customRules)
            val xrayCfg = XrayConfigBuilder.buildTunnelConfig(
                node = node,
                blockQuic = settings.blockQuic,
                mtu = safeMtu,
                bypassLan = settings.isBypassLanEnabled,
                bypassRu = settings.isBypassRuEnabled,
                customRules = customRules,
                allNodes = state.nodes,
                appUids = appUids,
                ipv6Mode = ipv6Mode,
                domainStrategy = settings.effectiveDomainStrategy,
                effectiveDns = effectiveDns,
                splitRuDns = settings.isSplitRuDnsEnabled,
                debugLogEnabled = settings.isDebugLogEnabled,
            )
            if (settings.isDebugLogEnabled) {
                DebugLogBuffer.record(
                    "start node=${node.name} ipv6=${ipv6Mode.storageKey} ds=${settings.effectiveDomainStrategy.storageKey} splitDns=${settings.isSplitRuDnsEnabled} appRules=${appUids.size}",
                )
            }

            TunnelState.update {
                it.copy(message = "Starting Xray core…")
            }

            val controller = Libv2ray.newCoreController(object : CoreCallbackHandler {
                override fun startup(): Long = 0
                override fun shutdown(): Long {
                    if (!intentionalStop.get() && !cancelRequested.get()) {
                        scope.launch {
                            lifecycleMutex.withLock {
                                if (!intentionalStop.get() &&
                                    !cancelRequested.get() &&
                                    TunnelState.snapshot.value.phase == TunnelPhase.RUNNING
                                ) {
                                    stopTunnelLocked(removeForeground = true)
                                    fail("Xray core stopped unexpectedly")
                                    stopSelf()
                                }
                            }
                        }
                    }
                    return 0
                }
                override fun onEmitStatus(l: Long, s: String?): Long = 0
            })
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && appUids.isNotEmpty()) {
                controller.registerProcessFinder(ProcessFinder { network, srcIp, srcPort, destIp, destPort ->
                    findUidForConnection(network, srcIp, srcPort, destIp, destPort)
                })
            } else {
                controller.registerProcessFinder(null)
            }
            coreController = controller

            if (cancelRequested.get()) {
                stopTunnelLocked(removeForeground = true)
                return
            }

            intentionalStop.set(false)
            // Native Xray TUN (PR #7130): consumes tunFd directly with zero local SOCKS5 port.
            controller.startLoop(xrayCfg, pfd.fd)
            if (cancelRequested.get()) {
                stopTunnelLocked(removeForeground = true)
                return
            }
            if (!controller.isRunning) {
                error("Xray core failed to start")
            }

            registerNetworkMonitor()

            val startedAt = SystemClock.elapsedRealtime()
            TunnelState.update {
                it.copy(
                    phase = TunnelPhase.RUNNING,
                    activeNodeName = node.name,
                    mtu = safeMtu,
                    message = "",
                    connectedSinceElapsedMs = startedAt,
                )
            }
            updateNotification("Connected: ${node.name}")
            requestTileRefresh()
        } catch (e: Exception) {
            stopTunnelLocked(removeForeground = true)
            fail(e.message ?: e.javaClass.simpleName)
            stopSelf()
        }
    }

    private fun stopTunnelLocked(removeForeground: Boolean) {
        intentionalStop.set(true)
        TunnelState.update { it.copy(phase = TunnelPhase.STOPPING, message = "Disconnecting…") }

        unregisterNetworkMonitor()

        // Stop Xray core before closing the TUN file descriptor.
        coreController?.let { ctrl ->
            try {
                ctrl.stopLoop()
            } catch (_: Exception) {
            }
            try {
                ctrl.registerProcessFinder(null)
            } catch (_: Exception) {
            }
        }
        coreController = null

        vpnPfd?.let { pfd ->
            try {
                pfd.close()
            } catch (_: Exception) {
            }
        }
        vpnPfd = null

        if (removeForeground) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
        TunnelState.update {
            TunnelSnapshot(
                phase = TunnelPhase.STOPPED,
                activeNodeName = "",
                message = "",
                connectedSinceElapsedMs = null,
            )
        }
        requestTileRefresh()
    }

    private fun resolveRuleAppUids(rules: List<io.github.nikolaevichsmor.avel.model.CustomRouteRule>): Map<String, Int> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptyMap()
        val out = LinkedHashMap<String, Int>()
        rules.forEach { rule ->
            if (!rule.enabled) return@forEach
            rule.effectivePackages.forEach { pkg ->
                if (pkg == packageName || out.containsKey(pkg)) return@forEach
                try {
                    val uid = packageManager.getApplicationInfo(pkg, 0).uid
                    if (uid >= 0) out[pkg] = uid
                } catch (_: PackageManager.NameNotFoundException) {
                }
            }
        }
        return out
    }

    private fun findUidForConnection(
        network: String,
        srcIp: String,
        srcPort: Long,
        destIp: String,
        destPort: Long,
    ): Long {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return -1L
        val proto = when (network.lowercase(Locale.ROOT)) {
            "tcp" -> OsConstants.IPPROTO_TCP
            "udp" -> OsConstants.IPPROTO_UDP
            else -> return -1L
        }
        if (srcPort !in 1..65535 || destPort !in 1..65535) return -1L
        if (!XrayConfigBuilder.isValidIpLiteral(srcIp) || !XrayConfigBuilder.isValidIpLiteral(destIp)) {
            return -1L
        }
        return try {
            val cm = getSystemService(ConnectivityManager::class.java) ?: return -1L
            val local = InetSocketAddress(InetAddress.getByName(srcIp), srcPort.toInt())
            val remote = InetSocketAddress(InetAddress.getByName(destIp), destPort.toInt())
            val uid = cm.getConnectionOwnerUid(proto, local, remote)
            if (uid == Process.INVALID_UID || uid < 0) -1L else uid.toLong()
        } catch (_: Exception) {
            -1L
        }
    }

    private fun fail(reason: String) {
        stopForeground(STOP_FOREGROUND_REMOVE)
        TunnelState.update {
            it.copy(
                phase = TunnelPhase.ERROR,
                message = reason,
                connectedSinceElapsedMs = null,
            )
        }
        requestTileRefresh()
    }

    /**
     * Tracks only the physical default network (ignoring secondary idle cellular/Wi-Fi interfaces)
     * so Wi-Fi <-> Cellular handovers update underlying networks without restart loops.
     */
    private fun registerNetworkMonitor() {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        var baselineNetwork: Network? = lastNetwork
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val caps = try {
                    cm.getNetworkCapabilities(network)
                } catch (_: Exception) {
                    null
                }
                if (caps == null || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return
                if (baselineNetwork == null) {
                    baselineNetwork = network
                    lastNetwork = network
                    try {
                        setUnderlyingNetworks(arrayOf(network))
                    } catch (_: Exception) {
                    }
                    return
                }
                if (network == lastNetwork) return
                lastNetwork = network
                try {
                    setUnderlyingNetworks(arrayOf(network))
                } catch (_: Exception) {
                }
                if (network == baselineNetwork) {
                    reconnectJob?.cancel()
                    reconnectJob = null
                    return
                }
                val settings = (application as AvelApp).repository.current.settings
                if (settings.isReconnectOnNetworkChange &&
                    !cancelRequested.get() &&
                    TunnelState.snapshot.value.phase == TunnelPhase.RUNNING
                ) {
                    if (settings.isDebugLogEnabled) {
                        DebugLogBuffer.record("default network changed, scheduling reconnect")
                    }
                    reconnectJob?.cancel()
                    reconnectJob = scope.launch {
                        delay(1500)
                        reconnectJob = null
                        if (!cancelRequested.get() &&
                            TunnelState.snapshot.value.phase == TunnelPhase.RUNNING &&
                            lastNetwork != null &&
                            lastNetwork != baselineNetwork
                        ) {
                            lifecycleMutex.withLock {
                                if (!cancelRequested.get() &&
                                    TunnelState.snapshot.value.phase == TunnelPhase.RUNNING &&
                                    lastNetwork != null &&
                                    lastNetwork != baselineNetwork
                                ) {
                                    stopTunnelLocked(removeForeground = false)
                                    startTunnelLocked()
                                }
                            }
                        }
                    }
                }
            }

            override fun onLost(network: Network) {
                if (network != lastNetwork) return
                val next = cm.activeNetwork ?: return
                if (next == network) return
                val caps = try {
                    cm.getNetworkCapabilities(next)
                } catch (_: Exception) {
                    null
                }
                if (caps == null || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return
                lastNetwork = next
                try {
                    setUnderlyingNetworks(arrayOf(next))
                } catch (_: Exception) {
                }
            }
        }
        try {
            cm.registerDefaultNetworkCallback(cb)
            networkCallback = cb
        } catch (_: Exception) {
        }
    }

    private fun unregisterNetworkMonitor() {
        reconnectJob?.cancel()
        reconnectJob = null
        val cb = networkCallback ?: return
        networkCallback = null
        try {
            getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(cb)
        } catch (_: Exception) {
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            try {
                nm.deleteNotificationChannel(LEGACY_CHANNEL_ID)
            } catch (_: Exception) {
            }
            val ch = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                setSound(null, null)
                enableVibration(false)
                enableLights(false)
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, AvelVpnService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        builder
            .setSmallIcon(R.drawable.ic_stat_tunnel)
            .setColor(BRAND_COLOR)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOnlyAlertOnce(true)
            .setContentTitle("Avel")
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Disconnect", stopIntent).build())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        return builder.build()
    }

    private fun startAsForeground(text: String) {
        val notif = buildNotification(text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.notify(NOTIF_ID, buildNotification(text))
    }

    private fun requestTileRefresh() {
        try {
            TileService.requestListeningState(
                this,
                ComponentName(this, AvelTileService::class.java),
            )
        } catch (_: Exception) {
        }
    }
}
