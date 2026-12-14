package dev.pocketagent.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.filled.KeyboardArrowDown
import dev.pocketagent.ui.theme.liquidGlass
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal fun workspaceDisplayName(path: String): String =
    path.trimEnd('/').substringAfterLast('/').ifBlank { path }

/** Shared hierarchy and safe touch spacing for the main workspace pages. */
@Composable
internal fun WorkspaceToolbar(
    title: String,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    onTitleClick: (() -> Unit)? = null,
    clickLabel: String? = null,
    backdrop: DockBackdrop? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp)
        .liquidGlass(radius = 26.dp, backdrop = backdrop)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = if (leading == null) 6.dp else 3.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leading?.invoke()
            val titleAction = if (onTitleClick == null) Modifier else Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClickLabel = clickLabel, onClick = onTitleClick)
            Column(Modifier.weight(1f).then(titleAction).heightIn(min = 48.dp)
                .padding(horizontal = 8.dp, vertical = 5.dp), verticalArrangement = Arrangement.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f, fill = false).semantics { heading() },
                        style = if (subtitle == null) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (onTitleClick != null) androidx.compose.material3.Icon(
                        androidx.compose.material.icons.Icons.Filled.KeyboardArrowDown, null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            actions()
        }
    }
}

@Composable
internal fun WorkspaceGroup(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth().liquidGlass(elevation = 1.dp),
        shape = RoundedCornerShape(22.dp),
        color = androidx.compose.ui.graphics.Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp,
        content = content,
    )
}
