package io.github.nikolaevichsmor.avel.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nikolaevichsmor.avel.BuildConfig
import io.github.nikolaevichsmor.avel.core.CoreProbe
import io.github.nikolaevichsmor.avel.core.DebugLogBuffer
import io.github.nikolaevichsmor.avel.core.XrayConfigBuilder
import io.github.nikolaevichsmor.avel.model.AppSettings
import io.github.nikolaevichsmor.avel.model.DomainStrategyMode
import io.github.nikolaevichsmor.avel.model.Ipv6Mode
import io.github.nikolaevichsmor.avel.model.ThemeMode
import io.github.nikolaevichsmor.avel.ui.components.AvelCollapsingTopBar
import io.github.nikolaevichsmor.avel.ui.components.AvelSettingsGroupHeader
import io.github.nikolaevichsmor.avel.ui.components.AvelSettingsRow
import io.github.nikolaevichsmor.avel.ui.components.avelGroupRowColor
import io.github.nikolaevichsmor.avel.update.AppUpdateInfo
import io.github.nikolaevichsmor.avel.update.UpdateState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppearanceSettingsPage(
    settings: AppSettings,
    onBack: () -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetAmoledBlack: (Boolean) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
) {
    val listState = rememberLazyListState()
    val canScroll = listState.canScrollForward || listState.canScrollBackward
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(canScroll = { canScroll })
    val dynamicSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val amoledEnabled = settings.effectiveThemeMode != ThemeMode.LIGHT

    Column(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
    ) {
        AvelCollapsingTopBar(
            title = "Appearance",
            scrollBehavior = scrollBehavior,
            canScroll = canScroll,
            navigationIcon = { BackIconButton(onBack) },
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        ) {
            item(key = "grp_theme") {
                AvelSettingsGroupHeader("Theme")
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    ThemeMode.entries.forEachIndexed { idx, mode ->
                        SegmentedButton(
                            selected = settings.effectiveThemeMode == mode,
                            onClick = { onSetThemeMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = ThemeMode.entries.size),
                            label = { Text(mode.label) },
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
            item(key = "grp_style") {
                AvelSettingsGroupHeader("Style")
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AvelSettingsRow(
                        title = "AMOLED pure black",
                        subtitle = "True #000000 background in dark theme",
                        isFirst = true,
                        isLast = false,
                        elevated = true,
                        enabled = amoledEnabled,
                        checked = settings.isAmoledBlack,
                        onClick = { onSetAmoledBlack(!settings.isAmoledBlack) },
                    )
                    AvelSettingsRow(
                        title = "Dynamic color",
                        subtitle = if (dynamicSupported) {
                            "Follows system palette (off uses Avel Graphite)"
                        } else {
                            "Requires Android 12 or newer (using Graphite)"
                        },
                        isFirst = false,
                        isLast = true,
                        elevated = true,
                        enabled = dynamicSupported,
                        checked = settings.isDynamicColor && dynamicSupported,
                        onClick = { onSetDynamicColor(!settings.isDynamicColor) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SubscriptionsSettingsPage(
    settings: AppSettings,
    onBack: () -> Unit,
    onSetSubAutoUpdate: (Boolean) -> Unit,
    onOpenInterval: () -> Unit,
    onSetSubWifiOnly: (Boolean) -> Unit,
    onSetDefaultSendHwid: (Boolean) -> Unit,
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
            title = "Subscriptions",
            scrollBehavior = scrollBehavior,
            canScroll = canScroll,
            navigationIcon = { BackIconButton(onBack) },
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        ) {
            item(key = "grp_updates") {
                AvelSettingsGroupHeader("Updates")
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AvelSettingsRow(
                        title = "Auto-update on launch",
                        subtitle = "Refresh due subscriptions when opening Avel",
                        isFirst = true,
                        isLast = false,
                        elevated = true,
                        checked = settings.isSubAutoUpdateEnabled,
                        onClick = { onSetSubAutoUpdate(!settings.isSubAutoUpdateEnabled) },
                    )
                    AvelSettingsRow(
                        title = "Update interval",
                        subtitle = formatSubInterval(settings.effectiveSubUpdateIntervalHours),
                        isFirst = false,
                        isLast = false,
                        elevated = true,
                        enabled = settings.isSubAutoUpdateEnabled,
                        showChevron = true,
                        onClick = onOpenInterval,
                    )
                    AvelSettingsRow(
                        title = "Wi-Fi only",
                        subtitle = "Skip auto-update on cellular data",
                        isFirst = false,
                        isLast = true,
                        elevated = true,
                        enabled = settings.isSubAutoUpdateEnabled,
                        checked = settings.isSubWifiOnly,
                        onClick = { onSetSubWifiOnly(!settings.isSubWifiOnly) },
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
            item(key = "grp_privacy") {
                AvelSettingsGroupHeader("Privacy")
                AvelSettingsRow(
                    title = "Send x-hwid by default",
                    subtitle = "Default toggle when adding new subscriptions",
                    isFirst = true,
                    isLast = true,
                    elevated = true,
                    checked = settings.isDefaultSendHwid,
                    onClick = { onSetDefaultSendHwid(!settings.isDefaultSendHwid) },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BackupDiagnosticsPage(
    settings: AppSettings,
    coreVersion: String,
    rssMb: Double?,
    pssMb: Double?,
    diagNote: String?,
    storageLoadError: Boolean,
    showReconnect: Boolean,
    onBack: () -> Unit,
    onReconnect: () -> Unit,
    onSetDebugLogEnabled: (Boolean) -> Unit,
    onOpenDebugLog: () -> Unit,
    onCopyDiagnostics: () -> Unit,
    onOpenSystemVpn: () -> Unit,
) {
    val listState = rememberLazyListState()
    val canScroll = listState.canScrollForward || listState.canScrollBackward
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(canScroll = { canScroll })
    val colors = MaterialTheme.colorScheme
    val memoryText = "PSS ${pssMb?.let { "%.1f".format(it) } ?: "—"} · RSS ${rssMb?.let { "%.1f".format(it) } ?: "—"} MB"
    val facts = listOf(
        "App version" to BuildConfig.VERSION_NAME,
        "Core" to coreVersion,
        "Memory" to memoryText,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
    ) {
        AvelCollapsingTopBar(
            title = "Diagnostics",
            scrollBehavior = scrollBehavior,
            canScroll = canScroll,
            navigationIcon = { BackIconButton(onBack) },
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
            if (storageLoadError) {
                item(key = "storage_error_banner") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = colors.errorContainer,
                    ) {
                        Text(
                            text = "Encrypted state could not be unlocked by Android Keystore. The existing file on disk was preserved.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onErrorContainer,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
            item(key = "grp_diag") {
                AvelSettingsGroupHeader("Logs")
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AvelSettingsRow(
                        title = "Debug log (RAM only)",
                        subtitle = "Debug level in RAM · access log off",
                        isFirst = true,
                        isLast = false,
                        elevated = true,
                        checked = settings.isDebugLogEnabled,
                        onClick = { onSetDebugLogEnabled(!settings.isDebugLogEnabled) },
                    )
                    AvelSettingsRow(
                        title = "View log",
                        subtitle = if (settings.isDebugLogEnabled) "Redacted own-PID events" else "Turn on debug log for details",
                        isFirst = false,
                        isLast = false,
                        elevated = true,
                        showChevron = true,
                        onClick = onOpenDebugLog,
                    )
                    AvelSettingsRow(
                        title = "Copy diagnostics",
                        subtitle = "Redacted summary (no URLs or UUIDs)",
                        isFirst = false,
                        isLast = true,
                        elevated = true,
                        showChevron = true,
                        onClick = onCopyDiagnostics,
                    )
                }
                if (!diagNote.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = diagNote,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
            item(key = "grp_facts") {
                AvelSettingsGroupHeader("Build and runtime")
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = colors.avelGroupRowColor(pressed = false, elevated = true),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        facts.forEach { (label, value) ->
                            InfoLine(label, value)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            item(key = "grp_system_links") {
                AvelSettingsGroupHeader("System")
                AvelSettingsRow(
                    title = "System VPN settings",
                    subtitle = "Always-on VPN and system lock controls",
                    isFirst = true,
                    isLast = true,
                    elevated = true,
                    showChevron = true,
                    onClick = onOpenSystemVpn,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Without root, split tunneling cannot hide tun0, /proc/net/route, or VpnService queries from apps.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DebugLogPage(
    onBack: () -> Unit,
    onClear: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var reloadTick by remember { mutableIntStateOf(0) }
    var text by remember { mutableStateOf("Loading…") }
    var statusText by remember { mutableStateOf("") }
    var cleared by remember { mutableStateOf(false) }

    LaunchedEffect(reloadTick) {
        val shouldClear = cleared
        cleared = false
        statusText = if (shouldClear) "Clearing…" else "Updating…"
        val result = withContext(Dispatchers.IO) {
            if (shouldClear) {
                onClear()
                DebugLogBuffer.clearWithLogcatSnapshot()
            }
            DebugLogBuffer.readCombinedLog()
        }
        text = result
        val ts = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
        statusText = if (shouldClear) "Cleared $ts" else "Updated $ts"
    }

    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()
    val canScroll = vScroll.canScrollForward || vScroll.canScrollBackward
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(canScroll = { canScroll })

    Column(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
    ) {
        AvelCollapsingTopBar(
            title = "Debug log",
            scrollBehavior = scrollBehavior,
            canScroll = canScroll,
            navigationIcon = { BackIconButton(onBack) },
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TextButton(onClick = { reloadTick++ }) { Text("Refresh") }
            TextButton(onClick = {
                copyToClipboard(context, "Avel log", text)
                statusText = "Copied"
            }) { Text("Copy") }
            TextButton(onClick = {
                cleared = true
                reloadTick++
            }) { Text("Clear") }
            Spacer(Modifier.weight(1f))
            if (statusText.isNotEmpty()) {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        SelectionContainer {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = colors.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(vScroll)
                    .horizontalScroll(hScroll)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
internal fun SubIntervalDialog(
    currentHours: Int,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    val options = listOf(
        0 to "Server header (fallback 24h)",
        6 to "Every 6 hours",
        12 to "Every 12 hours",
        24 to "Every 24 hours",
    )
    RadioChoiceDialog(
        title = "Update interval",
        options = options,
        selected = currentHours,
        onDismiss = onDismiss,
        onSelect = onSelect,
    )
}

@Composable
internal fun Ipv6ModeDialog(
    current: Ipv6Mode,
    onDismiss: () -> Unit,
    onSelect: (Ipv6Mode) -> Unit,
) {
    val options = listOf(
        Ipv6Mode.IGNORE to "Ignore (IPv4 tunnel only)",
        Ipv6Mode.BLOCK to "Block (route ::/0 to blackhole)",
        Ipv6Mode.TUNNEL to "Tunnel (forward IPv6 to server)",
    )
    RadioChoiceDialog(
        title = "IPv6",
        options = options,
        selected = current,
        onDismiss = onDismiss,
        onSelect = onSelect,
    )
}

@Composable
internal fun DomainStrategyDialog(
    current: DomainStrategyMode,
    onDismiss: () -> Unit,
    onSelect: (DomainStrategyMode) -> Unit,
) {
    val options = listOf(
        DomainStrategyMode.AS_IS to "AsIs (no extra DNS lookup)",
        DomainStrategyMode.IP_IF_NON_MATCH to "IPIfNonMatch (resolve for IP/CIDR rules)",
    )
    RadioChoiceDialog(
        title = "Domain strategy",
        options = options,
        selected = current,
        onDismiss = onDismiss,
        onSelect = onSelect,
    )
}

@Composable
internal fun TcpTimeoutDialog(
    currentMs: Int,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    val options = listOf(
        1500 to "1500 ms (fast)",
        2500 to "2500 ms (default)",
        4000 to "4000 ms (slow mobile)",
    )
    RadioChoiceDialog(
        title = "TCP ping timeout",
        options = options,
        selected = currentMs,
        onDismiss = onDismiss,
        onSelect = onSelect,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AdBlockDnsDialog(
    currentDns: String,
    onDismiss: () -> Unit,
    onSave: (String) -> String?,
) {
    val colors = MaterialTheme.colorScheme
    var text by remember(currentDns) { mutableStateOf(currentDns) }
    var error by remember { mutableStateOf<String?>(null) }
    val presets = listOf(
        XrayConfigBuilder.ADBLOCK_DNS to "AdGuard",
        "76.76.2.2" to "ControlD",
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("AdBlock DNS") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEach { (ip, label) ->
                        FilterChip(
                            selected = text.trim() == ip,
                            onClick = {
                                text = ip
                                error = null
                            },
                            label = {
                                Text(
                                    "$label ($ip)",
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
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProbeUrlDialog(
    currentUrl: String,
    onDismiss: () -> Unit,
    onSave: (String) -> String?,
) {
    val colors = MaterialTheme.colorScheme
    var text by remember(currentUrl) { mutableStateOf(currentUrl) }
    var error by remember { mutableStateOf<String?>(null) }
    val presets = listOf(
        CoreProbe.DEFAULT_PROBE_URL to "Google",
        CoreProbe.CLOUDFLARE_PROBE_URL to "Cloudflare",
        CoreProbe.FIREFOX_PROBE_URL to "Firefox",
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Real probe URL") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEach { (url, label) ->
                        FilterChip(
                            selected = text.trim() == url,
                            onClick = {
                                text = url
                                error = null
                            },
                            label = { Text(label) },
                        )
                    }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        error = null
                    },
                    label = { Text("HTTPS URL") },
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
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun <T> RadioChoiceDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onDismiss: () -> Unit,
    onSelect: (T) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                options.forEach { (value, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelect(value) }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = value == selected, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

internal fun formatSubInterval(hours: Int): String = when (hours) {
    6 -> "Every 6 h"
    12 -> "Every 12 h"
    24 -> "Every 24 h"
    else -> "Server header (fallback 24h)"
}

internal fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UpdatesSettingsPage(
    settings: AppSettings,
    updateState: UpdateState,
    onBack: () -> Unit,
    onSetAutoCheck: (Boolean) -> Unit,
    onCheckNow: () -> Unit,
    onStartUpdate: (AppUpdateInfo) -> Unit,
    onCancelUpdate: () -> Unit,
    onInstallUpdate: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val listState = rememberLazyListState()
    val canScroll = listState.canScrollForward || listState.canScrollBackward
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(canScroll = { canScroll })

    val isBusy = updateState is UpdateState.Checking ||
        updateState is UpdateState.Downloading ||
        updateState is UpdateState.Verifying

    val statusSubtitle = when (updateState) {
        UpdateState.Idle -> "Current: ${BuildConfig.VERSION_NAME}"
        is UpdateState.Checking -> "Checking GitHub Releases…"
        is UpdateState.UpToDate -> "Up to date (${BuildConfig.VERSION_NAME})"
        is UpdateState.Available -> "Update ${updateState.info.versionName} available"
        is UpdateState.Downloading -> "Downloading ${updateState.info.versionName}…"
        is UpdateState.Verifying -> "Verifying package…"
        is UpdateState.ReadyToInstall -> "Update ${updateState.info.versionName} ready to install"
        is UpdateState.Error -> "Check failed: ${updateState.message}"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
    ) {
        AvelCollapsingTopBar(
            title = "App updates",
            scrollBehavior = scrollBehavior,
            canScroll = canScroll,
            navigationIcon = { BackIconButton(onBack) },
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        ) {
            item(key = "grp_app_updates") {
                AvelSettingsGroupHeader("Updates")
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AvelSettingsRow(
                        title = "Check automatically",
                        subtitle = "Check GitHub Releases once a day on launch",
                        isFirst = true,
                        isLast = false,
                        elevated = true,
                        checked = settings.isAppAutoUpdateCheckEnabled,
                        onClick = { onSetAutoCheck(!settings.isAppAutoUpdateCheckEnabled) },
                    )
                    AvelSettingsRow(
                        title = "Check for updates",
                        subtitle = statusSubtitle,
                        isFirst = false,
                        isLast = true,
                        elevated = true,
                        tabularSubtitle = true,
                        enabled = !isBusy,
                        showChevron = !isBusy,
                        onClick = onCheckNow,
                    )
                }
                Spacer(Modifier.height(16.dp))
            }

            if (updateState is UpdateState.Available ||
                updateState is UpdateState.Downloading ||
                updateState is UpdateState.Verifying ||
                updateState is UpdateState.ReadyToInstall
            ) {
                item(key = "update_action_card") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = colors.secondaryContainer,
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            when (updateState) {
                                is UpdateState.Available -> {
                                    Text(
                                        text = "Avel ${updateState.info.versionName}",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = colors.onSecondaryContainer,
                                    )
                                    if (updateState.info.notes.isNotBlank()) {
                                        Text(
                                            text = updateState.info.notes,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.onSecondaryContainer.copy(alpha = 0.85f),
                                        )
                                    }
                                    Button(
                                        onClick = { onStartUpdate(updateState.info) },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text("Download and verify")
                                    }
                                }
                                is UpdateState.Downloading -> {
                                    val progress = if (updateState.totalBytes > 0L) {
                                        (updateState.downloadedBytes.toFloat() / updateState.totalBytes.toFloat()).coerceIn(0f, 1f)
                                    } else {
                                        null
                                    }
                                    val sizeText = if (updateState.totalBytes > 0L) {
                                        "${formatUpdateBytes(updateState.downloadedBytes)} / ${formatUpdateBytes(updateState.totalBytes)}"
                                    } else {
                                        formatUpdateBytes(updateState.downloadedBytes)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "Downloading ${updateState.info.versionName}…",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.onSecondaryContainer,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(
                                            text = sizeText,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            color = colors.onSecondaryContainer.copy(alpha = 0.85f),
                                        )
                                    }
                                    if (progress != null) {
                                        LinearProgressIndicator(
                                            progress = { progress },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    } else {
                                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                    ) {
                                        TextButton(onClick = onCancelUpdate) {
                                            Text("Cancel", color = colors.onSecondaryContainer)
                                        }
                                    }
                                }
                                is UpdateState.Verifying -> {
                                    Text(
                                        text = "Verifying SHA-256 and signature…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.onSecondaryContainer,
                                    )
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                                is UpdateState.ReadyToInstall -> {
                                    Text(
                                        text = "Avel ${updateState.info.versionName} verified",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = colors.onSecondaryContainer,
                                    )
                                    Button(
                                        onClick = { onInstallUpdate(updateState.apkPath) },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text("Install update")
                                    }
                                }
                                else -> Unit
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }

            item(key = "updates_note") {
                Text(
                    text = "Updates are downloaded from GitHub Releases and verified by SHA-256 and signing certificate before install.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }
}

private fun formatUpdateBytes(bytes: Long): String = when {
    bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
    bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}
