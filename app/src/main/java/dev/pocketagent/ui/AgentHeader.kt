package dev.pocketagent.ui

import dev.pocketagent.data.chatModelChoices
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import dev.pocketagent.ui.theme.liquidGlass
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.pocketagent.agent.TokenUsage
import java.util.Locale
import kotlin.math.roundToInt

/** Compact toolbar: conversation identity, one usage control, and conversation actions. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun AgentHeaderBar(
    state: AppUiState,
    permissions: dev.pocketagent.agent.AgentPermissions,
    onPermissionsChanged: (dev.pocketagent.agent.AgentPermissions) -> Unit,
    contextLimit: Int,
    contextTokens: Int,
    tokensPerSecond: Float?,
    latestRequestUsage: TokenUsage?,
    taskUsage: TokenUsage?,
    sessionUsage: TokenUsage?,
    onModelSelected: (String) -> Unit,
    onProfileSelected: (String) -> Unit,
    onReasoningEffortSelected: (String) -> Unit,
    onRefreshModels: () -> Unit,
    onPromptSelected: (String?) -> Unit,
    onManagePrompts: () -> Unit,
    onNewConversation: () -> Unit,
    onInheritConversation: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenImageStudio: () -> Unit,
    onOpenWorkspacePicker: () -> Unit,
) {
    var contextVisible by rememberSaveable(state.currentConversationId) { mutableStateOf(false) }
    var conversationMenuExpanded by rememberSaveable(state.currentConversationId) { mutableStateOf(false) }
    var usageVisible by rememberSaveable(state.currentConversationId) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val activeProfile = state.modelProfiles.firstOrNull { it.id == state.activeProfileId }
    val occupancy = contextOccupancy(contextTokens, latestRequestUsage?.promptTokens, contextLimit)
    val overallUsage = remember(sessionUsage, taskUsage) {
        listOfNotNull(sessionUsage, taskUsage).maxByOrNull { it.requests }
    }
    val overallCacheRate = overallUsage?.takeIf { it.cacheMetricsAvailable }?.cacheHitRate
    fun closeContext() { contextVisible = false }

    Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button, onClickLabel = "切换模型、分组和思考等级") {
                        usageVisible = false; contextVisible = true
                    }
                    .heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        state.settings.model.ifBlank { "选择模型" },
                        Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                }
                val group = activeProfile?.name?.takeIf { it.isNotBlank() } ?: "未选择"
                Text(
                    "分组 $group  ·  思考 ${reasoningEffortLabel(state.settings.reasoningEffort)}",
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onOpenHistory, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.History, "历史对话", Modifier.size(22.dp), tint = colors.onSurfaceVariant)
            }
            Box {
                IconButton(onClick = { conversationMenuExpanded = true }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Outlined.Add, "对话菜单", Modifier.size(24.dp), tint = colors.onSurface)
                }
                GlassDropdownMenu(expanded = conversationMenuExpanded, onDismissRequest = { conversationMenuExpanded = false }) {
                    DropdownMenuItem(text = { Text("新建对话") }, onClick = {
                        conversationMenuExpanded = false; onNewConversation()
                    })
                    DropdownMenuItem(text = { Text("继承对话") }, onClick = {
                        conversationMenuExpanded = false; onInheritConversation()
                    })
                    DropdownMenuItem(text = { Text("图片创作") }, onClick = {
                        conversationMenuExpanded = false; onOpenImageStudio()
                    })
                }
            }
        }
        AgentUsageSummary(
            workspace = state.workspacePath,
            canChangeWorkspace = !state.workspaceChanging && state.currentConversationId != null,
            occupancy = occupancy, cacheRate = overallCacheRate,
            onWorkspaceClick = onOpenWorkspacePicker,
            onClick = { contextVisible = false; usageVisible = true },
        )
    }

    if (usageVisible) {
        GlassDialog(
            onDismissRequest = { usageVisible = false },
        ) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("缓存与用量", Modifier.padding(start = 4.dp, bottom = 8.dp), style = MaterialTheme.typography.headlineSmall)
                UsageMenuContent(
                    usage = latestRequestUsage, overall = overallUsage, overallRate = overallCacheRate,
                    occupancy = occupancy, tokensPerSecond = tokensPerSecond,
                )
            }
        }
    }

    if (contextVisible) {
        GlassDialog(
            onDismissRequest = ::closeContext,
        ) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
                val dismissSettings = LocalGlassDismiss.current
                Text("对话设置", Modifier.padding(start = 4.dp, bottom = 8.dp), style = MaterialTheme.typography.headlineSmall)
                AgentMenuItem(
                    title = "工作区", subtitle = state.workspacePath.ifBlank { "选择目录" },
                    enabled = !state.workspaceChanging && state.currentConversationId != null,
                    onClick = { dismissSettings(); onOpenWorkspacePicker() },
                )
                Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("执行权限", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    AgentPermissionControl(permissions, onPermissionsChanged)
                }
                AgentMenuDivider()
                ModelMenuContent(
                    state = state, activeProfile = activeProfile,
                    onProfileSelected = onProfileSelected,
                    onModelSelected = { dismissSettings(); onModelSelected(it) },
                    onReasoningEffortSelected = { dismissSettings(); onReasoningEffortSelected(it) },
                    onRefreshModels = onRefreshModels,
                    onPromptSelected = { dismissSettings(); onPromptSelected(it) },
                    onManagePrompts = { dismissSettings(); onManagePrompts() },
                )
            }
        }
    }
}

private fun cacheRateLabel(rate: Float?): String =
    rate?.let { "${(it.coerceIn(0f, 1f) * 100).roundToInt()}%" } ?: "—"

@Composable
private fun AgentUsageSummary(
    workspace: String,
    canChangeWorkspace: Boolean,
    occupancy: ContextOccupancy,
    cacheRate: Float?,
    onWorkspaceClick: () -> Unit,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val labelStyle = MaterialTheme.typography.labelMedium
    val numberStyle = labelStyle.copy(fontFeatureSettings = "tnum")
    val folder: @Composable (Modifier) -> Unit = { modifier ->
        Row(
            modifier.clip(RoundedCornerShape(12.dp))
                .clickable(enabled = canChangeWorkspace, role = Role.Button,
                    onClickLabel = "切换当前对话的工作区", onClick = onWorkspaceClick)
                .heightIn(min = 48.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(Icons.Outlined.FolderOpen, null, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
            Text(workspaceDisplayName(workspace).ifBlank { "选择工作区" },
                style = labelStyle, color = colors.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    val metrics: @Composable (Modifier) -> Unit = { modifier ->
        Row(
            modifier.clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClickLabel = "查看缓存和用量详情", onClick = onClick)
                .heightIn(min = 48.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("缓存命中", style = labelStyle, color = colors.onSurfaceVariant)
                Text(cacheRateLabel(cacheRate), style = numberStyle, color = colors.onSurface)
            }
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.End)) {
                ContextRing(occupancy, diameter = 16.dp, lineWidth = 2.dp)
                Text("上下文", style = labelStyle, color = colors.onSurfaceVariant)
                Text(occupancy.percent?.let { "$it%" } ?: "—", style = numberStyle,
                    color = if (occupancy.nearLimit) colors.error else colors.onSurface)
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Reserve both 100% readouts so streaming updates never move the workspace.
        val metricsWidth = 44.dp + 168.dp * LocalDensity.current.fontScale
        if (maxWidth >= metricsWidth + 104.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                folder(Modifier.weight(1f))
                metrics(Modifier.width(metricsWidth))
            }
        } else {
            Column {
                folder(Modifier.fillMaxWidth())
                metrics(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun ContextRing(occupancy: ContextOccupancy, diameter: Dp, lineWidth: Dp) {
    val colors = MaterialTheme.colorScheme
    val track = colors.outlineVariant
    val fill = if (occupancy.nearLimit) colors.error else colors.primary
    val progress by animateFloatAsState(occupancy.fraction ?: 0f, tween(220), label = "context-usage")
    Canvas(Modifier.size(diameter)) {
        val strokeWidth = lineWidth.toPx()
        val radius = (size.minDimension - strokeWidth) / 2f
        if (radius <= 0f) return@Canvas
        val stroke = Stroke(strokeWidth, cap = StrokeCap.Round)
        drawCircle(track, radius, style = stroke)
        if (occupancy.fraction == null || progress <= 0f) return@Canvas
        if (progress >= 1f) {
            drawCircle(fill, radius, style = stroke)
        } else {
            drawArc(fill, -90f, 360f * progress, false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = Size(2 * radius, 2 * radius), style = stroke)
        }
    }
}

private fun speedLabel(tokensPerSecond: Float?): String =
    if (tokensPerSecond == null || tokensPerSecond <= 0f) {
        "-- t/s"
    } else {
        String.format(Locale.US, "%.1f t/s", tokensPerSecond)
    }

@Composable
private fun ModelMenuContent(
    state: AppUiState,
    activeProfile: dev.pocketagent.data.ModelProfile?,
    onProfileSelected: (String) -> Unit,
    onModelSelected: (String) -> Unit,
    onReasoningEffortSelected: (String) -> Unit,
    onRefreshModels: () -> Unit,
    onPromptSelected: (String?) -> Unit,
    onManagePrompts: () -> Unit,
) {
    AgentMenuSection(
        text = if (state.modelProfiles.size > 1) "模型配置" else "当前配置",
        trailing = activeProfile?.name,
    )
    if (state.modelProfiles.isEmpty()) {
        AgentMenuItem(
            title = "尚未配置模型",
            subtitle = state.settings.baseUrl,
            enabled = false,
            onClick = {},
        )
    } else {
        state.modelProfiles.forEach { profile ->
            AgentMenuItem(
                title = profile.name,
                subtitle = "${profile.model} · ${profile.baseUrl}",
                selected = profile.id == state.activeProfileId,
                onClick = { onProfileSelected(profile.id) },
            )
        }
    }
    AgentMenuDivider()
    AgentMenuSection(text = "模型")
    val choices = state.settings.chatModelChoices(state.availableModels)
    if (choices.isEmpty()) {
        AgentMenuItem(
            title = if (state.modelsLoading) "正在获取模型…" else "没有可用模型",
            enabled = false,
            onClick = {},
        )
    } else {
        choices.forEach { model ->
            AgentMenuItem(
                title = model,
                selected = model == state.settings.model,
                onClick = { onModelSelected(model) },
            )
        }
    }
    AgentMenuDivider()
    EffortMenuContent(state = state, onSelected = onReasoningEffortSelected)
    AgentMenuDivider()
    AgentMenuSection(text = "Agent", trailing = state.promptPresets.active?.name ?: "默认")
    AgentMenuItem(
        title = "默认",
        subtitle = "仅使用内置通用提示词",
        selected = state.promptPresets.activeId == null,
        onClick = { onPromptSelected(null) },
    )
    state.promptPresets.items.forEach { preset ->
        AgentMenuItem(
            title = preset.name,
            subtitle = preset.content,
            selected = state.promptPresets.activeId == preset.id,
            onClick = { onPromptSelected(preset.id) },
        )
    }
    AgentMenuItem(
        title = "管理 Agent…",
        subtitle = "自定义名字、头像和角色提示词",
        onClick = onManagePrompts,
    )
    AgentMenuDivider()
    AgentMenuItem(
        title = if (state.modelsLoading) "正在刷新模型列表…" else "刷新模型列表",
        enabled = !state.modelsLoading,
        onClick = onRefreshModels,
    )
}

/** Shared "思考等级" list, used by both the model menu and the compact effort pill. */
@Composable
private fun EffortMenuContent(
    state: AppUiState,
    onSelected: (String) -> Unit,
) {
    val current = state.settings.reasoningEffort
    val efforts = state.modelReasoningEfforts[state.settings.model].orEmpty()
    AgentMenuSection(
        text = "思考等级",
        trailing = reasoningEffortLabel(current),
    )
    AgentMenuItem(
        title = "自动",
        subtitle = "由服务商决定",
        selected = current == "auto",
        onClick = { onSelected("auto") },
    )
    dev.pocketagent.agent.ReasoningEffortSupport.selectable(efforts, state.settings.customReasoningEfforts).forEach { effort ->
        AgentMenuItem(
            title = reasoningEffortLabel(effort),
            subtitle = if (state.settings.customReasoningEfforts != null) "配置指定 · 请确认供应商支持"
                else if (efforts.isEmpty()) "手动指定 · 供应商支持情况未验证" else null,
            selected = current == effort,
            onClick = { onSelected(effort) },
        )
    }
    if (efforts.isEmpty() && state.settings.customReasoningEfforts == null) {
        AgentMenuItem(
            title = "未声明等级；不支持时请改回自动",
            enabled = false,
            onClick = {},
        )
    }
}

@Composable
private fun UsageMenuContent(
    usage: TokenUsage?,
    overall: TokenUsage?,
    overallRate: Float?,
    occupancy: ContextOccupancy,
    tokensPerSecond: Float?,
) {
    val colors = MaterialTheme.colorScheme
    val overallPercent = cacheRateLabel(overallRate)
    Row(
        Modifier.fillMaxWidth().liquidGlass(18.dp, 0.dp).padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ContextRing(occupancy, diameter = 40.dp, lineWidth = 4.dp)
        Column(Modifier.weight(1f)) {
            Text("上下文窗口", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
            Text(
                occupancy.usedTokens?.let { "${formatTokenCount(it)} / ${formatTokenCount(occupancy.limit)} Token" }
                    ?: "暂无用量 · 上限 ${formatTokenCount(occupancy.limit)} Token",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
            )
        }
        Text(
            occupancy.percent?.let { "$it%" } ?: "—",
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            color = if (occupancy.nearLimit) colors.error else colors.onSurface,
        )
    }
    AgentMenuRow(label = "剩余空间", value = occupancy.remaining?.let { formatTokenCount(it) } ?: "—")
    AgentMenuRow(label = "自动压缩线", value = formatTokenCount(occupancy.compactAt))
    AgentMenuDivider()
    AgentMenuSection(text = "缓存命中率（整体）", trailing = overallPercent)
    AgentMenuRow(
        label = "命中 / 已统计输入",
        value = if (overall != null && overallRate != null) {
            "${formatTokenCount(overall.cacheHitTokens)} / " +
                formatTokenCount(overall.cacheMeasuredPromptTokens)
        } else {
            "--"
        },
    )
    if (overall != null && overall.cacheMeasuredPromptTokens < overall.promptTokens) {
        AgentMenuRow(label = "未返回缓存统计的输入",
            value = formatTokenCount(overall.promptTokens - overall.cacheMeasuredPromptTokens))
    }
    AgentMenuRow(label = "累计请求", value = overall?.requests?.toString() ?: "--")
    AgentMenuRow(
        label = "最近一次请求",
        value = when {
            usage == null -> "--"
            !usage.cacheMetricsAvailable -> "服务商未返回"
            else -> usage.cacheHitRate?.let { "${(it * 100).roundToInt()}%" } ?: "--"
        },
    )
    AgentMenuDivider()
    AgentMenuSection(text = "生成速度")
    AgentMenuRow(
        label = "当前",
        value = speedLabel(tokensPerSecond),
        accent = tokensPerSecond?.let { MaterialTheme.colorScheme.primary },
        emphasized = true,
    )
    AgentMenuRow(
        label = "输出 Token",
        value = formatTokenCount(overall?.completionTokens ?: 0),
    )
}
