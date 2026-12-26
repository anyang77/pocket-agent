package dev.pocketagent.extensions

import dev.pocketagent.agent.ReasoningEffortSupport
import dev.pocketagent.data.AiSettings
import dev.pocketagent.data.ModelProfile
import dev.pocketagent.data.allowsModel
import dev.pocketagent.data.toSettings

internal fun resolveSubagentSettings(
    parent: AiSettings,
    selection: ExtensionSettings,
    profiles: List<ModelProfile>,
): AiSettings {
    val profileId = selection.subagentProfileId
    if (profileId == null) {
        val effort = selection.subagentReasoningEffort ?: return parent
        return parent.copy(reasoningEffort = ReasoningEffortSupport.retainSelection(effort,
            emptyList(), parent.customReasoningEfforts))
    }
    val profile = profiles.firstOrNull { it.id == profileId }
        ?: error("子代理的模型配置已删除，请在设置中重新选择")
    val configured = profile.toSettings(parent.workspacePath)
    val model = selection.subagentModel ?: configured.model
    require(configured.allowsModel(model)) { "子代理模型未启用，请在设置中重新选择" }
    return configured.copy(model = model, reasoningEffort = ReasoningEffortSupport.retainSelection(
        selection.subagentReasoningEffort ?: configured.reasoningEffort,
        ReasoningEffortSupport.infer(model), configured.customReasoningEfforts,
    ))
}
