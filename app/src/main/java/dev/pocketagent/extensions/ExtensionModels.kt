package dev.pocketagent.extensions

import dev.pocketagent.agent.ToolDefinition
import org.json.JSONArray
import org.json.JSONObject

data class SkillInfo(val id: String, val name: String, val description: String, val path: String,
    val content: String, val builtIn: Boolean = false, val enabled: Boolean = true,
    val source: String = "", val revision: String = "", val license: String = "")

data class McpServerConfig(
    val id: String, val name: String, val transport: String = "http", val url: String = "",
    val command: String = "", val args: List<String> = emptyList(), val enabled: Boolean = true,
    val headers: Map<String, String> = emptyMap(), val env: Map<String, String> = emptyMap(),
    val dshConversation: Boolean = false,
    val dshPauseCustomPrompt: Boolean = false,
) {
    fun publicJson() = JSONObject().put("id", id).put("name", name).put("transport", transport)
        .put("url", url).put("command", command).put("args", JSONArray(args)).put("enabled", enabled)
}

// Only the explicit enable confirmation can grant all three legacy permissions together.
internal fun McpServerConfig.withDshEnabled(on: Boolean): McpServerConfig {
    require(isDsh)
    return copy(enabled = on, dshConversation = on, dshPauseCustomPrompt = on)
}

internal val McpServerConfig.dshActive: Boolean
    get() = isDsh && enabled && dshConversation && dshPauseCustomPrompt

data class McpServerState(val id: String, val status: String = "未连接", val toolCount: Int = 0,
    val tools: List<String> = emptyList(), val error: String? = null, val connecting: Boolean = false,
    val dshDetails: String? = null, val hasDshPreview: Boolean = false, val dshSkillCount: Int = 0) {
    val connectionLabel: String get() = when {
        dshDetails != null -> "$status · 已注册 $toolCount 个工具"
        toolCount > 0 -> "$status · $toolCount 个工具"
        else -> status
    }
}

internal fun dshConnectionDetails(stats: JSONObject): String = buildString {
    append("${stats.optInt("skills")} 个技能 · ${stats.optInt("sections")} 个提示段 · ${stats.optInt("listeners")} 个监听器")
    val presets = stats.optInt("presets")
    val panels = stats.optInt("panels")
    val routes = stats.optInt("routes")
    if (presets > 0) append("\n预设：$presets 个（仅登记，不切换 Agent）")
    if (panels > 0) append("\n面板：$panels 个（只读预览）")
    if (routes > 0) append("\nWeb 路由：$routes 条（仅进程内，未开放端口）")
    fun missing(key: String, label: String): Int {
        val count = stats.optInt(key).coerceAtLeast(0)
        if (count > 0) {
            append("\n未适配的$label：$count 项")
            val names = stats.optJSONArray("${key}Names")?.stringList().orEmpty().take(8)
            if (names.isNotEmpty()) append(names.joinToString("、", "（", if (names.size < count) "等）" else "）"))
        }
        return count
    }
    val known = missing("missingServices", "宿主服务") + missing("missingEvents", "宿主事件")
    val other = stats.optInt("unsupported") - known
    if (other > 0) append("\n其他未适配的宿主接口：$other 项")
    if (stats.optInt("errors") > 0) append("\n回调异常：${stats.optInt("errors")} 次")
}

data class ExtensionSettings(
    val subagentsEnabled: Boolean = true,
    val maxSubagents: Int = 3,
    val subagentProfileId: String? = null,
    val subagentModel: String? = null,
    /** Null keeps the parent effort (or the selected profile's default). `auto` is an explicit override. */
    val subagentReasoningEffort: String? = null,
)

data class SubagentTask(
    val id: String, val title: String, val task: String, val status: String = "等待中",
    val running: Boolean = true, val result: String = "", val detail: String = "",
    val tokens: Int = 0, val startedAt: Long = System.currentTimeMillis(), val endedAt: Long? = null,
)

data class ExtensionToolResult(val content: String, val success: Boolean = true, val preview: String = "")

data class McpTool(val serverId: String, val remoteName: String, val definition: ToolDefinition,
    val readOnly: Boolean = false)

internal fun JSONObject.stringMap(): Map<String, String> = keys().asSequence().associateWith { getString(it) }
internal fun JSONArray.stringList(): List<String> = List(length()) { getString(it) }
internal fun toolSchema(vararg properties: Pair<String, JSONObject>, required: List<String> = emptyList()) = JSONObject()
    .put("type", "object").put("properties", JSONObject().apply { properties.forEach { put(it.first, it.second) } })
    .put("required", JSONArray(required)).put("additionalProperties", false)
internal fun textProperty(description: String) = JSONObject().put("type", "string").put("description", description)
