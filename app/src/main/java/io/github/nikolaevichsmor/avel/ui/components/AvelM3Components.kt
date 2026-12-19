package io.github.nikolaevichsmor.avel.ui.components

import android.view.HapticFeedbackConstants
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.ripple
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.lerp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import io.github.nikolaevichsmor.avel.R
import kotlin.math.roundToInt

/** Metrolist-style connected group shape: 20dp outer, 5dp inner, morphs to 20dp on press. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun segmentedGroupShape(
    isFirst: Boolean,
    isLast: Boolean,
    pressed: Boolean,
    outer: Dp = 20.dp,
    inner: Dp = 5.dp,
): Shape {
    val spec = MaterialTheme.motionScheme.fastSpatialSpec<Dp>()
    val top by animateDpAsState(if (isFirst || pressed) outer else inner, spec, label = "segTop")
    val bottom by animateDpAsState(if (isLast || pressed) outer else inner, spec, label = "segBottom")
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

/** Pure-black safe surface container tone matching Metrolist's settingsRowContainerColor. */
fun ColorScheme.avelGroupRowColor(
    pressed: Boolean,
    elevated: Boolean = false,
): Color {
    val container = when {
        pressed -> surfaceContainerHighest
        elevated -> surfaceContainerHigh
        else -> surfaceContainer
    }
    return if (container == background) {
        surfaceColorAtElevation(
            when {
                pressed -> 12.dp
                elevated -> 6.dp
                else -> 3.dp
            },
        )
    } else {
        container
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AvelCollapsingTopBar(
    title: String,
    scrollBehavior: TopAppBarScrollBehavior,
    modifier: Modifier = Modifier,
    canScroll: Boolean = true,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = TopAppBarDefaults.topAppBarColors(
        containerColor = MaterialTheme.colorScheme.surface,
        scrolledContainerColor = MaterialTheme.colorScheme.surface,
    )
    val isCollapsed = scrollBehavior.state.collapsedFraction > 0.01f
    val allowCollapse = canScroll || isCollapsed
    val fraction = if (allowCollapse) scrollBehavior.state.collapsedFraction.coerceIn(0f, 1f) else 0f
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    val collapsedHeight = maxOf(
        TopAppBarDefaults.LargeAppBarCollapsedHeight,
        with(density) { typography.titleLarge.lineHeight.toDp() } + 16.dp,
    )
    val expandedHeight = maxOf(
        TopAppBarDefaults.LargeFlexibleAppBarWithoutSubtitleExpandedHeight,
        collapsedHeight + with(density) { typography.displaySmall.lineHeight.toDp() } + 16.dp,
    )

    val dragModifier = if (allowCollapse && !scrollBehavior.isPinned) {
        Modifier.draggable(
            orientation = Orientation.Vertical,
            state = rememberDraggableState { scrollBehavior.state.heightOffset += it },
            onDragStopped = { velocity ->
                scrollBehavior.nestedScrollConnection.onPostFling(Velocity.Zero, Velocity(0f, velocity))
            },
        )
    } else {
        Modifier
    }

    // WindowInsets(0): parent Scaffold already consumes status bar inset via innerPadding.
    // Bypass LargeFlexibleTopAppBar when !allowCollapse because M3 attaches its own vertical draggable.
    // Keep it mounted while collapsedFraction > 0 to avoid an unmount/remount feedback loop mid-scroll.
    Box(modifier.then(dragModifier).semantics { isTraversalGroup = true }) {
        if (allowCollapse) {
            LargeFlexibleTopAppBar(
                title = {},
                collapsedHeight = collapsedHeight,
                expandedHeight = expandedHeight,
                colors = colors,
                windowInsets = WindowInsets(0),
                scrollBehavior = scrollBehavior,
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(expandedHeight)
                    .background(colors.containerColor),
            )
        }
        Layout(
            modifier = Modifier
                .matchParentSize()
                .clipToBounds(),
            content = {
                CompositionLocalProvider(LocalContentColor provides colors.navigationIconContentColor) {
                    Box(Modifier.padding(start = 4.dp)) { navigationIcon() }
                }
                Box {
                    Text(
                        text = title,
                        color = colors.titleContentColor,
                        style = lerp(typography.displaySmall, typography.titleLarge, fraction),
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                }
                CompositionLocalProvider(LocalContentColor provides colors.actionIconContentColor) {
                    Row(
                        modifier = Modifier.padding(end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        content = actions,
                    )
                }
            },
        ) { measurables, constraints ->
            val toolbarHeight = collapsedHeight.roundToPx().coerceAtMost(constraints.maxHeight)
            val controlsConstraints = constraints.copy(minWidth = 0, minHeight = 0, maxHeight = toolbarHeight)
            val navigation = measurables[0].measure(controlsConstraints)
            val actionsPlaceable = measurables[2].measure(controlsConstraints)
            val inset = 16.dp.roundToPx()
            val titleHeight = measurables[1]
                .minIntrinsicHeight((constraints.maxWidth - 2 * inset).coerceAtLeast(0))
                .coerceAtMost(constraints.maxHeight)
            val expandedY = (expandedHeight.roundToPx() - titleHeight - 16.dp.roundToPx()).coerceAtLeast(0)
            val collapsedY = (toolbarHeight - titleHeight) / 2
            val titleY = (expandedY + (collapsedY - expandedY) * fraction)
                .roundToInt()
                .coerceIn(0, (constraints.maxHeight - titleHeight).coerceAtLeast(0))

            fun titleInset(controlWidth: Int, controlHeight: Int): Int {
                val controlBottom = (toolbarHeight + controlHeight) / 2
                val distanceToControls = expandedY - controlBottom
                val progress = if (distanceToControls > 0) {
                    ((expandedY - titleY).toFloat() / distanceToControls).coerceIn(0f, 1f)
                } else {
                    1f
                }
                return (inset + (maxOf(inset, controlWidth) - inset) * progress).roundToInt()
            }

            val titleStart = titleInset(navigation.width, navigation.height)
            val titleEnd = titleInset(actionsPlaceable.width, actionsPlaceable.height)
            val titlePlaceable = measurables[1].measure(
                constraints.copy(
                    minWidth = 0,
                    minHeight = 0,
                    maxWidth = (constraints.maxWidth - titleStart - titleEnd).coerceAtLeast(0),
                ),
            )
            layout(constraints.maxWidth, constraints.maxHeight) {
                navigation.placeRelative(0, (toolbarHeight - navigation.height) / 2)
                titlePlaceable.placeRelative(titleStart, titleY)
                actionsPlaceable.placeRelative(
                    constraints.maxWidth - actionsPlaceable.width,
                    (toolbarHeight - actionsPlaceable.height) / 2,
                )
            }
        }
    }
}

@Composable
fun AvelSettingsGroupHeader(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
    )
}

@Composable
fun ExpressiveSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        modifier = modifier,
        thumbContent = {
            Icon(
                painter = painterResource(if (checked) R.drawable.ic_check else R.drawable.ic_close),
                contentDescription = null,
                modifier = Modifier.size(SwitchDefaults.IconSize),
            )
        },
    )
}

@Composable
fun AvelSettingsRow(
    title: String,
    subtitle: String? = null,
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
    @DrawableRes iconRes: Int? = null,
    elevated: Boolean = false,
    tall: Boolean = false,
    tabularSubtitle: Boolean = false,
    enabled: Boolean = true,
    checked: Boolean? = null,
    showChevron: Boolean = false,
    trailingContent: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val shape = segmentedGroupShape(isFirst = isFirst, isLast = isLast, pressed = pressed)
    val bgColor by animateColorAsState(
        targetValue = colors.avelGroupRowColor(pressed = pressed, elevated = elevated),
        label = "settingsRowBg",
    )

    val interactModifier = when {
        checked != null && onClick != null -> Modifier.toggleable(
            value = checked,
            enabled = enabled,
            role = Role.Switch,
            interactionSource = interactionSource,
            indication = ripple(),
            onValueChange = {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onClick()
            },
        )
        onClick != null -> Modifier.clickable(
            enabled = enabled,
            interactionSource = interactionSource,
            indication = ripple(),
            onClick = {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onClick()
            },
        )
        else -> Modifier
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = if (tall) 72.dp else 64.dp)
            .clip(shape)
            .background(bgColor)
            .then(interactModifier)
            .padding(horizontal = 16.dp, vertical = if (tall) 16.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (iconRes != null) {
            Box(
                modifier = Modifier.size(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = if (enabled) colors.onSurfaceVariant else colors.onSurface.copy(alpha = 0.38f),
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.width(16.dp))
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.38f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                val subStyle = if (tabularSubtitle) {
                    MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
                } else {
                    MaterialTheme.typography.bodyMedium
                }
                Text(
                    text = subtitle,
                    style = subStyle,
                    color = if (enabled) colors.onSurfaceVariant else colors.onSurface.copy(alpha = 0.38f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        when {
            checked != null -> {
                Spacer(Modifier.width(12.dp))
                ExpressiveSwitch(
                    checked = checked,
                    onCheckedChange = null,
                    enabled = enabled,
                    modifier = Modifier.clearAndSetSemantics { },
                )
            }
            trailingContent != null -> {
                Spacer(Modifier.width(12.dp))
                trailingContent()
            }
            showChevron -> {
                Spacer(Modifier.width(12.dp))
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right),
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
