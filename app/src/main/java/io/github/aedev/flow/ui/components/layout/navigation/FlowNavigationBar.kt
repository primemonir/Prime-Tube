package io.github.aedev.flow.ui.components.layout.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ShortNavigationBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R

private const val MAX_BAR_TABS = 5

/** How much wider the selected destination grows, as extra weight over an unselected one. */
private const val SELECTED_EXTRA_WEIGHT = 0.95f

/**
 * The bottom navigation: a floating, rounded glass pill. The selected destination grows into a
 * highlighted capsule that shows its label, and every change springs, so moving between tabs reads
 * as one fluid motion. More than five enabled tabs move behind a "More" item; the rail has room for
 * all of them.
 */
@Composable
internal fun FlowNavigationBar(
    tabs: List<FlowTab>,
    selectedTab: FlowTab?,
    onTabSelected: (FlowTab) -> Unit,
    modifier: Modifier = Modifier,
    floating: Boolean = true,
    haptics: Boolean = true,
) {
    if (!floating) {
        ClassicNavigationBar(
            tabs = tabs,
            selectedTab = selectedTab,
            onTabSelected = onTabSelected,
            modifier = modifier,
        )
        return
    }
    val barTabs = if (tabs.size <= MAX_BAR_TABS) tabs else tabs.take(MAX_BAR_TABS - 1)
    val overflowTabs = tabs.drop(barTabs.size)
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current

    // The size reported to the caller includes the system inset and the floating margins, so the
    // content reserves exactly the space the pill occupies.
    Box(
        modifier =
            modifier
                .windowInsetsPadding(ShortNavigationBarDefaults.windowInsets)
                .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(30.dp),
            color = scheme.surfaceContainer.copy(alpha = 0.95f),
            tonalElevation = 3.dp,
            shadowElevation = 14.dp,
            border = BorderStroke(0.6.dp, scheme.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                barTabs.forEach { tab ->
                    val selected = tab == selectedTab
                    NavSlot(
                        selected = selected,
                        onClick = {
                            if (haptics && !selected) haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                            onTabSelected(tab)
                        },
                        icon = tab.icon(selected),
                        label = stringResource(tab.labelRes),
                    )
                }
                if (overflowTabs.isNotEmpty()) {
                    OverflowSlot(
                        tabs = overflowTabs,
                        selectedTab = selectedTab,
                        onTabSelected = onTabSelected,
                    )
                }
            }
        }
    }
}

@Composable
private fun RowScope.NavSlot(
    selected: Boolean,
    onClick: () -> Unit,
    icon: ImageVector,
    label: String,
    extra: @Composable () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val progress by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow),
        label = "navSelection",
    )
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier =
            Modifier
                .weight(1f + SELECTED_EXTRA_WEIGHT * progress.coerceIn(0f, 1f))
                .fillMaxHeight()
                .padding(horizontal = 2.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .background(scheme.primary.copy(alpha = progress.coerceIn(0f, 1f)))
                    .clickable(role = Role.Tab, onClick = onClick)
                    .semantics {
                        this.selected = selected
                        // The label is only drawn on the selected capsule, so an unselected tab
                        // carries it as semantics text: screen readers still announce every tab.
                        if (!selected) text = AnnotatedString(label)
                    },
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = lerp(scheme.onSurfaceVariant, scheme.onPrimary, progress.coerceIn(0f, 1f)),
                    modifier =
                        Modifier
                            .size(24.dp)
                            .graphicsLayer {
                                val s = 1f + 0.14f * progress
                                scaleX = s
                                scaleY = s
                            },
                )
                AnimatedVisibility(
                    visible = selected,
                    enter = expandHorizontally() + fadeIn(),
                    exit = shrinkHorizontally() + fadeOut(),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.onPrimary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 6.dp, end = 2.dp),
                    )
                }
            }
        }
        extra()
    }
}

@Composable
private fun RowScope.OverflowSlot(
    tabs: List<FlowTab>,
    selectedTab: FlowTab?,
    onTabSelected: (FlowTab) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    NavSlot(
        selected = selectedTab in tabs,
        onClick = { expanded = true },
        icon = Icons.Filled.MoreHoriz,
        label = stringResource(R.string.nav_more),
        extra = {
            DropdownMenuPopup(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 1)) {
                    tabs.forEachIndexed { index, tab ->
                        DropdownMenuItem(
                            selected = tab == selectedTab,
                            onClick = {
                                expanded = false
                                onTabSelected(tab)
                            },
                            text = { Text(text = stringResource(tab.labelRes)) },
                            shapes = MenuDefaults.itemShape(index = index, count = tabs.size),
                            leadingIcon = {
                                Icon(
                                    imageVector = tab.icon(selected = false),
                                    contentDescription = null,
                                    modifier = Modifier.size(MenuDefaults.LeadingIconSize),
                                )
                            },
                            selectedLeadingIcon = {
                                Icon(
                                    imageVector = tab.icon(selected = true),
                                    contentDescription = null,
                                    modifier = Modifier.size(MenuDefaults.LeadingIconSize),
                                )
                            },
                        )
                    }
                }
            }
        },
    )
}
