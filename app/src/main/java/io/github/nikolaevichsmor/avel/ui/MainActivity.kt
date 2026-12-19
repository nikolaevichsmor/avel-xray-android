package io.github.nikolaevichsmor.avel.ui

import android.Manifest
import android.app.Activity
import android.graphics.Color as AndroidColor
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.nikolaevichsmor.avel.R
import io.github.nikolaevichsmor.avel.model.AppState
import io.github.nikolaevichsmor.avel.model.ThemeMode
import io.github.nikolaevichsmor.avel.ui.screens.HomeScreen
import io.github.nikolaevichsmor.avel.ui.screens.ServersScreen
import io.github.nikolaevichsmor.avel.ui.screens.SettingsScreen
import io.github.nikolaevichsmor.avel.ui.theme.AvelTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val vm: MainViewModel = viewModel()
            val appState by vm.appState.collectAsStateWithLifecycle()
            val settings = appState.settings
            val isDark = when (settings.effectiveThemeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            SideEffect {
                val style = if (isDark) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            AvelTheme(
                darkTheme = isDark,
                dynamicColor = settings.isDynamicColor,
                amoledBlack = settings.isAmoledBlack,
            ) {
                AvelRoot(vm = vm, appState = appState)
            }
        }
    }
}

@Composable
private fun AvelRoot(
    vm: MainViewModel,
    appState: AppState,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val tunnel by vm.tunnel.collectAsStateWithLifecycle()
    val note by vm.statusNote.collectAsStateWithLifecycle()
    val pingingNodeIds by vm.pingingNodeIds.collectAsStateWithLifecycle()
    val isPingingAll by vm.isPingingAll.collectAsStateWithLifecycle()
    val isFindingBest by vm.isFindingBest.collectAsStateWithLifecycle()
    val refreshingSubIds by vm.refreshingSubIds.collectAsStateWithLifecycle()
    val isRefreshingAll by vm.isRefreshingAll.collectAsStateWithLifecycle()
    val sessionSeconds by vm.sessionSeconds.collectAsStateWithLifecycle()
    val liveTraffic by vm.liveTraffic.collectAsStateWithLifecycle()
    val rssMb by vm.rssMb.collectAsStateWithLifecycle()
    val pssMb by vm.pssMb.collectAsStateWithLifecycle()
    val subErrors by vm.subErrors.collectAsStateWithLifecycle()
    val needsReconnect by vm.needsReconnect.collectAsStateWithLifecycle()

    var tab by remember { mutableIntStateOf(0) }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {}
    val vpnPrepareLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            vm.startVpn()
        } else {
            vm.reportVpnPermissionDenied()
        }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Tick session timer and diagnostics ONLY while Activity is resumed (no background wakeups).
    LaunchedEffect(lifecycleOwner, tab) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            vm.maybeAutoUpdateSubscriptions()
            while (true) {
                vm.updateForegroundTick()
                if (tab == 2) {
                    vm.pollForegroundDiagnostics()
                }
                delay(1000)
            }
        }
    }

    val onConnect = {
        val prep = VpnService.prepare(context)
        if (prep != null) {
            vpnPrepareLauncher.launch(prep)
        } else {
            vm.startVpn()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_nav_home),
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                        )
                    },
                    label = { Text("Home") },
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_nav_servers),
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                        )
                    },
                    label = { Text("Servers") },
                )
                NavigationBarItem(
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_nav_settings),
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                        )
                    },
                    label = { Text("Settings") },
                )
            }
        },
    ) { innerPadding ->
        val contentMod = Modifier
            .fillMaxSize()
            .padding(innerPadding)

        when (tab) {
            0 -> HomeScreen(
                state = appState,
                tunnel = tunnel,
                sessionSeconds = sessionSeconds,
                liveTraffic = liveTraffic,
                onConnect = onConnect,
                onDisconnect = vm::stopVpn,
                onSelectAndSwitch = { id -> vm.selectNode(id, reconnectIfActive = true) },
                onOpenServersTab = { tab = 1 },
                modifier = contentMod,
            )

            1 -> ServersScreen(
                state = appState,
                subErrors = subErrors,
                statusNote = note,
                pingingNodeIds = pingingNodeIds,
                isPingingAll = isPingingAll,
                isFindingBest = isFindingBest,
                refreshingSubIds = refreshingSubIds,
                isRefreshingAll = isRefreshingAll,
                onClearStatusNote = vm::clearStatusNote,
                onAddInput = vm::addSmartInput,
                onSelectAndSwitch = { id -> vm.selectNode(id, reconnectIfActive = true) },
                onSelectBest = vm::selectBestNode,
                onToggleSort = vm::setSortByLatency,
                onToggleSubCollapsed = vm::toggleSubCollapsed,
                onPingNode = vm::pingNode,
                onPingAll = vm::pingAllNodes,
                onRefreshSub = vm::refreshSubscription,
                onRefreshAll = vm::refreshAllSubscriptions,
                onToggleSubHwid = vm::toggleSubHwid,
                onRemoveSub = vm::removeSubscription,
                onRemoveNode = vm::removeNode,
                modifier = contentMod,
            )

            2 -> SettingsScreen(
                state = appState,
                tunnel = tunnel,
                needsReconnect = needsReconnect,
                rssMb = rssMb,
                pssMb = pssMb,
                coreVersion = vm.coreVersion,
                onReconnect = vm::reconnectVpn,
                onSetBypassLan = vm::setBypassLan,
                onSetBypassRu = vm::setBypassRu,
                onSetDomainStrategy = vm::setDomainStrategy,
                onSaveCustomRule = vm::saveCustomRule,
                onToggleCustomRule = vm::toggleCustomRule,
                onRemoveCustomRule = vm::removeCustomRule,
                onSetPerAppProxy = vm::setPerAppProxy,
                onSetAdBlockEnabled = vm::setAdBlockEnabled,
                onSetAdBlockDns = vm::setAdBlockDns,
                onSetSplitRuDns = vm::setSplitRuDns,
                onSetIpv6Mode = vm::setIpv6Mode,
                onSetDns = vm::setDns,
                onSetBlockQuic = vm::setBlockQuic,
                onSetMtu = vm::setMtu,
                onSetReconnectOnNetworkChange = vm::setReconnectOnNetworkChange,
                onSetSubAutoUpdate = vm::setSubAutoUpdate,
                onSetSubUpdateIntervalHours = vm::setSubUpdateIntervalHours,
                onSetSubWifiOnly = vm::setSubWifiOnly,
                onSetDefaultSendHwid = vm::setDefaultSendHwid,
                onSetThemeMode = vm::setThemeMode,
                onSetAmoledBlack = vm::setAmoledBlack,
                onSetDynamicColor = vm::setDynamicColor,
                onSetUseRealPing = vm::setUseRealPing,
                onSetPingProbeUrl = vm::setPingProbeUrl,
                onSetTcpPingTimeoutMs = vm::setTcpPingTimeoutMs,
                onSetDebugLogEnabled = vm::setDebugLogEnabled,
                onClearDebugLog = vm::clearDebugLog,
                onBuildDiagnostics = vm::buildDiagnosticsText,
                modifier = contentMod,
            )
        }
    }
}
