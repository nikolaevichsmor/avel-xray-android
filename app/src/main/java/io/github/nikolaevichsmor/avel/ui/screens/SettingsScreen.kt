package io.github.nikolaevichsmor.avel.ui.screens

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.view.HapticFeedbackConstants
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nikolaevichsmor.avel.BuildConfig
import io.github.nikolaevichsmor.avel.R
import io.github.nikolaevichsmor.avel.core.CoreProbe
import io.github.nikolaevichsmor.avel.core.XrayConfigBuilder
import io.github.nikolaevichsmor.avel.model.AppSettings
import io.github.nikolaevichsmor.avel.model.AppState
import io.github.nikolaevichsmor.avel.model.CustomRouteRule
import io.github.nikolaevichsmor.avel.model.DomainStrategyMode
import io.github.nikolaevichsmor.avel.model.Ipv6Mode
import io.github.nikolaevichsmor.avel.model.PerAppMode
import io.github.nikolaevichsmor.avel.model.ThemeMode
import io.github.nikolaevichsmor.avel.model.VlessNode
import io.github.nikolaevichsmor.avel.service.TunnelPhase
import io.github.nikolaevichsmor.avel.service.TunnelSnapshot
import io.github.nikolaevichsmor.avel.ui.components.AvelCollapsingTopBar
import io.github.nikolaevichsmor.avel.ui.components.AvelSettingsGroupHeader
import io.github.nikolaevichsmor.avel.ui.components.AvelSettingsRow
import io.github.nikolaevichsmor.avel.ui.components.ExpressiveSwitch
import io.github.nikolaevichsmor.avel.ui.components.avelGroupRowColor
import io.github.nikolaevichsmor.avel.ui.components.segmentedGroupShape
import io.github.nikolaevichsmor.avel.update.AppUpdateInfo
import io.github.nikolaevichsmor.avel.update.UpdateState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

private val DNS_PRESETS = listOf("1.1.1.1", "8.8.8.8", "9.9.9.9")

private enum class SettingsPage(val depth: Int) {
    HUB(0),
    APPEARANCE(1),
    SUBSCRIPTIONS(1),
    ROUTING(1),
    NETWORK(1),
    PING(1),
    ABOUT(1),
    UPDATES(1),
    CUSTOM_RULES(2),
    PER_APP_PROXY(2),
    DEBUG_LOG(2),
    RULE_APP_PICKER(3),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    state: AppState,
    tunnel: TunnelSnapshot,
    needsReconnect: Boolean,
    storageLoadError: Boolean,
    updateState: UpdateState,
    rssMb: Double?,
    pssMb: Double?,
    coreVersion: String,
    onReconnect: () -> Unit,
    onSetBypassLan: (Boolean) -> Unit,
    onSetBypassRu: (Boolean) -> Unit,
    onSetDomainStrategy: (DomainStrategyMode) -> Unit,
    onSaveCustomRule: (String?, String, String, List<String>) -> String?,
    onToggleCustomRule: (String, Boolean) -> Unit,
    onRemoveCustomRule: (String) -> Unit,
    onSetPerAppProxy: (PerAppMode, Set<String>) -> String?,
    onSetAdBlockEnabled: (Boolean) -> Unit,
    onSetAdBlockDns: (String) -> String?,
    onSetSplitRuDns: (Boolean) -> Unit,
    onSetIpv6Mode: (Ipv6Mode) -> Unit,
    onSetDns: (String) -> String?,
    onSetBlockQuic: (Boolean) -> Unit,
    onSetMtu: (String) -> String?,
    onSetReconnectOnNetworkChange: (Boolean) -> Unit,
    onSetSubAutoUpdate: (Boolean) -> Unit,
    onSetSubUpdateIntervalHours: (Int) -> Unit,
    onSetSubWifiOnly: (Boolean) -> Unit,
    onSetDefaultSendHwid: (Boolean) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetAmoledBlack: (Boolean) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onSetUseRealPing: (Boolean) -> Unit,
    onSetPingProbeUrl: (String) -> String?,
    onSetTcpPingTimeoutMs: (Int) -> Unit,
    onSetDebugLogEnabled: (Boolean) -> Unit,
    onClearDebugLog: () -> Unit,
    onBuildDiagnostics: () -> String,
    onSetAppAutoUpdateCheck: (Boolean) -> Unit,
    onCheckAppUpdate: () -> Unit,
    onStartUpdate: (AppUpdateInfo) -> Unit,
    onCancelUpdate: () -> Unit,
    onInstallUpdate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val settings = state.settings
    val tunnelActive = tunnel.phase == TunnelPhase.RUNNING || tunnel.phase == TunnelPhase.STARTING

    var page by rememberSaveable { mutableStateOf(SettingsPage.HUB) }
    var showDnsDialog by remember { mutableStateOf(false) }
    var showAdBlockDnsDialog by remember { mutableStateOf(false) }
    var showMtuDialog by remember { mutableStateOf(false) }
    var showIpv6Dialog by remember { mutableStateOf(false) }
    var showDomainStrategyDialog by remember { mutableStateOf(false) }
    var showSubIntervalDialog by remember { mutableStateOf(false) }
    var showProbeUrlDialog by remember { mutableStateOf(false) }
    var showTcpTimeoutDialog by remember { mutableStateOf(false) }
    var diagNote by remember { mutableStateOf<String?>(null) }

    // Hoisted draft state so jumping to RULE_APP_PICKER and back preserves the rule editor.
    var showRuleEditor by remember { mutableStateOf(false) }
    var editingRuleId by remember { mutableStateOf<String?>(null) }
    var draftIsAppMode by remember { mutableStateOf(false) }
    var draftPattern by remember { mutableStateOf("") }
    var draftPackages by remember { mutableStateOf<Set<String>>(emptySet()) }
    var draftActionKind by remember { mutableStateOf(CustomRouteRule.TARGET_DIRECT) }
    var draftNodeId by remember { mutableStateOf("") }
    var draftError by remember { mutableStateOf<String?>(null) }

    fun defaultActionKind() =
        CustomRouteRule.TARGET_NODE_PREFIX.takeIf { state.nodes.isNotEmpty() } ?: CustomRouteRule.TARGET_DIRECT

    fun openNewRule(appMode: Boolean, jumpToPicker: Boolean = false) {
        editingRuleId = null
        draftIsAppMode = appMode
        draftPattern = ""
        draftPackages = emptySet()
        draftActionKind = defaultActionKind()
        draftNodeId = state.nodes.firstOrNull()?.id.orEmpty()
        draftError = null
        if (jumpToPicker) {
            showRuleEditor = false
            page = SettingsPage.RULE_APP_PICKER
        } else {
            showRuleEditor = true
        }
    }

    fun openEditRule(rule: CustomRouteRule) {
        editingRuleId = rule.id
        draftIsAppMode = rule.effectivePackages.isNotEmpty() && rule.pattern.isBlank()
        draftPattern = rule.pattern
        draftPackages = rule.effectivePackages.toSet()
        draftActionKind = if (rule.target.startsWith(CustomRouteRule.TARGET_NODE_PREFIX)) {
            CustomRouteRule.TARGET_NODE_PREFIX
        } else {
            rule.target
        }
        draftNodeId = rule.target
            .takeIf { it.startsWith(CustomRouteRule.TARGET_NODE_PREFIX) }
            ?.removePrefix(CustomRouteRule.TARGET_NODE_PREFIX)
            ?: state.nodes.firstOrNull()?.id.orEmpty()
        draftError = null
        showRuleEditor = true
    }

    BackHandler(enabled = page != SettingsPage.HUB) {
        page = when (page) {
            SettingsPage.RULE_APP_PICKER -> {
                if (editingRuleId != null || draftPackages.isNotEmpty()) {
                    showRuleEditor = true
                }
                SettingsPage.CUSTOM_RULES
            }
            SettingsPage.CUSTOM_RULES, SettingsPage.PER_APP_PROXY -> SettingsPage.ROUTING
            SettingsPage.DEBUG_LOG -> SettingsPage.ABOUT
            else -> SettingsPage.HUB
        }
    }

    val customRules = remember(
        settings.customRules,
        settings.customBlockRules,
        settings.customDirectRules,
        settings.customProxyRules,
    ) {
        settings.effectiveCustomRules()
    }
    val enabledCustomCount = remember(customRules) { customRules.count { it.enabled } }

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val forward = targetState.depth >= initialState.depth
                if (forward) {
                    (slideInHorizontally { it / 4 } + fadeIn()) togetherWith
                        (slideOutHorizontally { -it / 6 } + fadeOut())
                } else {
                    (slideInHorizontally { -it / 6 } + fadeIn()) togetherWith
                        (slideOutHorizontally { it / 4 } + fadeOut())
                }
            },
            label = "settingsPage",
        ) { activePage ->
            when (activePage) {
                SettingsPage.HUB -> SettingsHubPage(
                    settings = settings,
                    enabledCustomCount = enabledCustomCount,
                    updateState = updateState,
                    pssMb = pssMb,
                    showReconnect = needsReconnect && tunnelActive,
                    onReconnect = onReconnect,
                    onOpen = { page = it },
                )

                SettingsPage.APPEARANCE -> AppearanceSettingsPage(
                    settings = settings,
                    onBack = { page = SettingsPage.HUB },
                    onSetThemeMode = onSetThemeMode,
                    onSetAmoledBlack = onSetAmoledBlack,
                    onSetDynamicColor = onSetDynamicColor,
                )

                SettingsPage.SUBSCRIPTIONS -> SubscriptionsSettingsPage(
                    settings = settings,
                    onBack = { page = SettingsPage.HUB },
                    onSetSubAutoUpdate = onSetSubAutoUpdate,
                    onOpenInterval = { showSubIntervalDialog = true },
                    onSetSubWifiOnly = onSetSubWifiOnly,
                    onSetDefaultSendHwid = onSetDefaultSendHwid,
                )

                SettingsPage.ROUTING -> RoutingSettingsPage(
                    settings = settings,
                    enabledCustomCount = enabledCustomCount,
                    totalCustomCount = customRules.size,
                    showReconnect = needsReconnect && tunnelActive,
                    onBack = { page = SettingsPage.HUB },
                    onReconnect = onReconnect,
                    onSetBypassLan = onSetBypassLan,
                    onSetBypassRu = onSetBypassRu,
                    onOpenDomainStrategy = { showDomainStrategyDialog = true },
                    onOpenCustomRules = { page = SettingsPage.CUSTOM_RULES },
                    onOpenPerApp = { page = SettingsPage.PER_APP_PROXY },
                )

                SettingsPage.CUSTOM_RULES -> CustomRulesPage(
                    rules = customRules,
                    nodes = state.nodes,
                    perAppMode = settings.effectivePerAppMode,
                    perAppPackages = settings.effectivePerAppPackages,
                    showReconnect = needsReconnect && tunnelActive,
                    onBack = { page = SettingsPage.ROUTING },
                    onReconnect = onReconnect,
                    onAddRule = { openNewRule(appMode = false) },
                    onAddAppRule = { openNewRule(appMode = true, jumpToPicker = true) },
                    onEditRule = ::openEditRule,
                    onToggleRule = onToggleCustomRule,
                )

                SettingsPage.RULE_APP_PICKER -> RuleAppPickerPage(
                    initialPackages = draftPackages,
                    onBack = {
                        if (editingRuleId != null || draftPackages.isNotEmpty()) {
                            showRuleEditor = true
                        }
                        page = SettingsPage.CUSTOM_RULES
                    },
                    onDone = { picked ->
                        draftPackages = picked
                        draftIsAppMode = true
                        draftError = null
                        showRuleEditor = true
                        page = SettingsPage.CUSTOM_RULES
                    },
                )

                SettingsPage.PER_APP_PROXY -> PerAppProxyPage(
                    initialMode = settings.effectivePerAppMode,
                    initialPackages = settings.effectivePerAppPackages,
                    onBack = { page = SettingsPage.ROUTING },
                    onSave = { mode, pkgs ->
                        val err = onSetPerAppProxy(mode, pkgs)
                        if (err == null) page = SettingsPage.ROUTING
                        err
                    },
                )

                SettingsPage.NETWORK -> NetworkSettingsPage(
                    settings = settings,
                    showReconnect = needsReconnect && tunnelActive,
                    onBack = { page = SettingsPage.HUB },
                    onReconnect = onReconnect,
                    onSetAdBlockEnabled = onSetAdBlockEnabled,
                    onOpenAdBlockDns = { showAdBlockDnsDialog = true },
                    onOpenDns = { showDnsDialog = true },
                    onSetSplitRuDns = onSetSplitRuDns,
                    onOpenIpv6 = { showIpv6Dialog = true },
                    onSetBlockQuic = onSetBlockQuic,
                    onOpenMtu = { showMtuDialog = true },
                    onSetReconnectOnNetworkChange = onSetReconnectOnNetworkChange,
                )

                SettingsPage.PING -> PingSettingsPage(
                    settings = settings,
                    onBack = { page = SettingsPage.HUB },
                    onSetUseRealPing = onSetUseRealPing,
                    onOpenProbeUrl = { showProbeUrlDialog = true },
                    onOpenTcpTimeout = { showTcpTimeoutDialog = true },
                )

                SettingsPage.ABOUT -> BackupDiagnosticsPage(
                    settings = settings,
                    coreVersion = coreVersion,
                    rssMb = rssMb,
                    pssMb = pssMb,
                    diagNote = diagNote,
                    storageLoadError = storageLoadError,
                    showReconnect = needsReconnect && tunnelActive,
                    onBack = { page = SettingsPage.HUB },
                    onReconnect = onReconnect,
                    onSetDebugLogEnabled = onSetDebugLogEnabled,
                    onOpenDebugLog = { page = SettingsPage.DEBUG_LOG },
                    onCopyDiagnostics = {
                        copyToClipboard(context, "Avel diagnostics", onBuildDiagnostics())
                        diagNote = "Diagnostics copied (redacted)"
                    },
                    onOpenSystemVpn = {
                        try {
                            context.startActivity(
                                Intent(Settings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        } catch (_: Exception) {
                        }
                    },
                )

                SettingsPage.UPDATES -> UpdatesSettingsPage(
                    settings = settings,
                    updateState = updateState,
                    onBack = { page = SettingsPage.HUB },
                    onSetAutoCheck = onSetAppAutoUpdateCheck,
                    onCheckNow = onCheckAppUpdate,
                    onStartUpdate = onStartUpdate,
                    onCancelUpdate = onCancelUpdate,
                    onInstallUpdate = onInstallUpdate,
                )

                SettingsPage.DEBUG_LOG -> DebugLogPage(
                    onBack = { page = SettingsPage.ABOUT },
                    onClear = onClearDebugLog,
                )
            }
        }
    }

    if (showRuleEditor) {
        RuleEditorDialog(
            isEditing = editingRuleId != null,
            isAppMode = draftIsAppMode,
            pattern = draftPattern,
            selectedPackages = draftPackages,
            actionKind = draftActionKind,
            selectedNodeId = draftNodeId,
            error = draftError,
            nodes = state.nodes,
            perAppBypassActive = settings.effectivePerAppMode != PerAppMode.ALL,
            onModeChange = {
                draftIsAppMode = it
                draftError = null
            },
            onPatternChange = {
                draftPattern = it
                draftError = null
            },
            onPickApps = {
                showRuleEditor = false
                page = SettingsPage.RULE_APP_PICKER
            },
            onActionKindChange = {
                draftActionKind = it
                draftError = null
            },
            onNodeChange = {
                draftNodeId = it
                draftError = null
            },
            onDismiss = { showRuleEditor = false },
            onSave = {
                val target = if (draftActionKind == CustomRouteRule.TARGET_NODE_PREFIX) {
                    if (draftNodeId.isBlank()) {
                        draftError = "Select a target server"
                        return@RuleEditorDialog
                    }
                    CustomRouteRule.nodeTarget(draftNodeId)
                } else {
                    draftActionKind
                }
                val err = onSaveCustomRule(
                    editingRuleId,
                    if (draftIsAppMode) "" else draftPattern,
                    target,
                    if (draftIsAppMode) draftPackages.toList() else emptyList(),
                )
                if (err == null) {
                    showRuleEditor = false
                } else {
                    draftError = err
                }
            },
            onDelete = editingRuleId?.let { id ->
                {
                    onRemoveCustomRule(id)
                    showRuleEditor = false
                }
            },
        )
    }

    if (showDnsDialog) {
        DnsDialog(
            currentDns = settings.dnsServer,
            adBlockActive = settings.adBlockEnabled,
            adBlockDns = settings.effectiveAdBlockDns,
            onDismiss = { showDnsDialog = false },
            onSave = { dns ->
                val err = onSetDns(dns)
                if (err == null) showDnsDialog = false
                err
            },
        )
    }

    if (showAdBlockDnsDialog) {
        AdBlockDnsDialog(
            currentDns = settings.effectiveAdBlockDns,
            onDismiss = { showAdBlockDnsDialog = false },
            onSave = { dns ->
                val err = onSetAdBlockDns(dns)
                if (err == null) showAdBlockDnsDialog = false
                err
            },
        )
    }

    if (showMtuDialog) {
        MtuDialog(
            currentMtu = settings.mtu,
            onDismiss = { showMtuDialog = false },
            onSave = { mtu ->
                val err = onSetMtu(mtu)
                if (err == null) showMtuDialog = false
                err
            },
        )
    }

    if (showIpv6Dialog) {
        Ipv6ModeDialog(
            current = settings.effectiveIpv6Mode,
            onDismiss = { showIpv6Dialog = false },
            onSelect = { mode ->
                onSetIpv6Mode(mode)
                showIpv6Dialog = false
            },
        )
    }

    if (showDomainStrategyDialog) {
        DomainStrategyDialog(
            current = settings.effectiveDomainStrategy,
            onDismiss = { showDomainStrategyDialog = false },
            onSelect = { ds ->
                onSetDomainStrategy(ds)
                showDomainStrategyDialog = false
            },
        )
    }

    if (showSubIntervalDialog) {
        SubIntervalDialog(
            currentHours = settings.effectiveSubUpdateIntervalHours,
            onDismiss = { showSubIntervalDialog = false },
            onSelect = { h ->
                onSetSubUpdateIntervalHours(h)
                showSubIntervalDialog = false
            },
        )
    }

    if (showProbeUrlDialog) {
        ProbeUrlDialog(
            currentUrl = settings.effectivePingProbeUrl,
            onDismiss = { showProbeUrlDialog = false },
            onSave = { url ->
                val err = onSetPingProbeUrl(url)
                if (err == null) showProbeUrlDialog = false
                err
            },
        )
    }

    if (showTcpTimeoutDialog) {
        TcpTimeoutDialog(
            currentMs = settings.effectiveTcpPingTimeoutMs,
            onDismiss = { showTcpTimeoutDialog = false },
            onSelect = { ms ->
                onSetTcpPingTimeoutMs(ms)
                showTcpTimeoutDialog = false
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsHubPage(
    settings: AppSettings,
    enabledCustomCount: Int,
    updateState: UpdateState,
    pssMb: Double?,
    showReconnect: Boolean,
    onReconnect: () -> Unit,
    onOpen: (SettingsPage) -> Unit,
) {
    val listState = rememberLazyListState()
    val canScroll = listState.canScrollForward || listState.canScrollBackward
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(canScroll = { canScroll })
    Column(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
    ) {
        AvelCollapsingTopBar(
            title = "Settings",
            scrollBehavior = scrollBehavior,
            canScroll = canScroll,
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
        ) {
            if (showReconnect) {
                item(key = "reconnect_banner") {
                    ReconnectBanner(onReconnect = onReconnect)
                    Spacer(Modifier.height(12.dp))
                }
            }
            item(key = "grp_general") {
                AvelSettingsGroupHeader("General")
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AvelSettingsRow(
                        title = "Appearance",
                        subtitle = appearanceSummary(settings),
                        iconRes = R.drawable.ic_theme,
                        isFirst = true,
                        isLast = false,
                        showChevron = true,
                        onClick = { onOpen(SettingsPage.APPEARANCE) },
                    )
                    AvelSettingsRow(
                        title = "Subscriptions",
                        subtitle = subscriptionsSummary(settings),
                        iconRes = R.drawable.ic_refresh,
                        isFirst = false,
                        isLast = true,
                        showChevron = true,
                        onClick = { onOpen(SettingsPage.SUBSCRIPTIONS) },
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
            item(key = "grp_config") {
                AvelSettingsGroupHeader("Configuration")
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AvelSettingsRow(
                        title = "Routing",
                        subtitle = routingSummary(settings, enabledCustomCount),
                        iconRes = R.drawable.ic_routing,
                        isFirst = true,
                        isLast = false,
                        showChevron = true,
                        onClick = { onOpen(SettingsPage.ROUTING) },
                    )
                    AvelSettingsRow(
                        title = "Network",
                        subtitle = networkSummary(settings),
                        iconRes = R.drawable.ic_network,
                        isFirst = false,
                        isLast = false,
                        tabularSubtitle = true,
                        showChevron = true,
                        onClick = { onOpen(SettingsPage.NETWORK) },
                    )
                    AvelSettingsRow(
                        title = "Ping",
                        subtitle = pingSummary(settings),
                        iconRes = R.drawable.ic_bolt,
                        isFirst = false,
                        isLast = true,
                        tabularSubtitle = true,
                        showChevron = true,
                        onClick = { onOpen(SettingsPage.PING) },
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
            item(key = "grp_system") {
                AvelSettingsGroupHeader("System")
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AvelSettingsRow(
                        title = "Diagnostics",
                        subtitle = pssMb?.let { "Avel ${BuildConfig.VERSION_NAME} · ${"%.1f".format(it)} MB PSS" }
                            ?: "Avel ${BuildConfig.VERSION_NAME} · Native TUN",
                        iconRes = R.drawable.ic_info,
                        isFirst = true,
                        isLast = false,
                        tabularSubtitle = true,
                        showChevron = true,
                        onClick = { onOpen(SettingsPage.ABOUT) },
                    )
                    AvelSettingsRow(
                        title = "App updates",
                        subtitle = when (updateState) {
                            is UpdateState.Available -> "Update ${updateState.info.versionName} available"
                            is UpdateState.Downloading -> "Downloading ${updateState.info.versionName}…"
                            is UpdateState.Verifying -> "Verifying package…"
                            is UpdateState.ReadyToInstall -> "Update ${updateState.info.versionName} ready"
                            else -> "Version ${BuildConfig.VERSION_NAME}"
                        },
                        iconRes = R.drawable.ic_refresh,
                        isFirst = false,
                        isLast = true,
                        tabularSubtitle = true,
                        showChevron = true,
                        onClick = { onOpen(SettingsPage.UPDATES) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoutingSettingsPage(
    settings: AppSettings,
    enabledCustomCount: Int,
    totalCustomCount: Int,
    showReconnect: Boolean,
    onBack: () -> Unit,
    onReconnect: () -> Unit,
    onSetBypassLan: (Boolean) -> Unit,
    onSetBypassRu: (Boolean) -> Unit,
    onOpenDomainStrategy: () -> Unit,
    onOpenCustomRules: () -> Unit,
    onOpenPerApp: () -> Unit,
) {
    val listState = rememberLazyListState()
    val canScroll = listState.canScrollForward || listState.canScrollBackward
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(canScroll = { canScroll })
    Column(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
    ) {
        AvelCollapsingTopBar(
            title = "Routing",
            scrollBehavior = scrollBehavior,
            canScroll = canScroll,
            navigationIcon = { BackIconButton(onBack) },
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        ) {
            if (showReconnect) {
                item(key = "reconnect_banner") {
                    ReconnectBanner(onReconnect = onReconnect)
                    Spacer(Modifier.height(16.dp))
                }
            }
            item(key = "grp_traffic") {
                AvelSettingsGroupHeader("Traffic")
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AvelSettingsRow(
                        title = "Bypass LAN",
                        subtitle = "Keep local subnets direct",
                        isFirst = true,
                        isLast = false,
                        elevated = true,
                        checked = settings.isBypassLanEnabled,
                        onClick = { onSetBypassLan(!settings.isBypassLanEnabled) },
                    )
                    AvelSettingsRow(
                        title = "Bypass RU",
                        subtitle = "Compact .ru / .su / .rf (Zero-Geo)",
                        isFirst = false,
                        isLast = true,
                        elevated = true,
                        checked = settings.isBypassRuEnabled,
                        onClick = { onSetBypassRu(!settings.isBypassRuEnabled) },
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
            item(key = "grp_rules") {
                AvelSettingsGroupHeader("Rules and apps")
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AvelSettingsRow(
                        title = "Custom rules",
                        subtitle = when {
                            totalCustomCount == 0 -> "Route apps or domains to block, direct, or a server"
                            enabledCustomCount == totalCustomCount -> "$enabledCustomCount active · works with Bypass RU"
                            else -> "$enabledCustomCount/$totalCustomCount active · works with Bypass RU"
                        },
                        isFirst = true,
                        isLast = false,
                        elevated = true,
                        tabularSubtitle = true,
                        showChevron = true,
                        onClick = onOpenCustomRules,
                    )
                    AvelSettingsRow(
                        title = "Per-app proxy",
                        subtitle = perAppSubtitle(settings),
                        isFirst = false,
                        isLast = false,
                        elevated = true,
                        tabularSubtitle = true,
                        showChevron = true,
                        onClick = onOpenPerApp,
                    )
                    AvelSettingsRow(
                        title = "Domain strategy",
                        subtitle = if (settings.effectiveDomainStrategy == DomainStrategyMode.IP_IF_NON_MATCH) {
                            "IPIfNonMatch (extra DNS lookup for IP rules)"
                        } else {
                            "AsIs (no extra DNS lookup)"
                        },
                        isFirst = false,
                        isLast = true,
                        elevated = true,
                        showChevron = true,
                        onClick = onOpenDomainStrategy,
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Order: Block → LAN → Direct → QUIC → Specific server → Active server → Bypass RU → Default.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NetworkSettingsPage(
    settings: AppSettings,
    showReconnect: Boolean,
    onBack: () -> Unit,
    onReconnect: () -> Unit,
    onSetAdBlockEnabled: (Boolean) -> Unit,
    onOpenAdBlockDns: () -> Unit,
    onOpenDns: () -> Unit,
    onSetSplitRuDns: (Boolean) -> Unit,
    onOpenIpv6: () -> Unit,
    onSetBlockQuic: (Boolean) -> Unit,
    onOpenMtu: () -> Unit,
    onSetReconnectOnNetworkChange: (Boolean) -> Unit,
) {
    val listState = rememberLazyListState()
    val canScroll = listState.canScrollForward || listState.canScrollBackward
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(canScroll = { canScroll })
    Column(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
    ) {
        AvelCollapsingTopBar(
            title = "Network",
            scrollBehavior = scrollBehavior,
            canScroll = canScroll,
            navigationIcon = { BackIconButton(onBack) },
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        ) {
            if (showReconnect) {
                item(key = "reconnect_banner") {
                    ReconnectBanner(onReconnect = onReconnect)
                    Spacer(Modifier.height(16.dp))
                }
            }
            item(key = "grp_dns") {
                AvelSettingsGroupHeader("DNS and filtering")
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AvelSettingsRow(
                        title = "Ad blocking",
                        subtitle = "Uses ${settings.effectiveAdBlockDns} · may break some apps",
                        isFirst = true,
                        isLast = false,
                        elevated = true,
                        tabularSubtitle = true,
                        checked = settings.adBlockEnabled,
                        onClick = { onSetAdBlockEnabled(!settings.adBlockEnabled) },
                    )
                    AvelSettingsRow(
                        title = "AdBlock DNS",
                        subtitle = settings.effectiveAdBlockDns,
                        isFirst = false,
                        isLast = false,
                        elevated = true,
                        tabularSubtitle = true,
                        showChevron = true,
                        onClick = onOpenAdBlockDns,
                    )
                    AvelSettingsRow(
                        title = "DNS server",
                        subtitle = if (settings.adBlockEnabled) {
                            "Overridden while ad blocking is on (fallback: ${settings.dnsServer})"
                        } else {
                            settings.dnsServer
                        },
                        isFirst = false,
                        isLast = false,
                        elevated = true,
                        tabularSubtitle = true,
                        showChevron = true,
                        onClick = onOpenDns,
                    )
                    AvelSettingsRow(
                        title = "Split DNS for RU",
                        subtitle = "Resolve .ru / .su / .rf via ${XrayConfigBuilder.RU_DIRECT_DNS} directly",
                        isFirst = false,
                        isLast = true,
                        elevated = true,
                        tabularSubtitle = true,
                        checked = settings.isSplitRuDnsEnabled,
                        onClick = { onSetSplitRuDns(!settings.isSplitRuDnsEnabled) },
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
            item(key = "grp_transport") {
                AvelSettingsGroupHeader("IPv6 and transport")
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AvelSettingsRow(
                        title = "IPv6",
                        subtitle = when (settings.effectiveIpv6Mode) {
                            Ipv6Mode.IGNORE -> "Ignore (IPv4 only)"
                            Ipv6Mode.BLOCK -> "Block (prevent mobile IPv6 leaks)"
                            Ipv6Mode.TUNNEL -> "Tunnel (forward IPv6 to server)"
                        },
                        isFirst = true,
                        isLast = false,
                        elevated = true,
                        showChevron = true,
                        onClick = onOpenIpv6,
                    )
                    AvelSettingsRow(
                        title = "Block QUIC",
                        subtitle = "Drop UDP/443 for steadier TCP/TLS",
                        isFirst = false,
                        isLast = false,
                        elevated = true,
                        checked = settings.blockQuic,
                        onClick = { onSetBlockQuic(!settings.blockQuic) },
                    )
                    AvelSettingsRow(
                        title = "MTU",
                        subtitle = "${settings.mtu}",
                        isFirst = false,
                        isLast = false,
                        elevated = true,
                        tabularSubtitle = true,
                        showChevron = true,
                        onClick = onOpenMtu,
                    )
                    AvelSettingsRow(
                        title = "Reconnect on network switch",
                        subtitle = "Restart tunnel after Wi-Fi ↔ cellular change",
                        isFirst = false,
                        isLast = true,
                        elevated = true,
                        checked = settings.isReconnectOnNetworkChange,
                        onClick = { onSetReconnectOnNetworkChange(!settings.isReconnectOnNetworkChange) },
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Android Private DNS (DoT:853) bypasses tunnel DNS and ad blocking. Split DNS resolves RU domains without AdBlock filtering.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PingSettingsPage(
    settings: AppSettings,
    onBack: () -> Unit,
    onSetUseRealPing: (Boolean) -> Unit,
    onOpenProbeUrl: () -> Unit,
    onOpenTcpTimeout: () -> Unit,
) {
    val listState = rememberLazyListState()
    val canScroll = listState.canScrollForward || listState.canScrollBackward
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(canScroll = { canScroll })
    Column(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
    ) {
        AvelCollapsingTopBar(
            title = "Ping",
            scrollBehavior = scrollBehavior,
            canScroll = canScroll,
            navigationIcon = { BackIconButton(onBack) },
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        ) {
            item(key = "grp_probe") {
                AvelSettingsGroupHeader("Probe")
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AvelSettingsRow(
                        title = "Use Real ping by default",
                        subtitle = if (settings.useRealPing) {
                            "Real probe via Xray (slower, catches blocked routes)"
                        } else {
                            "TCP handshake (fast, default for Ping all and Home)"
                        },
                        isFirst = true,
                        isLast = false,
                        elevated = true,
                        checked = settings.useRealPing,
                        onClick = { onSetUseRealPing(!settings.useRealPing) },
                    )
                    AvelSettingsRow(
                        title = "Real probe URL",
                        subtitle = probeHostLabel(settings.effectivePingProbeUrl),
                        isFirst = false,
                        isLast = false,
                        elevated = true,
                        showChevron = true,
                        onClick = onOpenProbeUrl,
                    )
                    AvelSettingsRow(
                        title = "TCP ping timeout",
                        subtitle = "${settings.effectiveTcpPingTimeoutMs} ms",
                        isFirst = false,
                        isLast = true,
                        elevated = true,
                        tabularSubtitle = true,
                        showChevron = true,
                        onClick = onOpenTcpTimeout,
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Best on the Servers screen always runs Real ping regardless of default mode. TCP timeout applies to TCP handshake checks only.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }
}

@Composable
internal fun BackIconButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            painter = painterResource(R.drawable.ic_arrow_back),
            contentDescription = "Back",
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
internal fun ReconnectBanner(onReconnect: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Settings changed — reconnect to apply",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onReconnect) {
                Text("Reconnect", color = colors.primary)
            }
        }
    }
}

@Composable
internal fun InfoLine(label: String, value: String) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DnsDialog(
    currentDns: String,
    adBlockActive: Boolean,
    adBlockDns: String,
    onDismiss: () -> Unit,
    onSave: (String) -> String?,
) {
    val colors = MaterialTheme.colorScheme
    var text by remember(currentDns) { mutableStateOf(currentDns) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("DNS server") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (adBlockActive) {
                    Text(
                        text = "Ad blocking currently overrides DNS with $adBlockDns. This address is used when ad blocking is off.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DNS_PRESETS.forEach { ip ->
                        FilterChip(
                            selected = text.trim() == ip,
                            onClick = {
                                text = ip
                                error = null
                            },
                            label = {
                                Text(
                                    ip,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                )
                            },
                        )
                    }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        error = null
                    },
                    label = { Text("IPv4 or IPv6 address") },
                    isError = error != null,
                    supportingText = error?.let { msg -> { Text(msg) } },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { error = onSave(text) }) {
                Text("Save", color = colors.primary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun MtuDialog(
    currentMtu: Int,
    onDismiss: () -> Unit,
    onSave: (String) -> String?,
) {
    val colors = MaterialTheme.colorScheme
    var text by remember(currentMtu) { mutableStateOf(currentMtu.toString()) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("MTU") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    error = null
                },
                label = { Text("1400..9000") },
                isError = error != null,
                supportingText = error?.let { msg -> { Text(msg) } },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { error = onSave(text) }) {
                Text("Save", color = colors.primary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomRulesPage(
    rules: List<CustomRouteRule>,
    nodes: List<VlessNode>,
    perAppMode: PerAppMode,
    perAppPackages: Set<String>,
    showReconnect: Boolean,
    onBack: () -> Unit,
    onReconnect: () -> Unit,
    onAddRule: () -> Unit,
    onAddAppRule: () -> Unit,
    onEditRule: (CustomRouteRule) -> Unit,
    onToggleRule: (String, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    val nodeById = remember(nodes) { nodes.associateBy { it.id } }
    val appPkgsKey = remember(rules) {
        rules.flatMap { it.effectivePackages }.distinct().sorted()
    }
    var appLabels by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(appPkgsKey) {
        if (appPkgsKey.isNotEmpty()) {
            appLabels = loadAppLabels(context, appPkgsKey)
        }
    }

    val listState = rememberLazyListState()
    val canScroll = listState.canScrollForward || listState.canScrollBackward
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(canScroll = { canScroll })

    Column(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
    ) {
        AvelCollapsingTopBar(
            title = "Custom rules",
            scrollBehavior = scrollBehavior,
            canScroll = canScroll,
            navigationIcon = { BackIconButton(onBack) },
            actions = {
                IconButton(onClick = onAddRule) {
                    Icon(
                        painter = painterResource(R.drawable.ic_add),
                        contentDescription = "Add rule",
                        tint = colors.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
            },
        )

        if (rules.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (showReconnect) {
                    ReconnectBanner(onReconnect = onReconnect)
                    Spacer(Modifier.height(24.dp))
                }
                Text(
                    text = "No custom rules yet",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Route an entire app (for example YouTube) or specific domains to a chosen server while Bypass RU stays on.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = onAddAppRule) {
                        Text("Pick app")
                    }
                    Button(onClick = onAddRule) {
                        Text("Add domain")
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            ) {
                if (showReconnect) {
                    item(key = "reconnect_banner") {
                        ReconnectBanner(onReconnect = onReconnect)
                        Spacer(Modifier.height(16.dp))
                    }
                }
                item(key = "rules_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AvelSettingsGroupHeader("Rules · ${rules.size}", modifier = Modifier.weight(1f))
                        TextButton(onClick = onAddAppRule) {
                            Text("Pick app", color = colors.primary)
                        }
                    }
                }
                itemsIndexed(
                    items = rules,
                    key = { _, rule -> rule.id },
                ) { idx, rule ->
                    val isNodeTarget = rule.target.startsWith(CustomRouteRule.TARGET_NODE_PREFIX)
                    val targetNode = if (isNodeTarget) {
                        nodeById[rule.target.removePrefix(CustomRouteRule.TARGET_NODE_PREFIX)]
                    } else {
                        null
                    }
                    val targetLabel = when {
                        rule.target == CustomRouteRule.TARGET_BLOCK -> "Block"
                        rule.target == CustomRouteRule.TARGET_DIRECT -> "Direct"
                        rule.target == CustomRouteRule.TARGET_PROXY -> "Active server"
                        targetNode != null -> "→ ${targetNode.name}"
                        else -> "Server missing (fallback: default)"
                    }
                    val previewParts = mutableListOf<String>()
                    val pkgs = rule.effectivePackages
                    if (pkgs.isNotEmpty()) {
                        val names = pkgs.joinToString(", ") { appLabels[it] ?: it }
                        val prefix = if (pkgs.size == 1) "App: " else "Apps: "
                        previewParts.add(prefix + names)
                    }
                    val domainPreview = rule.pattern
                        .lineSequence()
                        .map { it.substringBefore('#').trim() }
                        .filter { it.isNotEmpty() }
                        .joinToString(", ")
                    if (domainPreview.isNotEmpty()) previewParts.add(domainPreview)
                    val preview = previewParts.joinToString(" · ")

                    val interaction = remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val shape = segmentedGroupShape(
                        isFirst = idx == 0,
                        isLast = idx == rules.lastIndex,
                        pressed = pressed,
                    )
                    if (idx > 0) {
                        Spacer(Modifier.height(4.dp))
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp)
                            .clip(shape)
                            .background(colors.avelGroupRowColor(pressed = pressed, elevated = true))
                            .clickable(
                                interactionSource = interaction,
                                indication = ripple(),
                            ) {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                onEditRule(rule)
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = targetLabel,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (isNodeTarget && targetNode == null) {
                                    colors.error
                                } else {
                                    colors.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val conflictText = when (perAppMode) {
                                PerAppMode.ALL -> null
                                PerAppMode.BYPASS -> pkgs.filter { it in perAppPackages }
                                    .takeIf { it.isNotEmpty() }
                                    ?.let { c -> "Skipped: bypassed in Per-app proxy (${c.joinToString(", ") { appLabels[it] ?: it }})" }
                                PerAppMode.ONLY -> pkgs.filter { it !in perAppPackages }
                                    .takeIf { it.isNotEmpty() }
                                    ?.let { c -> "Skipped: not in Only-selected apps (${c.joinToString(", ") { appLabels[it] ?: it }})" }
                            }
                            Text(
                                text = preview,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (conflictText != null && rule.enabled) {
                                Text(
                                    text = conflictText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.error,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        ExpressiveSwitch(
                            checked = rule.enabled,
                            onCheckedChange = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                onToggleRule(rule.id, it)
                            },
                        )
                    }
                }
                item(key = "rules_hint") {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "Always active alongside Bypass RU. App-based rules require Android 10+ and apply to apps entering the tunnel.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RuleAppPickerPage(
    initialPackages: Set<String>,
    onBack: () -> Unit,
    onDone: (Set<String>) -> Unit,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val initialSelected = remember(initialPackages) { initialPackages }
    var selected by remember(initialPackages) { mutableStateOf(initialPackages) }
    var searchQuery by remember { mutableStateOf("") }
    var showSystem by remember { mutableStateOf(false) }
    var apps by remember { mutableStateOf<List<InstalledAppItem>?>(null) }

    LaunchedEffect(Unit) {
        apps = loadLauncherApps(context)
    }

    val visibleApps = remember(apps, searchQuery, showSystem) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        apps.orEmpty().filter { item ->
            (showSystem || !item.isSystem) &&
                (q.isEmpty() ||
                    item.label.lowercase(Locale.ROOT).contains(q) ||
                    item.packageName.lowercase(Locale.ROOT).contains(q))
        }
    }
    val pinnedApps = remember(visibleApps, initialSelected) {
        visibleApps.filter { it.packageName in initialSelected }
    }
    val otherApps = remember(visibleApps, initialSelected) {
        visibleApps.filter { it.packageName !in initialSelected }
    }

    val listState = rememberLazyListState()
    val canScroll = listState.canScrollForward || listState.canScrollBackward
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(canScroll = { canScroll })

    Column(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
    ) {
        AvelCollapsingTopBar(
            title = "Pick apps",
            scrollBehavior = scrollBehavior,
            canScroll = canScroll,
            navigationIcon = { BackIconButton(onBack) },
            actions = {
                FilledTonalButton(
                    onClick = { onDone(selected) },
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    modifier = Modifier.padding(end = 8.dp),
                ) {
                    Text(if (selected.isEmpty()) "Done" else "Done (${selected.size})")
                }
            },
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            AppSearchPill(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = showSystem,
                    onClick = { showSystem = !showSystem },
                    label = { Text("System apps") },
                )
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = { selected = emptySet() },
                    enabled = selected.isNotEmpty(),
                ) {
                    Text("Clear")
                }
            }
        }

        val loaded = apps
        when {
            loaded == null -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(strokeWidth = 2.dp)
            }

            visibleApps.isEmpty() -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "No matching apps",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }

            else -> LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
            ) {
                if (pinnedApps.isNotEmpty()) {
                    item(key = "pick_hdr_selected") {
                        AvelSettingsGroupHeader("Selected · ${pinnedApps.count { it.packageName in selected }}")
                    }
                    itemsIndexed(
                        items = pinnedApps,
                        key = { _, item -> item.packageName },
                    ) { _, item ->
                        AppToggleRow(
                            item = item,
                            checked = item.packageName in selected,
                            onToggle = {
                                selected = if (item.packageName in selected) {
                                    selected - item.packageName
                                } else {
                                    selected + item.packageName
                                }
                            },
                        )
                    }
                    if (otherApps.isNotEmpty()) {
                        item(key = "pick_divider") {
                            HorizontalDivider(
                                color = colors.outlineVariant.copy(alpha = 0.45f),
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
                if (otherApps.isNotEmpty()) {
                    item(key = "pick_hdr_other") {
                        val title = when {
                            pinnedApps.isNotEmpty() -> "Other apps"
                            selected.isNotEmpty() -> "Apps · ${selected.size} selected"
                            else -> "Apps · ${otherApps.size}"
                        }
                        AvelSettingsGroupHeader(title)
                    }
                    itemsIndexed(
                        items = otherApps,
                        key = { _, item -> item.packageName },
                    ) { _, item ->
                        AppToggleRow(
                            item = item,
                            checked = item.packageName in selected,
                            onToggle = {
                                selected = if (item.packageName in selected) {
                                    selected - item.packageName
                                } else {
                                    selected + item.packageName
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun RuleEditorDialog(
    isEditing: Boolean,
    isAppMode: Boolean,
    pattern: String,
    selectedPackages: Set<String>,
    actionKind: String,
    selectedNodeId: String,
    error: String?,
    nodes: List<VlessNode>,
    perAppBypassActive: Boolean,
    onModeChange: (Boolean) -> Unit,
    onPatternChange: (String) -> Unit,
    onPickApps: () -> Unit,
    onActionKindChange: (String) -> Unit,
    onNodeChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val pkgsList = remember(selectedPackages) { selectedPackages.sorted() }
    var appLabels by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(pkgsList) {
        if (pkgsList.isNotEmpty()) {
            appLabels = loadAppLabels(context, pkgsList)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEditing) "Edit rule" else "New rule") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = !isAppMode,
                        onClick = { onModeChange(false) },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        label = { Text("Domains") },
                    )
                    SegmentedButton(
                        selected = isAppMode,
                        onClick = { onModeChange(true) },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        label = { Text("Apps") },
                    )
                }

                if (isAppMode) {
                    val summary = if (pkgsList.isEmpty()) {
                        "Tap to choose installed apps"
                    } else {
                        pkgsList.joinToString(", ") { appLabels[it] ?: it }
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(onClick = onPickApps),
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surfaceContainerHigh,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = if (pkgsList.isEmpty()) "Select apps" else "${pkgsList.size} app${if (pkgsList.size == 1) "" else "s"} selected",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.onSurface,
                                )
                                Text(
                                    text = summary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Icon(
                                painter = painterResource(R.drawable.ic_chevron_right),
                                contentDescription = null,
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                        Text(
                            text = "App routing requires Android 10 or newer.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.error,
                        )
                    } else if (perAppBypassActive) {
                        Text(
                            text = "Apps excluded in Per-app proxy skip custom rules.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    if (error != null) {
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.error,
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = pattern,
                        onValueChange = onPatternChange,
                        label = { Text("Domains, IPs, or CIDRs") },
                        placeholder = { Text("youtube.com, googlevideo.com\nytimg.com, youtu.be") },
                        isError = error != null,
                        supportingText = error?.let { msg -> { Text(msg) } },
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    listOf(
                        CustomRouteRule.TARGET_BLOCK to "Block",
                        CustomRouteRule.TARGET_DIRECT to "Direct",
                        CustomRouteRule.TARGET_PROXY to "Active",
                        CustomRouteRule.TARGET_NODE_PREFIX to "Server",
                    ).forEach { (kind, label) ->
                        FilterChip(
                            selected = actionKind == kind,
                            onClick = { onActionKindChange(kind) },
                            label = { Text(label) },
                        )
                    }
                }

                if (actionKind == CustomRouteRule.TARGET_NODE_PREFIX) {
                    if (nodes.isEmpty()) {
                        Text(
                            text = "Add a server first to route rules to a specific node.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 180.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            itemsIndexed(nodes, key = { _, n -> n.id }) { _, node ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onNodeChange(node.id) }
                                        .padding(vertical = 4.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(
                                        selected = selectedNodeId == node.id,
                                        onClick = null,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = node.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = node.address,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onSave) {
                Text("Save", color = colors.primary)
            }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("Delete", color = colors.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        },
    )
}

private data class InstalledAppItem(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
    val icon: ImageBitmap?,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PerAppProxyPage(
    initialMode: PerAppMode,
    initialPackages: Set<String>,
    onBack: () -> Unit,
    onSave: (PerAppMode, Set<String>) -> String?,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val initialSelected = remember(initialPackages) { initialPackages }
    var mode by remember(initialMode) { mutableStateOf(initialMode) }
    var selected by remember(initialPackages) { mutableStateOf(initialPackages) }
    var searchQuery by remember { mutableStateOf("") }
    var showSystem by remember { mutableStateOf(false) }
    var apps by remember { mutableStateOf<List<InstalledAppItem>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val hasChanges = mode != initialMode || selected != initialPackages

    LaunchedEffect(Unit) {
        apps = loadLauncherApps(context)
    }

    val visibleApps = remember(apps, searchQuery, showSystem) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        apps.orEmpty().filter { item ->
            (showSystem || !item.isSystem) &&
                (q.isEmpty() ||
                    item.label.lowercase(Locale.ROOT).contains(q) ||
                    item.packageName.lowercase(Locale.ROOT).contains(q))
        }
    }
    // Pin apps that were selected when the page opened so rows do not jump mid-toggle.
    val pinnedApps = remember(visibleApps, initialSelected) {
        visibleApps.filter { it.packageName in initialSelected }
    }
    val otherApps = remember(visibleApps, initialSelected) {
        visibleApps.filter { it.packageName !in initialSelected }
    }

    val listState = rememberLazyListState()
    val canScroll = mode != PerAppMode.ALL && (listState.canScrollForward || listState.canScrollBackward)
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(canScroll = { canScroll })

    Column(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
    ) {
        AvelCollapsingTopBar(
            title = "Per-app proxy",
            scrollBehavior = scrollBehavior,
            canScroll = canScroll,
            navigationIcon = { BackIconButton(onBack) },
            actions = {
                if (hasChanges) {
                    FilledTonalButton(
                        onClick = { error = onSave(mode, selected) },
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        modifier = Modifier.padding(end = 8.dp),
                    ) {
                        Text("Save")
                    }
                } else {
                    TextButton(
                        onClick = { error = onSave(mode, selected) },
                        enabled = false,
                        modifier = Modifier.padding(end = 4.dp),
                    ) {
                        Text("Save")
                    }
                }
            },
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                PerAppMode.entries.forEachIndexed { idx, entry ->
                    val shortLabel = when (entry) {
                        PerAppMode.ALL -> "All"
                        PerAppMode.BYPASS -> "Bypass"
                        PerAppMode.ONLY -> "Only"
                    }
                    SegmentedButton(
                        selected = mode == entry,
                        onClick = {
                            mode = entry
                            error = null
                        },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = PerAppMode.entries.size),
                        label = { Text(shortLabel) },
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = when (mode) {
                    PerAppMode.ALL -> "All device apps use the tunnel. Avel is always excluded."
                    PerAppMode.BYPASS -> "Selected apps bypass the tunnel directly."
                    PerAppMode.ONLY -> "Only selected apps use the tunnel."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )

            if (error != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = error.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.error,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            if (mode != PerAppMode.ALL) {
                Spacer(Modifier.height(12.dp))
                AppSearchPill(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = showSystem,
                        onClick = { showSystem = !showSystem },
                        label = { Text("System apps") },
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = {
                            selected = selected + visibleApps.map { it.packageName }
                            error = null
                        },
                        enabled = visibleApps.isNotEmpty(),
                    ) {
                        Text("Select all")
                    }
                    TextButton(
                        onClick = {
                            selected = selected - visibleApps.map { it.packageName }.toSet()
                        },
                        enabled = visibleApps.any { it.packageName in selected },
                    ) {
                        Text("Clear")
                    }
                }
            }
        }

        if (mode != PerAppMode.ALL) {
            val loaded = apps
            when {
                loaded == null -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(strokeWidth = 2.dp)
                }

                visibleApps.isEmpty() -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "No matching apps",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }

                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                ) {
                    if (pinnedApps.isNotEmpty()) {
                        item(key = "hdr_selected") {
                            val selectedPinned = pinnedApps.count { it.packageName in selected }
                            AvelSettingsGroupHeader("Selected · $selectedPinned")
                        }
                        itemsIndexed(
                            items = pinnedApps,
                            key = { _, item -> item.packageName },
                        ) { _, item ->
                            AppToggleRow(
                                item = item,
                                checked = item.packageName in selected,
                                onToggle = {
                                    selected = if (item.packageName in selected) {
                                        selected - item.packageName
                                    } else {
                                        selected + item.packageName
                                    }
                                    error = null
                                },
                            )
                        }
                        if (otherApps.isNotEmpty()) {
                            item(key = "divider_groups") {
                                HorizontalDivider(
                                    color = colors.outlineVariant.copy(alpha = 0.45f),
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }

                    if (otherApps.isNotEmpty()) {
                        item(key = "hdr_other") {
                            val title = when {
                                pinnedApps.isNotEmpty() -> "Other apps"
                                selected.isNotEmpty() -> "Apps · ${selected.size} selected"
                                else -> "Apps · ${otherApps.size}"
                            }
                            AvelSettingsGroupHeader(title)
                        }
                        itemsIndexed(
                            items = otherApps,
                            key = { _, item -> item.packageName },
                        ) { _, item ->
                            AppToggleRow(
                                item = item,
                                checked = item.packageName in selected,
                                onToggle = {
                                    selected = if (item.packageName in selected) {
                                        selected - item.packageName
                                    } else {
                                        selected + item.packageName
                                    }
                                    error = null
                                },
                            )
                        }
                    }
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun AppSearchPill(
    query: String,
    onQueryChange: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        shape = RoundedCornerShape(28.dp),
        color = colors.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_search),
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = "Search apps",
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "Clear search",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AppToggleRow(
    item: InstalledAppItem,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onToggle()
                },
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (item.icon != null) {
            Image(
                bitmap = item.icon,
                contentDescription = null,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp)),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surfaceContainerHighest),
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = item.label,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.packageName,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        ExpressiveSwitch(
            checked = checked,
            onCheckedChange = null,
            modifier = Modifier.clearAndSetSemantics { },
        )
    }
}

private suspend fun loadLauncherApps(context: Context): List<InstalledAppItem> = withContext(Dispatchers.IO) {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val resolved = pm.queryIntentActivities(intent, 0)
    val byPkg = LinkedHashMap<String, InstalledAppItem>()
    val iconPx = 128

    resolved.forEach { ri ->
        val ai = ri.activityInfo?.applicationInfo ?: return@forEach
        val pkg = ai.packageName
        if (pkg == context.packageName || byPkg.containsKey(pkg)) return@forEach
        val label = runCatching { ri.loadLabel(pm).toString() }.getOrNull().orEmpty().ifBlank { pkg }
        val isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
            (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
        val bmp = runCatching {
            val d = ri.loadIcon(pm)
            val b = Bitmap.createBitmap(iconPx, iconPx, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            d.setBounds(0, 0, iconPx, iconPx)
            d.draw(c)
            b.asImageBitmap()
        }.getOrNull()
        byPkg[pkg] = InstalledAppItem(
            packageName = pkg,
            label = label,
            isSystem = isSystem,
            icon = bmp,
        )
    }

    byPkg.values.sortedBy { it.label.lowercase(Locale.getDefault()) }
}

private suspend fun loadAppLabels(
    context: Context,
    packages: List<String>,
): Map<String, String> = withContext(Dispatchers.IO) {
    val pm = context.packageManager
    val out = HashMap<String, String>(packages.size)
    packages.forEach { pkg ->
        val label = runCatching {
            val ai = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(ai).toString()
        }.getOrNull().orEmpty().ifBlank { pkg }
        out[pkg] = label
    }
    out
}

private fun routingSummary(settings: AppSettings, enabledCustomCount: Int): String {
    val parts = mutableListOf<String>()
    if (settings.isBypassLanEnabled) parts.add("Bypass LAN")
    if (settings.isBypassRuEnabled) parts.add("Bypass RU")
    if (enabledCustomCount > 0) parts.add("$enabledCustomCount rule${if (enabledCustomCount == 1) "" else "s"}")
    val appCount = settings.effectivePerAppPackages.size
    when (settings.effectivePerAppMode) {
        PerAppMode.ALL -> Unit
        PerAppMode.BYPASS -> parts.add("Bypass $appCount app${if (appCount == 1) "" else "s"}")
        PerAppMode.ONLY -> parts.add("Only $appCount app${if (appCount == 1) "" else "s"}")
    }
    return if (parts.isEmpty()) "Global" else parts.joinToString(" · ")
}

private fun appearanceSummary(settings: AppSettings): String {
    val parts = mutableListOf(settings.effectiveThemeMode.label)
    if (settings.isAmoledBlack && settings.effectiveThemeMode != ThemeMode.LIGHT) parts.add("AMOLED")
    parts.add(if (settings.isDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) "Dynamic" else "Graphite")
    return parts.joinToString(" · ")
}

private fun subscriptionsSummary(settings: AppSettings): String {
    val parts = mutableListOf<String>()
    if (settings.isSubAutoUpdateEnabled) {
        parts.add("Auto (${formatSubInterval(settings.effectiveSubUpdateIntervalHours)})")
        if (settings.isSubWifiOnly) parts.add("Wi-Fi")
    } else {
        parts.add("Manual updates")
    }
    if (settings.isDefaultSendHwid) parts.add("HWID on")
    return parts.joinToString(" · ")
}

private fun pingSummary(settings: AppSettings): String {
    val mode = if (settings.useRealPing) "Real" else "TCP"
    return "$mode · ${settings.effectiveTcpPingTimeoutMs} ms · Best: Real"
}

private fun probeHostLabel(url: String): String = when (url.trim()) {
    CoreProbe.DEFAULT_PROBE_URL -> "Google (gstatic)"
    CoreProbe.CLOUDFLARE_PROBE_URL -> "Cloudflare"
    CoreProbe.FIREFOX_PROBE_URL -> "Firefox"
    else -> url
}

private fun networkSummary(settings: AppSettings): String {
    val parts = mutableListOf<String>()
    if (settings.adBlockEnabled) {
        parts.add("AdBlock")
    } else {
        parts.add("DNS ${settings.dnsServer}")
    }
    if (settings.effectiveIpv6Mode != Ipv6Mode.IGNORE) {
        parts.add("IPv6 ${settings.effectiveIpv6Mode.label}")
    }
    if (settings.blockQuic) {
        parts.add("No QUIC")
    }
    parts.add("MTU ${settings.mtu}")
    return parts.joinToString(" · ")
}

private fun perAppSubtitle(settings: AppSettings): String {
    val count = settings.effectivePerAppPackages.size
    return when (settings.effectivePerAppMode) {
        PerAppMode.ALL -> "All apps"
        PerAppMode.BYPASS -> if (count == 0) "Bypass selected (none)" else "Bypass $count app${if (count == 1) "" else "s"}"
        PerAppMode.ONLY -> if (count == 0) "Only selected (none)" else "Only $count app${if (count == 1) "" else "s"}"
    }
}
