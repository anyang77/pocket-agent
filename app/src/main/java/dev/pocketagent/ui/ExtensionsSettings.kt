package dev.pocketagent.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.pocketagent.extensions.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Settings actions stay together so the extensions panel can be used from any settings layout. */
class ExtensionActions(
    val refresh: () -> Unit,
    val saveSettings: (ExtensionSettings) -> Unit,
    val setSkillEnabled: (String, Boolean) -> Unit,
    val removeSkill: (String) -> Unit,
    val importSkill: suspend (Uri) -> String,
    val importDsh: suspend (Uri) -> String,
    val saveServer: (McpServerConfig) -> Unit,
    val removeServer: (String) -> Unit,
    val importServers: (String) -> Unit,
    val testServer: (String) -> Unit,
    val dshPreview: suspend (String) -> String,
    val browseCatalog: (String, String, String, Boolean) -> Unit,
    val refreshCatalog: () -> Unit,
    val inspectSkill: (CatalogSkill?) -> Unit,
    val installSkill: (CatalogSkill) -> Unit,
    val inspectServer: (CatalogMcp?) -> Unit,
    val readDocument: (String?) -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExtensionsSettings(state: AppUiState, actions: ExtensionActions) {
    var online by rememberSaveable { mutableStateOf<String?>(null) }
    var panel by rememberSaveable { mutableStateOf<String?>(null) }
    var editServer by remember { mutableStateOf<McpServerConfig?>(null) }
    var newServer by rememberSaveable { mutableStateOf(false) }
    var importConfig by rememberSaveable { mutableStateOf(false) }
    var deleteSkill by remember { mutableStateOf<SkillInfo?>(null) }
    var viewSkill by remember { mutableStateOf<SkillInfo?>(null) }
    var importingSkill by remember { mutableStateOf(false) }
    var skillImportNotice by rememberSaveable { mutableStateOf<String?>(null) }
    var skillImportFailed by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var importingDsh by remember { mutableStateOf(false) }
    var dshNotice by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmPlugin by remember { mutableStateOf<McpServerConfig?>(null) }
    var deletePlugin by remember { mutableStateOf<McpServerConfig?>(null) }
    val dshPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            importingDsh = true
            dshNotice = null
            try { dshNotice = "已导入 ${actions.importDsh(uri)}，尚未启用或执行。" }
            catch (error: CancellationException) { throw error }
            catch (error: Exception) { dshNotice = "导入失败：${error.localizedMessage ?: "无法读取插件"}" }
            finally { importingDsh = false }
        }
    }
    val skillPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importingSkill = true
            skillImportNotice = null
            scope.launch {
                try {
                    val name = actions.importSkill(uri)
                    skillImportFailed = false
                    skillImportNotice = "已导入 $name，默认停用。检查内容后可在下方启用。"
                } catch (error: CancellationException) { throw error }
                catch (error: Exception) {
                    skillImportFailed = true
                    skillImportNotice = "导入失败：${error.localizedMessage ?: "无法读取技能文件"}"
                } finally { importingSkill = false }
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Agent 扩展", style = MaterialTheme.typography.titleSmall)
        WorkspaceGroup {
            Column {
                ExtensionRow(Icons.Outlined.MenuBook, "技能", "${state.skills.count { it.enabled }} 项已启用") { panel = "技能"; actions.refresh() }
                HorizontalDivider(Modifier.padding(start = 52.dp))
                ExtensionRow(Icons.Outlined.Extension, "DSH 插件", "${state.mcpServers.count { it.isDsh && it.enabled }} 项已启用") { panel = "DSH 插件"; actions.refresh() }
                HorizontalDivider(Modifier.padding(start = 52.dp))
                ExtensionRow(Icons.Outlined.Settings, "MCP 服务", "${state.mcpServers.count { !it.isDsh && it.enabled }} 项已启用") { panel = "MCP 服务"; actions.refresh() }
                HorizontalDivider(Modifier.padding(start = 52.dp))
                ExtensionRow(Icons.Outlined.AccountTree, "子代理", if (state.extensionSettings.subagentsEnabled) "最多 ${state.extensionSettings.maxSubagents} 个并行任务" else "已关闭") { panel = "子代理" }
            }
        }
    }
    panel?.let { title ->
        GlassDialog(onDismissRequest = { panel = null }) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    if (title == "技能") {
                        IconButton(onClick = actions.refresh) { Icon(Icons.Outlined.Refresh, "刷新技能") }
                    }
                    if (title == "MCP 服务") {
                        TextButton(onClick = { importConfig = true }, enabled = !state.agentRunning) { Text("导入 JSON") }
                        IconButton(onClick = { newServer = true }, enabled = !state.agentRunning) { Icon(Icons.Outlined.Add, "添加 MCP 服务") }
                    }
                }
                if (title == "技能" || title == "MCP 服务") {
                    TextButton(onClick = { online = if (title == "技能") "skills" else "mcp" }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.CloudDownload, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(if (title == "技能") "浏览在线技能仓库" else "浏览 MCP 在线目录")
                    }
                }
                when (title) {
                    "子代理" -> {
                        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("允许使用子代理", style = MaterialTheme.typography.bodyMedium)
                                Text("复杂任务可并行检索、分析和复核。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(state.extensionSettings.subagentsEnabled, { actions.saveSettings(state.extensionSettings.copy(subagentsEnabled = it)) })
                        }
                        Text("最大并行数", style = MaterialTheme.typography.labelLarge)
                        LiquidSegments(listOf("1", "2", "3"), state.extensionSettings.maxSubagents - 1) { index ->
                            actions.saveSettings(state.extensionSettings.copy(maxSubagents = index + 1))
                        }
                        SubagentModelSettings(state, actions.saveSettings)
                    }
                    "技能" -> {
                        TextButton(onClick = { skillPicker.launch(arrayOf("*/*")) },
                            enabled = !importingSkill && !state.agentRunning, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Outlined.FileOpen, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                            Text(if (importingSkill) "正在导入…" else "从文件导入技能")
                        }
                        skillImportNotice?.let { notice ->
                            Text(notice, style = MaterialTheme.typography.bodySmall, color = if (skillImportFailed)
                                MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                        }
                        Text("支持 SKILL.md 或单个技能的 ZIP 包。工作区技能从 .agents/skills 或 .codemate/skills 读取。",
                            Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        LazyColumn(Modifier.heightIn(max = 480.dp)) {
                            items(state.skills, key = { it.id }) { skill ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f).clickable { viewSkill = skill }) {
                                        Text(skill.name, style = MaterialTheme.typography.bodyMedium)
                                        Text(skill.description, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(if (skill.builtIn) "内置" else if (skill.source.isNotBlank()) "${skill.source} · ${skill.revision.take(7)}" else skill.path, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (!skill.builtIn && "/files/skills/" in skill.path) {
                                        IconButton(onClick = { deleteSkill = skill }, enabled = !state.agentRunning) {
                                            Icon(Icons.Outlined.Delete, "删除 ${skill.name}", Modifier.size(18.dp))
                                        }
                                    }
                                    Switch(skill.enabled, { actions.setSkillEnabled(skill.id, it) })
                                }
                                HorizontalDivider()
                            }
                        }
                    }
                    "MCP 服务", "DSH 插件" -> {
                        val plugins = title == "DSH 插件"
                        val entries = state.mcpServers.filter { it.isDsh == plugins }
                        if (plugins) {
                            TextButton(onClick = { dshPicker.launch(arrayOf("*/*")) }, enabled = !importingDsh && !state.agentRunning) {
                                Text(if (importingDsh) "正在校验并导入…" else "导入 DSH 插件（.tgz / .tar.gz）")
                            }
                            Text("Node.js 26+ · 启用后插件参与对话。关闭即可恢复原配置。", style = MaterialTheme.typography.bodySmall)
                            dshNotice?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        } else Text("支持 Streamable HTTP 与本机 stdio。连接后工具会提供给 Agent，调用过程显示在对话中。",
                            Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (entries.isEmpty()) Text(if (plugins) "尚未导入插件" else "尚未添加服务", Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        LazyColumn(Modifier.heightIn(max = 480.dp)) {
                            items(entries, key = { it.id }) { config ->
                                val connection = state.mcpStates[config.id]
                                Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f).clickable(enabled = !config.isDsh) { editServer = config }) {
                                            Text(config.name, style = MaterialTheme.typography.bodyMedium)
                                            Text(if (config.transport == "http") config.url else "${config.command} ${config.args.joinToString(" ")}",
                                                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        if (config.isDsh) {
                                            IconButton(onClick = { deletePlugin = config }, enabled = !state.agentRunning && connection?.connecting != true) {
                                                Icon(Icons.Outlined.Delete, "删除插件", Modifier.size(18.dp))
                                            }
                                        } else IconButton(onClick = { editServer = config }, enabled = !state.agentRunning) { Icon(Icons.Outlined.Edit, "编辑 ${config.name}", Modifier.size(18.dp)) }
                                        Switch(config.enabled, { on ->
                                            when {
                                                !config.isDsh -> actions.saveServer(config.copy(enabled = on))
                                                on -> confirmPlugin = config
                                                else -> actions.saveServer(config.withDshEnabled(false))
                                            }
                                        }, enabled = !state.agentRunning && connection?.connecting != true)
                                    }
                                    if (config.isDsh && config.enabled && !config.dshActive) {
                                        Text("沿用旧版授权。关闭再开启，可确认使用插件提示词和技能。",
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(connection?.connectionLabel ?: "未连接",
                                            Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        TextButton(onClick = { actions.testServer(config.id) }, enabled = !state.agentRunning && connection?.connecting != true && (!config.isDsh || config.enabled)) {
                                            Text(if (connection?.connecting == true) "连接中…" else "测试连接")
                                        }
                                    }
                                    connection?.dshDetails?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                    if (config.isDsh && config.enabled && connection?.hasDshPreview == true) {
                                        var preview by remember(connection) { mutableStateOf<String?>(null) }
                                        var loading by remember(connection) { mutableStateOf(false) }
                                        TextButton(enabled = !loading && !state.agentRunning, onClick = {
                                            loading = true
                                            scope.launch {
                                                try { preview = actions.dshPreview(config.id).ifBlank { "暂无可预览的文本" } }
                                                catch (e: CancellationException) { throw e }
                                                catch (_: Exception) { preview = "预览失败，请重新测试连接。" }
                                                finally { loading = false }
                                            }
                                        }) { Text(if (loading) "读取中…" else "查看预设和面板") }
                                        preview?.let { body ->
                                            GlassAlertDialog(onDismissRequest = { preview = null },
                                                title = { Text("插件只读预览") },
                                                text = { Text(body, Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) },
                                                confirmButton = { TextButton(onClick = { preview = null }) { Text("关闭") } })
                                        }
                                    }
                                    connection?.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                                    if (connection?.tools?.isNotEmpty() == true) Text(connection.tools.joinToString(" · "),
                                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                HorizontalDivider()
                            }
                        }
                    }
                }
            }
        }
    }
    online?.let { OnlineExtensions(it, state, actions) { online = null; actions.inspectSkill(null) } }
    confirmPlugin?.let { plugin ->
        GlassAlertDialog(onDismissRequest = { confirmPlugin = null }, title = { Text("启用 ${plugin.name}？") }, text = {
            Text("插件将参与所有普通执行会话，并提供工具。\n\n" +
                "• 提供有效提示时，临时替换原 Agent 的自定义提示词。\n" +
                "• 注册技能时，临时改用插件技能。没有插件技能时保留原技能。\n\n" +
                "不会删除原配置。关闭后停止参与，模型和权限审批不变。\n\n" +
                "插件可接收并在本机保存模型名、本轮输入、可见回复、工具名及执行状态。测试连接或运行任务会执行第三方 JS，Node 权限限制不是安全沙箱。请仅启用可信插件。",
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()))
        }, confirmButton = { TextButton(enabled = !state.agentRunning, onClick = {
            actions.saveServer(plugin.withDshEnabled(true)); confirmPlugin = null
        }) { Text("信任并启用") } },
            dismissButton = { TextButton(onClick = { confirmPlugin = null }) { Text("取消") } })
    }
    deletePlugin?.let { plugin ->
        GlassAlertDialog(onDismissRequest = { deletePlugin = null }, title = { Text("删除 ${plugin.name}？") }, text = {
            Text("将清除本机插件和状态数据，不影响原始压缩包。")
        }, confirmButton = { TextButton(onClick = { actions.removeServer(plugin.id); deletePlugin = null }) { Text("删除") } },
            dismissButton = { TextButton(onClick = { deletePlugin = null }) { Text("取消") } })
    }
    if (newServer || editServer != null) McpServerEditor(editServer, { newServer = false; editServer = null },
        onSave = { actions.saveServer(it); newServer = false; editServer = null }, onDelete = { actions.removeServer(it); editServer = null })
    if (importConfig) {
        var text by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        GlassAlertDialog(onDismissRequest = { importConfig = false }, title = { Text("导入 MCP 配置") }, text = {
            Column {
                GlassField(text, { text = it; error = null }, Modifier.fillMaxWidth().heightIn(max = 300.dp),
                    placeholder = { Text("{\"mcpServers\": {\"服务名称\": {\"url\": \"https://…/mcp\"}}}") }, label = { Text("JSON 配置") })
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        }, confirmButton = { TextButton(onClick = {
            try { parseMcpConfig(text); actions.importServers(text); importConfig = false }
            catch (failure: Exception) { error = failure.message }
        }, enabled = text.isNotBlank()) { Text("导入") } }, dismissButton = { TextButton(onClick = LocalGlassDismiss.current) { Text("取消") } })
    }
    viewSkill?.let { skill ->
        GlassAlertDialog(onDismissRequest = { viewSkill = null }, title = { Text(skill.name) }, text = {
            SelectionContainer { Text(skill.content, Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodySmall) }
        }, confirmButton = { TextButton(onClick = LocalGlassDismiss.current) { Text("关闭") } })
    }
    deleteSkill?.let { skill ->
        GlassAlertDialog(onDismissRequest = { deleteSkill = null }, title = { Text("删除技能？") },
            text = { Text("${skill.name} 及其附带文件将从应用内删除，不影响原始导入文件。") },
            confirmButton = { TextButton(onClick = { actions.removeSkill(skill.id); deleteSkill = null }) { Text("删除") } },
            dismissButton = { TextButton(onClick = LocalGlassDismiss.current) { Text("取消") } })
    }
}

@Composable
private fun ExtensionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, summary: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Outlined.ChevronRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun McpServerEditor(config: McpServerConfig?, onDismiss: () -> Unit, onSave: (McpServerConfig) -> Unit, onDelete: (String) -> Unit) {
    var name by remember { mutableStateOf(config?.name.orEmpty()) }
    var transport by remember { mutableStateOf(config?.transport ?: "http") }
    var url by remember { mutableStateOf(config?.url.orEmpty()) }
    var command by remember { mutableStateOf(config?.command.orEmpty()) }
    var args by remember { mutableStateOf(JSONArray(config?.args.orEmpty()).toString()) }
    var headers by remember { mutableStateOf(JSONObject(config?.headers.orEmpty()).toString(2)) }
    var env by remember { mutableStateOf(JSONObject(config?.env.orEmpty()).toString(2)) }
    var error by remember { mutableStateOf<String?>(null) }
    var deleteConfirm by remember { mutableStateOf(false) }
    if (deleteConfirm) GlassAlertDialog(onDismissRequest = { deleteConfirm = false }, title = { Text("删除 MCP 服务？") },
        text = { Text(name) }, confirmButton = { TextButton(onClick = { config?.let { onDelete(it.id) }; onDismiss() }) { Text("删除") } },
        dismissButton = { TextButton(onClick = LocalGlassDismiss.current) { Text("取消") } })
    GlassDialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (config == null) "添加 MCP 服务" else "编辑 MCP 服务", style = MaterialTheme.typography.titleMedium)
            GlassField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("服务名称") }, singleLine = true)
            LiquidSegments(listOf("HTTP", "本机 stdio"), if (transport == "http") 0 else 1) {
                transport = if (it == 0) "http" else "stdio"
            }
            if (transport == "http") {
                GlassField(url, { url = it }, Modifier.fillMaxWidth(), label = { Text("MCP 地址") }, placeholder = { Text("https://example.com/mcp") }, singleLine = true)
                GlassField(headers, { headers = it }, Modifier.fillMaxWidth(), label = { Text("请求头 JSON") }, maxLines = 4,
                    visualTransformation = PasswordVisualTransformation())
                Text("例如 {\"Authorization\":\"Bearer …\"}，加密保存在本机。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                GlassField(command, { command = it }, Modifier.fillMaxWidth(), label = { Text("命令") }, placeholder = { Text("npx 或 python") }, singleLine = true)
                GlassField(args, { args = it }, Modifier.fillMaxWidth(), label = { Text("参数 JSON 数组") }, placeholder = { Text("[\"-y\", \"服务包名\"]") }, maxLines = 4)
                GlassField(env, { env = it }, Modifier.fillMaxWidth(), label = { Text("环境变量 JSON") }, maxLines = 4,
                    visualTransformation = PasswordVisualTransformation())
                Text("使用内置 Termux 环境运行，所需服务包请先安装。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Button(onClick = {
                try {
                    val updated = McpServerConfig(config?.id ?: UUID.randomUUID().toString(), name.trim(), transport, url.trim(), command.trim(),
                        JSONArray(args).stringList(), config?.enabled ?: true, JSONObject(headers).stringMap(), JSONObject(env).stringMap())
                    validateMcpServer(updated); onSave(updated)
                } catch (failure: Exception) { error = failure.message ?: "配置格式无效" }
            }, modifier = Modifier.fillMaxWidth()) { Text("保存") }
            if (config != null) TextButton(onClick = { deleteConfirm = true }, Modifier.fillMaxWidth()) { Text("删除服务", color = MaterialTheme.colorScheme.error) }
        }
    }
}
