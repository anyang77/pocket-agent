package dev.pocketagent.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.pocketagent.data.AiSettings
import dev.pocketagent.data.ModelServicePreset
import dev.pocketagent.data.normalizeEnabledModels
import dev.pocketagent.data.preferredModel
import kotlinx.coroutines.CancellationException
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal fun AiSettings.hasModelServiceAddress(): Boolean = modelServiceAddress(baseUrl) != null

private fun modelServiceAddress(url: String): HttpUrl? = url.trim().toHttpUrlOrNull()?.takeIf {
    it.username.isEmpty() && it.password.isEmpty() && it.query == null && it.fragment == null
}

internal fun retainsKeyOnNewOrigin(previous: AiSettings, draft: AiSettings): Boolean {
    if (previous.apiKey.isBlank() || previous.apiKey.trim() != draft.apiKey.trim()) return false
    val old = modelServiceAddress(previous.baseUrl) ?: return false
    val new = modelServiceAddress(draft.baseUrl) ?: return false
    return old.scheme != new.scheme || old.host != new.host || old.port != new.port
}

@Composable
internal fun ModelServiceFields(
    draft: AiSettings,
    onChange: (AiSettings) -> Unit,
    saved: AiSettings?,
    savedCatalog: List<String>,
    fetchModels: suspend (AiSettings) -> List<String>,
    onPresetSelected: (ModelServicePreset) -> Unit = {},
) {
    var showPresets by remember { mutableStateOf(false) }
    val preset = ModelServicePreset.forAddress(draft.baseUrl)
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { showPresets = true }, modifier = Modifier.fillMaxWidth()) {
            Text(preset?.let { "供应商预设：${it.label}" } ?: "选择供应商预设")
        }
        DropdownMenu(expanded = showPresets, onDismissRequest = { showPresets = false }) {
            ModelServicePreset.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    onClick = {
                        showPresets = false
                        onChange(option.applyTo(draft))
                        onPresetSelected(option)
                    },
                )
            }
        }
    }
    OutlinedTextField(
        value = draft.baseUrl,
        onValueChange = { onChange(draft.copy(baseUrl = it)) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text("服务地址（Base URL）") },
        singleLine = true,
    )
    OutlinedTextField(
        value = draft.apiKey,
        onValueChange = { onChange(draft.copy(apiKey = it)) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text("API Key") },
        supportingText = {
            Text(if (saved != null && retainsKeyOnNewOrigin(saved, draft))
                "地址已换到不同站点。获取模型或保存后会向新站点发送原 Key，请确认这是可信服务。"
            else "修改服务地址不会清空 Key；需要时可直接更换。")
        },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        singleLine = true,
    )
    ModelCatalogPicker(draft, onChange, saved, savedCatalog, fetchModels)
}

@Composable
private fun ModelCatalogPicker(
    draft: AiSettings,
    onChange: (AiSettings) -> Unit,
    saved: AiSettings?,
    savedCatalog: List<String>,
    fetchModels: suspend (AiSettings) -> List<String>,
) {
    val url = draft.baseUrl.trim().trimEnd('/')
    val key = draft.apiKey.trim()
    val sameConnection = saved != null && url == saved.baseUrl.trim().trimEnd('/') && key == saved.apiKey.trim()
    val ready = draft.hasModelServiceAddress() && key.isNotEmpty()
    var fetched by remember(url, key) { mutableStateOf<List<String>?>(null) }
    var loading by remember(url, key) { mutableStateOf(false) }
    var error by remember(url, key) { mutableStateOf(false) }
    var attempt by remember(url, key) { mutableStateOf(0) }
    var confirmFetch by remember(url, key) { mutableStateOf(false) }
    val cached = savedCatalog.takeIf { sameConnection }.orEmpty()
    LaunchedEffect(url, key, attempt) {
        // Use the catalog already fetched by Agent when editing a saved connection.
        // Untrusted draft endpoints are only contacted when the user requests it.
        if (!ready || (attempt == 0 && (!sameConnection || cached.isNotEmpty()))) return@LaunchedEffect
        loading = true
        error = false
        try {
            fetched = fetchModels(AiSettings(baseUrl = url, apiKey = key))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = true
        } finally {
            loading = false
        }
    }

    val catalog = fetched ?: cached
    val selected = draft.enabledModels ?: listOf(draft.model).filter(String::isNotBlank)
    val models = normalizeEnabledModels(catalog + selected)
    var query by rememberSaveable { mutableStateOf("") }
    var manual by rememberSaveable { mutableStateOf(false) }
    var customId by rememberSaveable { mutableStateOf("") }
    var chooseDefault by remember { mutableStateOf(false) }
    val updateModels: (List<String>) -> Unit = { ids ->
        val enabled = normalizeEnabledModels(ids)
        onChange(draft.copy(enabledModels = enabled, model = preferredModel(draft.model, enabled)))
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("启用模型（${selected.size}）", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            TextButton(onClick = {
                if (saved != null && retainsKeyOnNewOrigin(saved, draft)) confirmFetch = true else attempt++
            }, enabled = ready && !loading) {
                Text(if (loading) "正在获取…" else if (catalog.isEmpty()) "获取模型" else "刷新列表")
            }
        }
        Text(
            when {
                error -> "模型列表获取失败。请检查地址、Key 或网络后重试。"
                fetched?.isEmpty() == true -> "服务没有返回模型。必要时可手动添加模型 ID。"
                catalog.isEmpty() -> "填写地址和 Key 后获取列表，无需手输模型 ID。"
                draft.enabledModels == null && saved != null -> "当前未限制模型。勾选后，聊天菜单只显示已启用的模型。"
                else -> "勾选想用的模型，聊天切换菜单只显示已启用的模型。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (models.size > 8 || query.isNotEmpty()) {
            OutlinedTextField(value = query, onValueChange = { query = it }, label = { Text("搜索模型") },
                modifier = Modifier.fillMaxWidth(), singleLine = true)
        }
        if (models.isNotEmpty()) {
            val visible = models.filter { it.contains(query.trim(), ignoreCase = true) }
            if (visible.isEmpty()) Text("没有匹配的模型", style = MaterialTheme.typography.bodySmall)
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 248.dp)) {
                items(visible, key = { it }) { id ->
                    val checked = id in selected
                    Row(
                        Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) { enabled ->
                            updateModels(if (enabled) selected + id else selected - id)
                        }.padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked, onCheckedChange = null)
                        Text(id, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        if (selected.isNotEmpty()) {
            Box {
                OutlinedButton(onClick = { chooseDefault = true }, enabled = selected.size > 1) {
                    Text("默认模型：${preferredModel(draft.model, selected)}")
                }
                DropdownMenu(expanded = chooseDefault, onDismissRequest = { chooseDefault = false }) {
                    selected.forEach { id -> DropdownMenuItem(text = { Text(id) }, onClick = {
                        chooseDefault = false
                        onChange(draft.copy(model = id, enabledModels = selected))
                    }) }
                }
            }
        }
        TextButton(onClick = { manual = !manual }) { Text(if (manual) "收起手动添加" else "手动添加模型 ID…") }
        if (manual) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = customId, onValueChange = { customId = it }, label = { Text("模型 ID") },
                    modifier = Modifier.weight(1f), singleLine = true)
                TextButton(onClick = { updateModels(selected + customId); customId = "" }, enabled = customId.isNotBlank()) {
                    Text("添加")
                }
            }
        }
    }
    if (confirmFetch) {
        AlertDialog(
            onDismissRequest = { confirmFetch = false },
            title = { Text("用原 API Key 获取模型？") },
            text = { Text("这会把原 API Key 发送给 ${draft.baseUrl.trim()}。仅在信任该地址时继续。") },
            confirmButton = { TextButton(onClick = { confirmFetch = false; attempt++ }) { Text("继续获取") } },
            dismissButton = { TextButton(onClick = { confirmFetch = false }) { Text("取消") } },
        )
    }
}
