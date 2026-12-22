package io.github.nikolaevichsmor.avel.ui.screens

import android.content.Intent
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nikolaevichsmor.avel.R
import io.github.nikolaevichsmor.avel.model.AppState
import io.github.nikolaevichsmor.avel.model.VlessNode
import io.github.nikolaevichsmor.avel.service.TunnelPhase
import io.github.nikolaevichsmor.avel.service.TunnelSnapshot
import io.github.nikolaevichsmor.avel.ui.LiveTraffic
import io.github.nikolaevichsmor.avel.ui.components.AvelCollapsingTopBar
import io.github.nikolaevichsmor.avel.ui.components.avelGroupRowColor
import io.github.nikolaevichsmor.avel.ui.components.segmentedGroupShape
import io.github.nikolaevichsmor.avel.ui.theme.LocalAvelStatusColors
import io.github.nikolaevichsmor.avel.update.AppUpdateInfo
import io.github.nikolaevichsmor.avel.update.UpdateState
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(
    state: AppState,
    tunnel: TunnelSnapshot,
    sessionSeconds: Long,
    liveTraffic: LiveTraffic,
    updateState: UpdateState,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onSelectAndSwitch: (String) -> Unit,
    onOpenServersTab: () -> Unit,
    onStartUpdate: (AppUpdateInfo) -> Unit,
    onCancelUpdate: () -> Unit,
    onSkipUpdate: (Int) -> Unit,
    onInstallUpdate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val statusColors = LocalAvelStatusColors.current
    val motion = MaterialTheme.motionScheme
    val selected = state.selectedNode

    var showPicker by remember { mutableStateOf(false) }

    val statusTitle = when (tunnel.phase) {
        TunnelPhase.RUNNING -> "Connected"
        TunnelPhase.STARTING -> "Connecting…"
        TunnelPhase.STOPPING -> "Disconnecting…"
        TunnelPhase.ERROR -> "Error"
        TunnelPhase.STOPPED -> "Disconnected"
    }

    val statusSub = when (tunnel.phase) {
        TunnelPhase.RUNNING -> "Xray native TUN · MTU ${tunnel.mtu}"
        TunnelPhase.STARTING -> tunnel.message.ifBlank { "Starting tunnel…" }
        TunnelPhase.STOPPING -> "Closing tunnel…"
        TunnelPhase.ERROR -> "Connection failed"
        TunnelPhase.STOPPED -> if (selected != null) {
            "Ready · MTU ${state.settings.mtu}"
        } else {
            "Add a subscription or key"
        }
    }

    val subForSelected = remember(state.subscriptions, selected?.sourceSubId) {
        val sid = selected?.sourceSubId ?: return@remember null
        state.subscriptions.firstOrNull { it.id == sid }
    }
    val daysLeft = remember(subForSelected?.expireEpochSec) {
        val exp = subForSelected?.expireEpochSec ?: 0L
        if (exp <= 0L) return@remember null
        val now = System.currentTimeMillis() / 1000L
        val diff = exp - now
        if (diff <= 0L) 0 else ((diff + 86399L) / 86400L).toInt()
    }

    val isActiveOrStarting = tunnel.phase == TunnelPhase.RUNNING || tunnel.phase == TunnelPhase.STARTING
    val buttonLabel = when {
        state.nodes.isEmpty() -> "Add server"
        tunnel.phase == TunnelPhase.RUNNING -> "Disconnect"
        tunnel.phase == TunnelPhase.STARTING -> "Cancel"
        tunnel.phase == TunnelPhase.STOPPING -> "Disconnecting…"
        else -> "Connect"
    }
    val primaryAction = {
        when {
            state.nodes.isEmpty() -> onOpenServersTab()
            isActiveOrStarting -> onDisconnect()
            else -> onConnect()
        }
    }

    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val lifecycleState by lifecycleOwner.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val isResumed = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val rotation = remember { Animatable(0f) }
    val spinSpeedDegPerSec = when (tunnel.phase) {
        TunnelPhase.RUNNING -> 20f
        TunnelPhase.STARTING -> 112.5f
        else -> 0f
    }
    LaunchedEffect(isResumed, spinSpeedDegPerSec) {
        if (!isResumed || spinSpeedDegPerSec == 0f) return@LaunchedEffect
        while (true) {
            val startAngle = rotation.value % 360f
            rotation.snapTo(startAngle)
            val remainingDeg = 360f - startAngle
            val durationMs = ((remainingDeg / spinSpeedDegPerSec) * 1000f).toInt().coerceAtLeast(16)
            rotation.animateTo(
                targetValue = 360f,
                animationSpec = tween(durationMillis = durationMs, easing = LinearEasing),
            )
        }
    }
    val shapeColor by animateColorAsState(
        targetValue = when (tunnel.phase) {
            TunnelPhase.RUNNING -> statusColors.connected.copy(alpha = 0.90f)
            TunnelPhase.STARTING, TunnelPhase.STOPPING -> colors.primary.copy(alpha = 0.45f)
            TunnelPhase.ERROR -> colors.error.copy(alpha = 0.35f)
            TunnelPhase.STOPPED -> statusColors.disconnected.copy(alpha = 0.18f)
        },
        animationSpec = motion.fastEffectsSpec(),
        label = "cookieColor",
    )
    val shapeInteraction = remember { MutableInteractionSource() }
    val shapePressed by shapeInteraction.collectIsPressedAsState()
    val shapeScale by animateFloatAsState(
        targetValue = if (shapePressed) 0.94f else 1f,
        animationSpec = motion.fastSpatialSpec(),
        label = "cookieScale",
    )
    val cookieShape = MaterialShapes.Cookie9Sided.toShape()
    val showConnectHint = tunnel.phase == TunnelPhase.STOPPED || tunnel.phase == TunnelPhase.ERROR
    val hintAlpha by animateFloatAsState(
        targetValue = if (showConnectHint) 1f else 0f,
        animationSpec = motion.fastEffectsSpec(),
        label = "hintAlpha",
    )
    val hintShiftY by animateFloatAsState(
        targetValue = if (showConnectHint) 0f else -8f,
        animationSpec = motion.fastEffectsSpec(),
        label = "hintShiftY",
    )
    val connectHintText = when {
        state.nodes.isEmpty() -> "Tap to add a server"
        tunnel.phase == TunnelPhase.ERROR -> "Tap to retry"
        else -> "Tap to connect"
    }

    val topBarScrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(canScroll = { false })
    Column(modifier = modifier.fillMaxSize()) {
        AvelCollapsingTopBar(
            title = "Home",
            scrollBehavior = topBarScrollBehavior,
            canScroll = false,
            actions = {
                if (state.nodes.isEmpty()) {
                    IconButton(onClick = onOpenServersTab) {
                        Icon(
                            painter = painterResource(R.drawable.ic_add),
                            contentDescription = "Add server",
                            tint = colors.onSurface,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            },
        )

        // Hero zone spans full width so Cookie9Sided bleeds cleanly off the right edge.
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clipToBounds(),
        ) {
            val cookieSize = 252.dp
            val cookieOffsetX = 84.dp
            val cookieCenterX = maxWidth - cookieSize + cookieOffsetX + cookieSize / 2
            val cookieCenterY = maxHeight / 2
            // Stop arrowhead 10 dp outside the 11 o'clock outer lobe so the spinning cookie never clips it.
            val tipX = cookieCenterX - 68.dp
            val tipY = (cookieCenterY - 118.dp).coerceAtLeast(56.dp)
            val startX = (tipX - 54.dp).coerceAtLeast(16.dp)
            val startY = (tipY - 42.dp).coerceAtLeast(18.dp)
            val hintEndPadding = (maxWidth - startX + 10.dp).coerceAtLeast(16.dp)
            val hintColor = colors.onSurfaceVariant

            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .offset(x = cookieOffsetX)
                    .size(cookieSize)
                    .graphicsLayer {
                        rotationZ = rotation.value
                        scaleX = shapeScale
                        scaleY = shapeScale
                    }
                    .clip(cookieShape)
                    .background(shapeColor)
                    .clickable(
                        enabled = tunnel.phase != TunnelPhase.STOPPING,
                        interactionSource = shapeInteraction,
                        indication = ripple(),
                        role = Role.Button,
                        onClickLabel = buttonLabel,
                    ) {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        primaryAction()
                    }
                    .semantics { contentDescription = buttonLabel },
            )

            if (hintAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clearAndSetSemantics {}
                        .graphicsLayer {
                            alpha = hintAlpha
                            translationY = hintShiftY * density
                        },
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val sx = startX.toPx()
                        val sy = startY.toPx()
                        val tx = tipX.toPx()
                        val ty = tipY.toPx()
                        val cx = tx - 18.dp.toPx()
                        val cy = sy
                        val strokePx = 1.8.dp.toPx()
                        val arrowColor = hintColor.copy(alpha = 0.82f)

                        val curve = Path().apply {
                            moveTo(sx, sy)
                            quadraticTo(cx, cy, tx, ty)
                        }
                        drawPath(
                            path = curve,
                            color = arrowColor,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )

                        val angle = atan2(ty - cy, tx - cx)
                        val spread = (35.0 * PI / 180.0).toFloat()
                        val headLen = 9.dp.toPx()
                        val head = Path().apply {
                            moveTo(
                                tx - headLen * cos(angle - spread),
                                ty - headLen * sin(angle - spread),
                            )
                            lineTo(tx, ty)
                            lineTo(
                                tx - headLen * cos(angle + spread),
                                ty - headLen * sin(angle + spread),
                            )
                        }
                        drawPath(
                            path = head,
                            color = arrowColor,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                    }

                    Text(
                        text = connectHintText,
                        style = MaterialTheme.typography.labelLarge,
                        color = hintColor.copy(alpha = 0.90f),
                        maxLines = 1,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(
                                top = (startY - 10.dp).coerceAtLeast(4.dp),
                                end = hintEndPadding,
                            ),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.Start,
            ) {
                Text(
                    text = statusTitle,
                    style = MaterialTheme.typography.headlineLarge,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = statusSub,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = formatDuration(sessionSeconds),
                    style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                    color = if (tunnel.phase == TunnelPhase.RUNNING) {
                        colors.onSurface
                    } else {
                        colors.onSurfaceVariant
                    },
                    maxLines = 1,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {

        // Contextual banner shown only when user action is actually needed.
        if (tunnel.phase == TunnelPhase.ERROR && tunnel.message.isNotBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = colors.errorContainer,
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = tunnel.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onErrorContainer,
                    )
                    TextButton(
                        onClick = {
                            try {
                                context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
                            } catch (_: Exception) {
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "Open VPN settings",
                            color = colors.onErrorContainer,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        } else if (updateState is UpdateState.Available ||
            updateState is UpdateState.Downloading ||
            updateState is UpdateState.Verifying ||
            updateState is UpdateState.ReadyToInstall
        ) {
            HomeUpdateBanner(
                updateState = updateState,
                onStartUpdate = onStartUpdate,
                onCancelUpdate = onCancelUpdate,
                onSkipUpdate = onSkipUpdate,
                onInstallUpdate = onInstallUpdate,
            )
            Spacer(Modifier.height(12.dp))
        } else if (daysLeft != null && daysLeft <= 3) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = colors.secondaryContainer,
            ) {
                Text(
                    text = if (daysLeft == 0) {
                        "Subscription expired"
                    } else {
                        "Subscription expires in $daysLeft d"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
        }

        // Variant B bottom panel: calm inline traffic line + capsule server selector pill.
        LiveTrafficInline(
            traffic = liveTraffic,
            isRunning = tunnel.phase == TunnelPhase.RUNNING,
        )

        Spacer(Modifier.height(12.dp))

        val selectorInteraction = remember { MutableInteractionSource() }
        val selectorPressed by selectorInteraction.collectIsPressedAsState()
        val selectorRadius by animateDpAsState(
            targetValue = if (selectorPressed) 24.dp else 36.dp,
            animationSpec = motion.fastSpatialSpec(),
            label = "selectorRadius",
        )
        val selectorBg by animateColorAsState(
            targetValue = colors.avelGroupRowColor(pressed = selectorPressed),
            animationSpec = motion.fastEffectsSpec(),
            label = "selectorBg",
        )
        val selectedPing = selected?.displayLatency(state.settings.useRealPing)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp)
                .clip(RoundedCornerShape(selectorRadius))
                .clickable(
                    interactionSource = selectorInteraction,
                    indication = ripple(),
                ) {
                    if (state.nodes.isEmpty()) {
                        onOpenServersTab()
                    } else {
                        showPicker = true
                    }
                },
            shape = RoundedCornerShape(selectorRadius),
            color = selectorBg,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = selected?.name ?: "No servers",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = selected?.address ?: "Tap to add a subscription or key",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (selectedPing != null && selectedPing.second != "—") {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = selectedPing.second,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        color = if (selectedPing.third) colors.error else colors.onSurfaceVariant,
                        maxLines = 1,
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

        Spacer(Modifier.height(16.dp))
        }
    }

    if (showPicker) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showPicker = false },
            sheetState = sheetState,
            containerColor = colors.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
            ) {
                Text(
                    text = "Select server",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(state.nodes, key = { it.id }) { node ->
                        val isSelected = node.id == selected?.id
                        val pickerInteraction = remember { MutableInteractionSource() }
                        val pickerPressed by pickerInteraction.collectIsPressedAsState()
                        val shape = segmentedGroupShape(
                            isFirst = node == state.nodes.first(),
                            isLast = node == state.nodes.last(),
                            pressed = pickerPressed,
                        )
                        val rowBg by animateColorAsState(
                            targetValue = if (isSelected) {
                                colors.secondaryContainer
                            } else {
                                colors.avelGroupRowColor(pressed = pickerPressed, elevated = false)
                            },
                            label = "pickerRowBg",
                        )
                        val (_, rawPing, _) = node.displayLatency(state.settings.useRealPing)
                        val pingStr = if (rawPing == "—") "" else rawPing
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 60.dp)
                                .clip(shape)
                                .background(rowBg)
                                .clickable(
                                    interactionSource = pickerInteraction,
                                    indication = ripple(),
                                ) {
                                    onSelectAndSwitch(node.id)
                                    showPicker = false
                                }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = node.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (isSelected) colors.onSecondaryContainer else colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = shortTransportLabel(node),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (isSelected) {
                                        colors.onSecondaryContainer.copy(alpha = 0.78f)
                                    } else {
                                        colors.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (pingStr.isNotEmpty()) {
                                Text(
                                    text = pingStr,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                    color = if (isSelected) colors.onSecondaryContainer else colors.onSurfaceVariant,
                                )
                                Spacer(Modifier.width(12.dp))
                            }
                            if (isSelected) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_check),
                                    contentDescription = "Selected",
                                    tint = colors.onSecondaryContainer,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = colors.outlineVariant)
                Spacer(Modifier.height(4.dp))
                TextButton(
                    onClick = {
                        showPicker = false
                        onOpenServersTab()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Manage servers and subscriptions",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveTrafficInline(
    traffic: LiveTraffic,
    isRunning: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    if (!traffic.supported) {
        Text(
            text = "Traffic stats unavailable",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        return
    }
    val rateColor = if (isRunning) colors.onSurface else colors.onSurfaceVariant
    val rxText = buildAnnotatedString {
        withStyle(SpanStyle(color = colors.onSurfaceVariant)) { append("↓ ") }
        withStyle(SpanStyle(color = rateColor, fontWeight = FontWeight.Medium)) {
            append(formatRate(traffic.rxBytesPerSec))
        }
        withStyle(SpanStyle(color = colors.onSurfaceVariant)) {
            append(" · ${formatBytes(traffic.sessionRxBytes)}")
        }
    }
    val txText = buildAnnotatedString {
        withStyle(SpanStyle(color = colors.onSurfaceVariant)) { append("↑ ") }
        withStyle(SpanStyle(color = rateColor, fontWeight = FontWeight.Medium)) {
            append(formatRate(traffic.txBytesPerSec))
        }
        withStyle(SpanStyle(color = colors.onSurfaceVariant)) {
            append(" · ${formatBytes(traffic.sessionTxBytes)}")
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = rxText,
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            maxLines = 1,
        )
        Text(
            text = txText,
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            maxLines = 1,
        )
    }
}

private fun formatRate(bytesPerSec: Long): String = when {
    bytesPerSec >= 1_048_576L -> String.format(Locale.US, "%.1f MB/s", bytesPerSec / 1_048_576.0)
    bytesPerSec >= 1024L -> String.format(Locale.US, "%.0f KB/s", bytesPerSec / 1024.0)
    else -> "$bytesPerSec B/s"
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_073_741_824L -> String.format(Locale.US, "%.2f GB", bytes / 1_073_741_824.0)
    bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
    bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}

private fun shortTransportLabel(node: VlessNode): String {
    return if (node.encryption.isNotBlank() && node.encryption != "none") {
        "${node.network} · mlkem"
    } else {
        "${node.network} · ${node.security}"
    }
}

private fun formatDuration(totalSeconds: Long): String {
    val h = totalSeconds / 3600L
    val m = (totalSeconds % 3600L) / 60L
    val s = totalSeconds % 60L
    return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
}

@Composable
private fun HomeUpdateBanner(
    updateState: UpdateState,
    onStartUpdate: (AppUpdateInfo) -> Unit,
    onCancelUpdate: () -> Unit,
    onSkipUpdate: (Int) -> Unit,
    onInstallUpdate: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.secondaryContainer,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (updateState) {
                is UpdateState.Available -> {
                    Text(
                        text = "Update ${updateState.info.versionName} available",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSecondaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (updateState.info.notes.isNotBlank()) {
                        Text(
                            text = updateState.info.notes,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSecondaryContainer.copy(alpha = 0.85f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = { onSkipUpdate(updateState.info.versionCode) }) {
                            Text("Later", color = colors.onSecondaryContainer)
                        }
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { onStartUpdate(updateState.info) }) {
                            Text("Update", color = colors.onSecondaryContainer)
                        }
                    }
                }
                is UpdateState.Downloading -> {
                    val progress = if (updateState.totalBytes > 0L) {
                        (updateState.downloadedBytes.toFloat() / updateState.totalBytes.toFloat()).coerceIn(0f, 1f)
                    } else {
                        null
                    }
                    val sizeLabel = if (updateState.totalBytes > 0L) {
                        "${formatBytes(updateState.downloadedBytes)} / ${formatBytes(updateState.totalBytes)}"
                    } else {
                        formatBytes(updateState.downloadedBytes)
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
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = sizeLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = colors.onSecondaryContainer.copy(alpha = 0.85f),
                            maxLines = 1,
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
                        text = "Verifying package…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSecondaryContainer,
                    )
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                is UpdateState.ReadyToInstall -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Update ${updateState.info.versionName} ready",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSecondaryContainer,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        TextButton(onClick = { onInstallUpdate(updateState.apkPath) }) {
                            Text("Install", color = colors.onSecondaryContainer)
                        }
                    }
                }
                else -> Unit
            }
        }
    }
}
