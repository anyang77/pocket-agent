package dev.pocketagent.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.pocketagent.ui.theme.glassBackdrop
import dev.pocketagent.ui.theme.liquidGlass
import kotlin.math.abs

/** The list is a sibling of both lenses. Only the list's content padding reserves space;
 * its viewport extends under the controls. The outer navigation has a separate capture. */
@Composable
internal fun LiquidWorkspace(
    modifier: Modifier,
    header: @Composable (DockBackdrop?) -> Unit,
    footer: @Composable (DockBackdrop?) -> Unit = {},
    snackbar: @Composable () -> Unit = {},
    wallpaper: DockBackdrop? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    val scene = rememberDockBackdrop()
    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        topBar = { header(scene) },
        bottomBar = { footer(scene) },
        snackbarHost = snackbar,
    ) { insets ->
        // An opaque sampled scene prevents the sharp original text bleeding through its blur.
        if (scene == null) {
            // Without a blur layer, keep list text entirely outside the translucent controls.
            Box(Modifier.fillMaxSize().padding(insets)) { content(PaddingValues(0.dp)) }
        } else {
            Box(Modifier.fillMaxSize().captureDockBackdrop(scene).then(glassBackdrop(wallpaper))) {
                content(insets)
            }
        }
    }
}

/** A single travelling lens, not a row of outlined buttons. */
@Composable
internal fun LiquidSegments(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < .5f
    val presses = remember(labels.size) { List(labels.size) { MutableInteractionSource() } }
    val pressed = presses.map { it.collectIsPressedAsState().value }.indexOf(true)
    val travel = animateFloatAsState(selected.toFloat(), spring(.80f, Spring.StiffnessMediumLow), label = "lens")
    val lift = animateFloatAsState(if (pressed >= 0) 1f else 0f, spring(.74f, Spring.StiffnessMedium), label = "press")
    Box(Modifier.fillMaxWidth().liquidGlass(radius = 28.dp, elevation = 1.dp).padding(2.dp)) {
        Row(Modifier.fillMaxWidth().selectionLens(labels.size, dark, { travel.value }, { lift.value },
            { abs(selected - travel.value).coerceAtMost(1f) * .08f }).selectableGroup()) {
            labels.forEachIndexed { index, label ->
                val active = index == selected
                Box(Modifier.weight(1f).height(48.dp).clip(CircleShape)
                    .selectable(active, interactionSource = presses[index], indication = null,
                        role = Role.Tab, onClick = { onSelect(index) }), contentAlignment = Alignment.Center) {
                    Text(label, color = if (active) colors.primary else colors.onSurfaceVariant,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
