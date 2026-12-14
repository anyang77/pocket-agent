package dev.pocketagent.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.pocketagent.ui.theme.liquidGlass
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

private data class WorkspaceDestination(
    val tab: AppTab,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector = icon,
)

private val workspaceDestinations = listOf(
    WorkspaceDestination(AppTab.FILES, "文件", Icons.Outlined.FolderOpen, Icons.Filled.Folder),
    WorkspaceDestination(AppTab.AGENT, "对话", Icons.Outlined.ChatBubbleOutline, Icons.Filled.ChatBubble),
    WorkspaceDestination(AppTab.GIT, "Git", Icons.Outlined.AccountTree),
    WorkspaceDestination(AppTab.TERMINAL, "终端", Icons.Outlined.Terminal),
    WorkspaceDestination(AppTab.SETTINGS, "设置", Icons.Outlined.Settings, Icons.Filled.Settings),
)

private val DockItemHeight = 56.dp
private val DockTopSpace = 4.dp
private val DockBottomSpace = 9.dp
internal val GlassDockChromeHeight = DockItemHeight + DockTopSpace + DockBottomSpace

/** Five direct destinations. Sliding previews the lens, but changes page only on release. */
@Composable
internal fun GlassNavigation(selectedTab: AppTab, backdrop: DockBackdrop?, onSelect: (AppTab) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < .5f
    val view = LocalView.current
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
    val selectedIndex = workspaceDestinations.indexOfFirst { it.tab == selectedTab }.coerceAtLeast(0)
    val count = workspaceDestinations.size
    val lastIndex = count - 1
    val interactions = remember { List(count) { MutableInteractionSource() } }
    val pressed = interactions.map { it.collectIsPressedAsState().value }
    val currentSelection by rememberUpdatedState(selectedIndex)
    val selectDestination by rememberUpdatedState(onSelect)
    fun select(index: Int, haptic: Boolean) {
        if (index == currentSelection) return
        if (haptic) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        selectDestination(workspaceDestinations[index].tab)
    }

    var dragPosition by remember { mutableStateOf<Float?>(null) }
    var dragStretch by remember { mutableFloatStateOf(0f) }
    val position = animateFloatAsState(
        targetValue = dragPosition ?: selectedIndex.toFloat(),
        animationSpec = if (dragPosition != null) snap() else spring(.78f, Spring.StiffnessMediumLow),
        label = "dock lens travel",
    )
    val lift = animateFloatAsState(
        if (dragPosition != null || pressed.any { it }) 1f else 0f,
        spring(.71f, Spring.StiffnessMedium), label = "dock lens lift",
    )
    val stretch = animateFloatAsState(dragStretch, spring(.86f, Spring.StiffnessMedium), label = "dock lens stretch")

    Box(
        modifier = Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars)
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            .padding(start = 20.dp, end = 20.dp, top = DockTopSpace, bottom = DockBottomSpace),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(
            Modifier.widthIn(max = 416.dp).fillMaxWidth()
                .pointerInput(direction, view) {
                    detectHorizontalDragGestures(
                        onDragStart = { start ->
                            val x = if (direction > 0) start.x else size.width - start.x
                            dragPosition = (x / (size.width.toFloat() / count) - .5f).coerceIn(0f, lastIndex.toFloat())
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        },
                        onHorizontalDrag = { change, delta ->
                            val previous = dragPosition ?: return@detectHorizontalDragGestures
                            val slotWidth = size.width.toFloat() / count
                            // Use absolute pointer position: reversing at the edge never has a dead zone.
                            val x = if (direction > 0) change.position.x else size.width - change.position.x
                            val next = (x / slotWidth - .5f).coerceIn(0f, lastIndex.toFloat())
                            dragPosition = next
                            dragStretch = (abs(delta) / slotWidth * .9f).coerceIn(0f, .16f)
                            if (next.roundToInt() != previous.roundToInt()) {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                        },
                        onDragEnd = {
                            dragPosition?.let { select(it.roundToInt(), haptic = false) }
                            dragPosition = null
                            dragStretch = 0f
                        },
                        onDragCancel = {
                            dragPosition = null
                            dragStretch = 0f
                        },
                    )
                },
        ) {
            Row(Modifier.fillMaxWidth().liquidGlass(DockItemHeight / 2, 5.dp, backdrop = backdrop)
                .selectionLens(count, dark, { dragPosition ?: position.value }, { lift.value }, { stretch.value }, clear = true)
                .selectableGroup()) {
                workspaceDestinations.forEachIndexed { index, destination ->
                    val selected = index == selectedIndex
                    val previewIndex = dragPosition?.roundToInt() ?: selectedIndex
                    val preview = index == previewIndex
                    val normal = colors.onSurface.copy(alpha = .73f)
                    val accent = colors.onSurface
                    val touchScale = animateFloatAsState(
                        if (pressed[index] && !selected) .93f else 1f,
                        spring(.76f, Spring.StiffnessMedium), label = "dock tab touch",
                    )
                    Box(
                        Modifier.weight(1f).height(DockItemHeight).selectable(
                            selected = selected, interactionSource = interactions[index], indication = null,
                            role = Role.Tab, onClick = { select(index, haptic = true) },
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            Modifier.graphicsLayer {
                                val proximity = 1f - abs((dragPosition ?: position.value) - index).coerceIn(0f, 1f)
                                val scale = touchScale.value + .08f * lift.value * proximity
                                scaleX = scale
                                scaleY = scale
                            },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                        ) {
                            val tint = lerp(normal, accent, 1f - abs(position.value - index).coerceIn(0f, 1f))
                            Icon(if (preview) destination.selectedIcon else destination.icon, null, Modifier.size(23.dp), tint)
                            Text(destination.label, color = tint, fontSize = 11.sp, lineHeight = 13.sp,
                                fontWeight = if (preview) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
