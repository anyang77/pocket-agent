package dev.pocketagent.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.pocketagent.agent.ReasoningEffortSupport
import dev.pocketagent.data.preferredModel
import dev.pocketagent.extensions.ExtensionSettings

@Composable
internal fun SubagentModelSettings(state: AppUiState, save: (ExtensionSettings) -> Unit) {
    val settings = state.extensionSettings
    val editable = settings.subagentsEnabled && state.runningConversationIds.isEmpty() && !state.agentRunning
    val profileId = settings.subagentProfileId
    val active = state.modelProfiles.firstOrNull { it.id == profileId }
    val profile = active?.takeIf { profileId != null }
    val defaultModel = profile?.let { preferredModel(it.model, it.enabledModels) }.orEmpty()
    val model = if (profileId == null) state.settings.model else settings.subagentModel ?: defaultModel
    val efforts = if (profileId == null) {
        listOf("auto") + ReasoningEffortSupport.selectable(state.modelReasoningEfforts[model].orEmpty(), state.settings.customReasoningEfforts)
    } else listOf("auto") + ReasoningEffortSupport.selectable(ReasoningEffortSupport.infer(model), profile?.customReasoningEfforts)
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        HorizontalDivider()
        SubagentChoice("模型分组", profile?.name ?: if (profileId == null) "跟随主对话" else "已删除，请重新选择", editable,
            listOf(null to "跟随主对话") + state.modelProfiles.map { it.id to it.name }) { id ->
            save(settings.copy(subagentProfileId = id, subagentModel = null, subagentReasoningEffort = null))
        }
        if (profile != null) {
            val models = (profile.enabledModels ?: listOf(defaultModel)).filter(String::isNotBlank).distinct()
            SubagentChoice("模型", model.ifBlank { "请先配置模型" }, editable && models.isNotEmpty(),
                listOf(null to "分组默认${if (defaultModel.isNotBlank()) " · $defaultModel" else ""}") + models.map { it to it }) {
                save(settings.copy(subagentModel = it, subagentReasoningEffort = null))
            }
        }
        val inheritedEffort = if (profileId == null) "跟随主对话" else "使用分组默认"
        SubagentChoice("思考程度", settings.subagentReasoningEffort?.let(::reasoningEffortLabel) ?: inheritedEffort, editable,
            listOf(null to inheritedEffort) + efforts.map { it to reasoningEffortLabel(it) }) {
            save(settings.copy(subagentReasoningEffort = it))
        }
        Text("子代理只读检查当前任务的工作区，主 Agent 负责修改。选择独立分组时，委派的任务描述和必要上下文会发给该分组的模型服务。设置只影响新启动的子任务。",
            Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SubagentChoice(
    label: String, value: String, enabled: Boolean, choices: List<Pair<String?, String>>, onSelect: (String?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { expanded = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            Text("$label：$value ▾", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        GlassDropdownMenu(expanded && enabled, onDismissRequest = { expanded = false }, modifier = Modifier.heightIn(max = 360.dp)) {
            choices.forEach { (id, title) ->
                DropdownMenuItem(text = { Text(title) }, onClick = { expanded = false; onSelect(id) })
            }
        }
    }
}
