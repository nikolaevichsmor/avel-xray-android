package io.github.nikolaevichsmor.avel.ui.screens

import android.content.ClipboardManager
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nikolaevichsmor.avel.R
import io.github.nikolaevichsmor.avel.model.AppState
import io.github.nikolaevichsmor.avel.model.Subscription
import io.github.nikolaevichsmor.avel.model.VlessNode
import io.github.nikolaevichsmor.avel.ui.components.AvelCollapsingTopBar
import io.github.nikolaevichsmor.avel.ui.components.AvelSettingsGroupHeader
import io.github.nikolaevichsmor.avel.ui.components.avelGroupRowColor
import io.github.nikolaevichsmor.avel.ui.components.segmentedGroupShape
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ServersScreen(
    state: AppState,
    subErrors: Map<String, String>,
    statusNote: String,
    pingingNodeIds: Set<String>,
    isPingingAll: Boolean,
    isFindingBest: Boolean,
    refreshingSubIds: Set<String>,
    isRefreshingAll: Boolean,
    onClearStatusNote: () -> Unit,
    onAddInput: (String, Boolean) -> Boolean,
    onSelectAndSwitch: (String) -> Unit,
    onSelectBest: (Set<String>?) -> Unit,
    onToggleSort: (Boolean) -> Unit,
    onToggleSubCollapsed: (String) -> Unit,
    onPingNode: (VlessNode, Boolean) -> Unit,
    onPingAll: (Set<String>?) -> Unit,
    onRefreshSub: (String) -> Unit,
    onRefreshAll: () -> Unit,
    onToggleSubHwid: (String, Boolean) -> Unit,
    onRemoveSub: (String) -> Unit,
    onRemoveNode: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var showAddSheet by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var detailsNode by remember { mutableStateOf<VlessNode?>(null) }
    var confirmRemoveSub by remember { mutableStateOf<Subscription?>(null) }
    var confirmRemoveNode by remember { mutableStateOf<VlessNode?>(null) }
    var wasPingingAll by remember { mutableStateOf(false) }
    var wasFindingBest by remember { mutableStateOf(false) }

    val sortByLatency = state.settings.sortByLatency
    val collapsedSubIds = state.settings.collapsedSubIds.orEmpty().toSet()

    val showSearchTools = state.nodes.size >= 6
    LaunchedEffect(showSearchTools) {
        if (!showSearchTools) {
            showSearch = false
            searchQuery = ""
        }
    }

    LaunchedEffect(isPingingAll, isFindingBest, sortByLatency) {
        if (((wasPingingAll && !isPingingAll) || (wasFindingBest && !isFindingBest)) && sortByLatency) {
            listState.animateScrollToItem(0)
        }
        wasPingingAll = isPingingAll
        wasFindingBest = isFindingBest
    }

    val selectedId = state.selectedNode?.id
    val trimmedQuery = searchQuery.trim().lowercase(Locale.US)

    val filteredAndSorted: (List<VlessNode>) -> List<VlessNode> = { raw ->
        val filtered = if (trimmedQuery.isEmpty()) {
            raw
        } else {
            raw.filter {
                it.name.lowercase(Locale.US).contains(trimmedQuery) ||
                    it.address.lowercase(Locale.US).contains(trimmedQuery) ||
                    it.network.lowercase(Locale.US).contains(trimmedQuery)
            }
        }
        if (sortByLatency) {
            filtered.sortedWith(
                compareBy<VlessNode>(
                    { nodeLatencyBucket(it, state.settings.useRealPing) },
                    { it.displayLatencySortMs(state.settings.useRealPing) ?: Long.MAX_VALUE },
                ),
            )
        } else {
            filtered
        }
    }

    val visibleFilterIds = remember(state.nodes, trimmedQuery) {
        if (trimmedQuery.isEmpty()) {
            null
        } else {
            state.nodes
                .filter {
                    it.name.lowercase(Locale.US).contains(trimmedQuery) ||
                        it.address.lowercase(Locale.US).contains(trimmedQuery) ||
                        it.network.lowercase(Locale.US).contains(trimmedQuery)
                }
                .map { it.id }
                .toSet()
        }
    }

    val manualNodes = remember(state.nodes, trimmedQuery, sortByLatency, state.settings.useRealPing) {
        filteredAndSorted(state.nodes.filter { it.sourceSubId == null })
    }

    val canScroll = listState.canScrollForward || listState.canScrollBackward
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(canScroll = { canScroll })
    Box(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
        ) {
            AvelCollapsingTopBar(
                title = "Servers",
                scrollBehavior = scrollBehavior,
                canScroll = canScroll,
                actions = {
                    if (showSearchTools) {
                        IconButton(onClick = { showSearch = !showSearch }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_search),
                                contentDescription = "Search servers",
                                tint = if (showSearch) colors.primary else colors.onSurface,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    if (state.subscriptions.isNotEmpty()) {
                        IconButton(
                            onClick = onRefreshAll,
                            enabled = !isRefreshingAll,
                        ) {
                            if (isRefreshingAll) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = colors.primary,
                                )
                            } else {
                                Icon(
                                    painter = painterResource(R.drawable.ic_refresh),
                                    contentDescription = "Refresh subscriptions",
                                    tint = colors.onSurface,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }
                    if (state.nodes.isNotEmpty()) {
                        IconButton(onClick = { onPingAll(visibleFilterIds) }) {
                            if (isPingingAll) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = colors.primary,
                                )
                            } else {
                                Icon(
                                    painter = painterResource(R.drawable.ic_bolt),
                                    contentDescription = "Ping all servers",
                                    tint = colors.onSurface,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }
                    IconButton(onClick = {
                        onClearStatusNote()
                        showAddSheet = true
                    }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_add),
                            contentDescription = "Add subscription or key",
                            tint = colors.onSurface,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                },
            )

        if (showSearchTools && showSearch) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search name, host, or transport") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp),
                shape = RoundedCornerShape(16.dp),
            )
        }

        if (state.nodes.size >= 2) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = sortByLatency,
                    onClick = {
                        val next = !sortByLatency
                        onToggleSort(next)
                        if (next) {
                            coroutineScope.launch {
                                listState.animateScrollToItem(0)
                            }
                        }
                    },
                    label = { Text(if (sortByLatency) "Sort: Latency" else "Sort: Default") },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_sort),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                )
                AssistChip(
                    onClick = { onSelectBest(visibleFilterIds) },
                    label = { Text("Best") },
                    leadingIcon = {
                        if (isFindingBest) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = colors.primary,
                            )
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.ic_star),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    },
                )
            }
        }

        if (state.subscriptions.isEmpty() && state.nodes.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "No servers yet",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Add an HTTPS subscription or a vless:// link",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = { showAddSheet = true },
                    modifier = Modifier.height(48.dp),
                ) {
                    Text(
                        text = "Add subscription or key",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        } else {
            PullToRefreshBox(
                isRefreshing = isRefreshingAll,
                onRefresh = {
                    if (state.subscriptions.isNotEmpty()) {
                        onRefreshAll()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                ) {
                    state.subscriptions.forEach { sub ->
                        val allSubNodes = state.nodes.filter { it.sourceSubId == sub.id }
                        val subNodes = filteredAndSorted(allSubNodes)
                        val isCollapsed = trimmedQuery.isEmpty() && sub.id in collapsedSubIds
                        item(key = "hdr_${sub.id}") {
                            SubscriptionHeader(
                                sub = sub,
                                totalCount = allSubNodes.size,
                                okCount = allSubNodes.count { it.displayLatencySortMs(state.settings.useRealPing) != null },
                                anyProbed = allSubNodes.any {
                                    it.lastTcpPingMs != null || it.lastRealPingMs != null ||
                                        it.lastTcpPingFailed || it.lastRealPingFailed
                                },
                                isCollapsed = isCollapsed,
                                error = subErrors[sub.id],
                                isRefreshing = sub.id in refreshingSubIds,
                                onToggleCollapse = { onToggleSubCollapsed(sub.id) },
                                onRefresh = { onRefreshSub(sub.id) },
                                onToggleHwid = { onToggleSubHwid(sub.id, !sub.sendHwid) },
                                onRemove = { confirmRemoveSub = sub },
                            )
                        }
                        if (!isCollapsed && subNodes.isNotEmpty()) {
                            itemsIndexed(
                                items = subNodes,
                                key = { _, node -> node.id },
                            ) { idx, node ->
                                NodeRow(
                                    node = node,
                                    isSelected = node.id == selectedId,
                                    isPinging = node.id in pingingNodeIds,
                                    preferRealPing = state.settings.useRealPing,
                                    isManual = false,
                                    isFirst = idx == 0,
                                    isLast = idx == subNodes.lastIndex,
                                    onSelect = { onSelectAndSwitch(node.id) },
                                    onPingReal = { onPingNode(node, true) },
                                    onPingTcp = { onPingNode(node, false) },
                                    onDetails = { detailsNode = node },
                                    onRemove = null,
                                )
                                if (idx < subNodes.lastIndex) {
                                    Spacer(Modifier.height(4.dp))
                                }
                            }
                        } else if (!isCollapsed && trimmedQuery.isEmpty()) {
                            item(key = "empty_${sub.id}") {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(20.dp),
                                    color = colors.surfaceContainer,
                                ) {
                                    Text(
                                        text = "No cached servers yet",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.onSurfaceVariant,
                                        modifier = Modifier.padding(16.dp),
                                    )
                                }
                            }
                        }
                        item(key = "gap_${sub.id}") {
                            Spacer(Modifier.height(16.dp))
                        }
                    }

                    if (manualNodes.isNotEmpty()) {
                        item(key = "hdr_manual") {
                            AvelSettingsGroupHeader("Manual")
                        }
                        itemsIndexed(
                            items = manualNodes,
                            key = { _, node -> node.id },
                        ) { idx, node ->
                            NodeRow(
                                node = node,
                                isSelected = node.id == selectedId,
                                isPinging = node.id in pingingNodeIds,
                                preferRealPing = state.settings.useRealPing,
                                isManual = true,
                                isFirst = idx == 0,
                                isLast = idx == manualNodes.lastIndex,
                                onSelect = { onSelectAndSwitch(node.id) },
                                onPingReal = { onPingNode(node, true) },
                                onPingTcp = { onPingNode(node, false) },
                                onDetails = { detailsNode = node },
                                onRemove = { confirmRemoveNode = node },
                            )
                            if (idx < manualNodes.lastIndex) {
                                Spacer(Modifier.height(4.dp))
                            }
                        }
                    }

                    if (trimmedQuery.isNotEmpty() &&
                        manualNodes.isEmpty() &&
                        state.subscriptions.all { sub ->
                            filteredAndSorted(state.nodes.filter { it.sourceSubId == sub.id }).isEmpty()
                        }
                    ) {
                        item(key = "no_matches") {
                            Text(
                                text = "No matching servers",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 24.dp),
                            )
                        }
                    }
                }
            }
        }
        }
    }

    if (showAddSheet) {
        AddInputBottomSheet(
            errorNote = statusNote,
            defaultSendHwid = state.settings.isDefaultSendHwid,
            onDismiss = { showAddSheet = false },
            onSubmit = { raw, sendHwid ->
                val ok = onAddInput(raw, sendHwid)
                if (ok) {
                    showAddSheet = false
                }
                ok
            },
        )
    }

    detailsNode?.let { node ->
        NodeDetailsDialog(
            node = node,
            onDismiss = { detailsNode = null },
        )
    }

    confirmRemoveSub?.let { sub ->
        val count = state.nodes.count { it.sourceSubId == sub.id }
        AlertDialog(
            onDismissRequest = { confirmRemoveSub = null },
            title = { Text("Remove subscription?") },
            text = {
                Text(
                    "\"${sub.title.ifBlank { "Subscription" }}\" and its $count cached server${if (count == 1) "" else "s"} will be removed.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRemoveSub(sub.id)
                        confirmRemoveSub = null
                    },
                ) {
                    Text("Remove", color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemoveSub = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    confirmRemoveNode?.let { node ->
        AlertDialog(
            onDismissRequest = { confirmRemoveNode = null },
            title = { Text("Remove server?") },
            text = { Text("\"${node.name}\" will be removed from saved manual servers.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRemoveNode(node.id)
                        confirmRemoveNode = null
                    },
                ) {
                    Text("Remove", color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemoveNode = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SubscriptionHeader(
    sub: Subscription,
    totalCount: Int,
    okCount: Int,
    anyProbed: Boolean,
    isCollapsed: Boolean,
    error: String?,
    isRefreshing: Boolean,
    onToggleCollapse: () -> Unit,
    onRefresh: () -> Unit,
    onToggleHwid: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    var menuExpanded by remember { mutableStateOf(false) }

    val chevronAngle by animateFloatAsState(
        targetValue = if (isCollapsed) 0f else 90f,
        animationSpec = motion.fastEffectsSpec(),
        label = "subChevron",
    )

    val meta = remember(
        totalCount,
        okCount,
        anyProbed,
        sub.expireEpochSec,
        sub.lastUpdatedEpochSec,
        sub.sendHwid,
    ) {
        buildSubMetaLine(sub, totalCount, okCount, anyProbed)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onToggleCollapse)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = if (isCollapsed) "Expand" else "Collapse",
                tint = colors.onSurfaceVariant,
                modifier = Modifier
                    .padding(end = 6.dp)
                    .size(18.dp)
                    .rotate(chevronAngle),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = sub.title.ifBlank { "Subscription" },
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (isRefreshing) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .size(16.dp),
                    strokeWidth = 2.dp,
                    color = colors.primary,
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_more_vert),
                        contentDescription = "Subscription actions",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("Refresh") },
                        onClick = {
                            menuExpanded = false
                            onRefresh()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(if (sub.sendHwid) "Send x-hwid: on" else "Send x-hwid: off") },
                        onClick = {
                            menuExpanded = false
                            onToggleHwid()
                        },
                    )
                    HorizontalDivider(color = colors.outlineVariant)
                    DropdownMenuItem(
                        text = { Text("Remove", color = colors.error) },
                        onClick = {
                            menuExpanded = false
                            onRemove()
                        },
                    )
                }
            }
        }
        if (!error.isNullOrBlank()) {
            Text(
                text = "Refresh failed · cache kept ($error)",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.error,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun NodeRow(
    node: VlessNode,
    isSelected: Boolean,
    isPinging: Boolean,
    preferRealPing: Boolean,
    isManual: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    onSelect: () -> Unit,
    onPingReal: () -> Unit,
    onPingTcp: () -> Unit,
    onDetails: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    var menuExpanded by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val shape = segmentedGroupShape(isFirst = isFirst, isLast = isLast, pressed = pressed)
    val bgColor by animateColorAsState(
        targetValue = if (isSelected) {
            colors.secondaryContainer
        } else {
            colors.avelGroupRowColor(pressed = pressed, elevated = false)
        },
        label = "nodeRowBg",
    )

    val primaryTextColor = if (isSelected) colors.onSecondaryContainer else colors.onSurface
    val secondaryTextColor = if (isSelected) {
        colors.onSecondaryContainer.copy(alpha = 0.78f)
    } else {
        colors.onSurfaceVariant
    }

    val (_, displayValue, displayFailed) = node.displayLatency(preferRealPing)
    val latencyText = if (isPinging) "…" else displayValue
    val latencyColor = when {
        isPinging -> secondaryTextColor
        displayFailed -> colors.error
        displayValue == "—" -> secondaryTextColor
        else -> primaryTextColor
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .clip(shape)
            .background(bgColor)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
            ) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onSelect()
            }
            .padding(start = 16.dp, end = 4.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = node.name,
                style = MaterialTheme.typography.bodyLarge,
                color = primaryTextColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = node.address,
                style = MaterialTheme.typography.bodyMedium,
                color = secondaryTextColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
            Spacer(Modifier.width(8.dp))
            Text(
                text = latencyText,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = latencyColor,
                maxLines = 1,
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier.size(18.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (isSelected) {
                    Icon(
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = "Selected",
                        tint = colors.onSecondaryContainer,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_more_vert),
                        contentDescription = "Server actions",
                        tint = secondaryTextColor,
                        modifier = Modifier.size(20.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("Real ping") },
                        onClick = {
                            menuExpanded = false
                            onPingReal()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("TCP ping") },
                        onClick = {
                            menuExpanded = false
                            onPingTcp()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Details") },
                        onClick = {
                            menuExpanded = false
                            onDetails()
                        },
                    )
                    if (isManual && onRemove != null) {
                        HorizontalDivider(color = colors.outlineVariant)
                        DropdownMenuItem(
                            text = { Text("Remove", color = colors.error) },
                            onClick = {
                                menuExpanded = false
                                onRemove()
                            },
                        )
                    }
                }
            }
        }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddInputBottomSheet(
    errorNote: String,
    defaultSendHwid: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String, Boolean) -> Boolean,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var input by remember { mutableStateOf("") }
    var sendHwid by remember(defaultSendHwid) { mutableStateOf(defaultSendHwid) }
    var submitFailed by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Add subscription or key",
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
            )
            OutlinedTextField(
                value = input,
                onValueChange = {
                    input = it
                    submitFailed = false
                },
                label = { Text("vless:// or https:// subscription") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(12.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(ClipboardManager::class.java)
                        val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        if (clip.isNotBlank()) {
                            input = clip.trim()
                            submitFailed = false
                        }
                    },
                ) {
                    Text("Paste")
                }
                if (input.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            input = ""
                            submitFailed = false
                        },
                    ) {
                        Text("Clear")
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Send x-hwid",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface,
                    )
                    Text(
                        text = "Off by default for privacy",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                Switch(checked = sendHwid, onCheckedChange = { sendHwid = it })
            }
            if (submitFailed) {
                Text(
                    text = errorNote.ifBlank { "Expected a vless:// link or https:// subscription URL" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.error,
                )
            }
            Button(
                onClick = {
                    val ok = onSubmit(input, sendHwid)
                    submitFailed = !ok
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text(
                    text = "Add",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun NodeDetailsDialog(
    node: VlessNode,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(node.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DetailRow("Host", "${node.address}:${node.port}")
                DetailRow("Network", node.network)
                DetailRow("Security", node.security)
                if (node.encryption.isNotBlank() && node.encryption != "none") {
                    DetailRow("Encryption", "mlkem")
                }
                if (node.sni.isNotBlank()) {
                    DetailRow("SNI", node.sni)
                }
                if (node.alpn.isNotEmpty()) {
                    DetailRow("ALPN", node.alpn.joinToString(", "))
                }
                if (node.flow.isNotBlank()) {
                    DetailRow("Flow", node.flow)
                }
                if (node.mode.isNotBlank()) {
                    DetailRow("Mode", node.mode)
                }
                if (node.lastRealPingMs != null) {
                    DetailRow("Real ping", "${node.lastRealPingMs} ms")
                } else if (node.lastRealPingFailed) {
                    DetailRow("Real ping", "Timeout")
                }
                if (node.lastTcpPingMs != null) {
                    DetailRow("TCP ping", "${node.lastTcpPingMs} ms")
                } else if (node.lastTcpPingFailed) {
                    DetailRow("TCP ping", "Timeout")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = colors.primary)
            }
        },
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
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

private fun nodeLatencyBucket(node: VlessNode, preferReal: Boolean): Int {
    val (_, value, failed) = node.displayLatency(preferReal)
    return when {
        !failed && value != "—" -> 0
        !failed -> 1
        else -> 2
    }
}

private fun buildSubMetaLine(
    sub: Subscription,
    totalCount: Int,
    okCount: Int,
    anyProbed: Boolean,
): String {
    val parts = mutableListOf<String>()
    if (totalCount > 0) {
        if (anyProbed) {
            parts.add("$okCount/$totalCount ok")
        } else {
            parts.add("$totalCount node${if (totalCount == 1) "" else "s"}")
        }
    }
    if (sub.expireEpochSec > 0L) {
        val diff = sub.expireEpochSec - (System.currentTimeMillis() / 1000L)
        if (diff <= 0L) {
            parts.add("Expired")
        } else {
            val days = ((diff + 86399L) / 86400L).toInt()
            parts.add("$days d")
        }
    }
    if (sub.lastUpdatedEpochSec > 0L) {
        parts.add("Updated ${formatAge(sub.lastUpdatedEpochSec)}")
    }
    if (sub.sendHwid) {
        parts.add("HWID")
    }
    return parts.joinToString(" · ")
}

private fun formatAge(epochSec: Long): String {
    val diff = ((System.currentTimeMillis() / 1000L) - epochSec).coerceAtLeast(0L)
    return when {
        diff < 60L -> "just now"
        diff < 3600L -> "${diff / 60L}m ago"
        diff < 86400L -> "${diff / 3600L}h ago"
        else -> "${diff / 86400L}d ago"
    }
}
