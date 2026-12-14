package dev.pocketagent.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.pocketagent.data.ChatAttachment
import dev.pocketagent.ui.theme.GlassPanel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import androidx.compose.runtime.saveable.rememberSaveable
import android.widget.Toast
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AgentComposer(
    state: AppUiState,
    onDraft: (String) -> Unit,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onImages: (List<Uri>) -> Unit,
    onMentionQuery: (String?) -> Unit,
    onFile: (String) -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onRemoveQueued: (Long) -> Unit,
    onEditQueued: (Long, String) -> Unit,
    onSteerQueued: (Long) -> Unit,
    onResumeQueue: () -> Unit,
    onPauseQueue: () -> Unit,
    onCompactContext: () -> Unit,
    onComposerCommand: (String) -> Unit,
    backdrop: DockBackdrop?,
) {
    var value by remember(state.currentConversationId) { mutableStateOf(TextFieldValue(state.agentInputDraft)) }
    LaunchedEffect(state.agentInputDraft) {
        if (value.text != state.agentInputDraft) value = TextFieldValue(
            state.agentInputDraft, TextRange(state.agentInputDraft.length),
        )
    }
    val mention = activeFileMention(value.text, value.selection.start, value.selection.collapsed)
    LaunchedEffect(mention?.query, state.currentConversationId) { onMentionQuery(mention?.query) }
    DisposableEffect(Unit) { onDispose { onMentionQuery(null) } }
    val canSend = !state.agentAttachmentsLoading &&
        (value.text.isNotBlank() || state.agentAttachments.isNotEmpty())
    val keyboard = LocalSoftwareKeyboardController.current
    val platformView = androidx.compose.ui.platform.LocalView.current
    val send = {
        if (canSend) {
            platformView.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
            keyboard?.hide()
            onSend(value.text)
        }
    }
    val focusRequester = remember { FocusRequester() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(4), onImages)
    var commandsVisible by remember(state.currentConversationId) { mutableStateOf(false) }
    var restoreInputFocus by remember(state.currentConversationId) { mutableStateOf(false) }
    var confirmPlanExecution by remember(state.currentConversationId) { mutableStateOf(false) }
    LaunchedEffect(commandsVisible, restoreInputFocus) {
        if (!commandsVisible && restoreInputFocus) {
            withFrameNanos { }
            focusRequester.requestFocus()
            keyboard?.show()
            restoreInputFocus = false
        }
    }
    val pickImages = {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    val insertMention = {
        val pos = value.selection.min
        val prefix = if (pos > 0 && !value.text[pos - 1].isWhitespace()) " @" else "@"
        val text = value.text.replaceRange(pos, value.selection.max, prefix)
        value = TextFieldValue(text, TextRange(pos + prefix.length))
        onDraft(text)
        restoreInputFocus = true
    }

    Column(Modifier.fillMaxWidth().padding(top = 3.dp, bottom = 5.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        AgentQueueDock(state, onRemoveQueued, onEditQueued, onSteerQueued, onResumeQueue, onPauseQueue)
        if (commandsVisible) {
            GlassDialog(
                onDismissRequest = { commandsVisible = false },
            ) {
                val dismissCommands = LocalGlassDismiss.current
                ComposerCommandPanel(
                    state = state,
                    onAddImage = { dismissCommands(); pickImages() },
                    onMentionFile = { dismissCommands(); insertMention() },
                    onCompact = {
                        dismissCommands()
                        onCompactContext()
                    },
                    onCommand = { command ->
                        dismissCommands()
                        if (command == "/goal") {
                            val draft = if (value.text.startsWith("/goal ")) value.text else "/goal ${value.text}"
                            value = TextFieldValue(draft, TextRange(draft.length))
                            onDraft(draft)
                            restoreInputFocus = true
                        } else {
                            onComposerCommand(command)
                        }
                    },
                )
            }
        }
        if (confirmPlanExecution && state.agentPlanToExecute != null && !state.agentRunning) {
            GlassAlertDialog(
                onDismissRequest = { confirmPlanExecution = false },
                title = { Text("执行这份计划？") },
                text = { Text("将退出只读规划模式，按当前执行权限实施上方计划。") },
                confirmButton = {
                    TextButton(onClick = {
                        confirmPlanExecution = false
                        onComposerCommand("/execute-plan")
                    }) { Text("确认执行") }
                },
                dismissButton = { TextButton(onClick = LocalGlassDismiss.current) { Text("继续规划") } },
            )
        }
        if (state.agentPlanMode) {
            Row(Modifier.fillMaxWidth().padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("规划模式 · 只读", Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary)
                if (state.agentPlanToExecute != null) {
                    TextButton(onClick = { confirmPlanExecution = true }, enabled = !state.agentRunning) {
                        Text("按计划执行")
                    }
                }
                TextButton(onClick = { onComposerCommand("/plan") }, enabled = !state.agentRunning) { Text("退出") }
            }
        }
        if (mention != null) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 160.dp)) {
                    item {
                        Text(if (state.mentionFilesLoading) "搜索工作区…" else if (state.mentionFiles.isEmpty()) "没有匹配文件" else "引用工作区文件",
                            Modifier.padding(horizontal = 12.dp, vertical = 7.dp), style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    items(state.mentionFiles, key = { it.relativePath }) { file ->
                        Row(
                            Modifier.fillMaxWidth().clickable(enabled = !state.agentAttachmentsLoading) {
                                onFile(file.relativePath)
                                val updated = replaceFileMention(value.text, mention, file.relativePath)
                                value = TextFieldValue(updated.first, TextRange(updated.second))
                                onDraft(updated.first)
                                onMentionQuery(null)
                            }.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.Description, null, Modifier.size(17.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(file.relativePath, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        if (state.agentAttachments.isNotEmpty()) AttachmentRow(state.agentAttachments, onRemoveAttachment)
        GlassPanel(
            modifier = Modifier.fillMaxWidth(),
            radius = 28.dp,
            elevation = 5.dp,
            backdrop = backdrop,
        ) {
            Column(Modifier.fillMaxWidth()) {
                val colors = MaterialTheme.colorScheme
                val inputStyle = MaterialTheme.typography.bodyLarge
                BasicTextField(
                    value = value,
                    onValueChange = { value = it; onDraft(it.text) },
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                    minLines = 2,
                    maxLines = 5,
                    textStyle = inputStyle.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                    decorationBox = { innerTextField ->
                        Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 5.dp)) {
                            if (value.text.isEmpty()) {
                                Text(
                                    text = when {
                                        state.agentRunning -> "补充任务…"
                                        state.agentPlanMode -> "描述要规划的任务…"
                                        else -> "描述任务，@ 引用文件…"
                                    },
                                    style = inputStyle,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                Row(
                    Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { commandsVisible = true }, modifier = Modifier.size(48.dp)) {
                        if (state.agentAttachmentsLoading) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Box(Modifier.size(34.dp).background(colors.surfaceContainerHighest, CircleShape),
                                contentAlignment = Alignment.Center) {
                                Icon(Icons.Outlined.Add, "附件和更多功能", Modifier.size(21.dp))
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    if (state.agentRunning) {
                        ComposerActionButton("停止任务", Icons.Outlined.StopCircle, accent = false, onClick = onStop)
                    }
                    if (!state.agentRunning || canSend) {
                        ComposerActionButton(
                            if (state.agentRunning) "加入队列" else "发送",
                            Icons.Filled.ArrowUpward,
                            accent = true,
                            enabled = canSend,
                            onClick = send,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ComposerActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .87f else 1f, spring(), label = "composer action press")
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(48.dp), interactionSource = interaction) {
        Box(
            Modifier.size(34.dp).graphicsLayer { scaleX = scale; scaleY = scale }
                .background(if (accent && enabled) colors.primary else colors.surfaceContainerHighest, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, label, Modifier.size(20.dp), tint = when {
                !enabled -> colors.onSurfaceVariant.copy(alpha = .54f)
                accent -> colors.onPrimary
                else -> colors.onSurface
            })
        }
    }
}

@Composable
internal fun AttachmentRow(attachments: List<ChatAttachment>, onRemove: ((String) -> Unit)? = null, previewLabel: String? = null, directSave: Boolean = false) {
    var preview by remember { mutableStateOf<ChatAttachment?>(null) }
    var exportPath by rememberSaveable { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Keep the source independent of the preview: opening the system picker dismisses/recreates UI.
    val saveImage = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/*")) { uri ->
        val sourcePath = exportPath
        exportPath = null
        if (uri != null && sourcePath != null) {
            saving = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val source = File(sourcePath)
                        require(source.isFile && source.length() > 0) { "原图已丢失，请检查工作区" }
                        source.inputStream().use { input ->
                            val output = context.contentResolver.openOutputStream(uri, "wt")
                                ?: error("无法写入所选位置，请选择其他目录")
                            output.use { input.copyTo(it) }
                        }
                    }
                    Toast.makeText(context, "原图已保存到所选位置", Toast.LENGTH_LONG).show()
                } catch (error: Exception) {
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    Toast.makeText(context, "保存失败：${error.message ?: "请重试或选择其他目录"}", Toast.LENGTH_LONG).show()
                } finally {
                    saving = false
                }
            }
        }
    }
    preview?.let { attachment ->
        GlassDialog(onDismissRequest = { preview = null }) {
            Column(Modifier.padding(16.dp)) {
                Text(attachment.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(12.dp))
                if (attachment.isImage) AttachmentImage(attachment, Modifier.fillMaxWidth().heightIn(max = 480.dp), true)
                else {
                    val content by produceState("读取中…", attachment.path) {
                        value = withContext(Dispatchers.IO) { runCatching { java.io.File(attachment.path).readText() }.getOrDefault("附件已丢失") }
                    }
                    SelectionContainer { Text(content, Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(4.dp),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    if (attachment.isImage) TextButton(
                        enabled = !saving && exportPath == null,
                        onClick = {
                            exportPath = attachment.path
                            try {
                                saveImage.launch(attachment.name)
                            } catch (error: Exception) {
                                exportPath = null
                                Toast.makeText(context, "无法打开保存位置：${error.message}", Toast.LENGTH_LONG).show()
                            }
                        },
                    ) {
                        Icon(Icons.Outlined.FileDownload, contentDescription = null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (saving) "保存中…" else "保存原图")
                    }
                    TextButton(onClick = LocalGlassDismiss.current) { Text("关闭") }
                }
            }
        }
    }
    if (directSave) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val attachment = attachments.firstOrNull()
            OutlinedButton(onClick = { preview = attachment }, enabled = attachment != null, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.OpenInFull, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp)); Text("查看大图")
            }
            FilledTonalButton(enabled = attachment != null && !saving && exportPath == null,
                onClick = {
                    attachment?.let {
                        exportPath = it.path
                        try { saveImage.launch(it.name) } catch (error: Exception) {
                            exportPath = null
                            Toast.makeText(context, "无法打开保存位置：${error.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.FileDownload, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp)); Text(if (saving) "保存中…" else "保存原图")
            }
        }
    } else LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(attachments, key = { it.id }) { attachment ->
            Surface(onClick = { preview = attachment }, shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Row(Modifier.padding(start = 8.dp, end = if (onRemove == null) 10.dp else 0.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (attachment.isImage) AttachmentImage(attachment, Modifier.size(36.dp))
                    else Icon(Icons.Outlined.Description, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(previewLabel ?: attachment.sourcePath ?: attachment.name, Modifier.widthIn(max = 160.dp), maxLines = 1,
                        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                    if (onRemove != null) IconButton(onClick = { onRemove(attachment.id) }, Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.Close, "移除 ${attachment.name}", Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
internal fun AttachmentImage(attachment: ChatAttachment, modifier: Modifier, full: Boolean = false) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, attachment.path, full) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(attachment.path, bounds)
                require(bounds.outWidth > 0 && bounds.outHeight > 0) { "无法解码图片" }
                val maxDimension = if (full) 2048 else 256
                val options = BitmapFactory.Options().apply { inSampleSize = 1 }
                while (maxOf(bounds.outWidth, bounds.outHeight) / options.inSampleSize > maxDimension) {
                    options.inSampleSize *= 2
                }
                BitmapFactory.decodeFile(attachment.path, options)
            }.getOrNull()
        }
    }
    val decoded = bitmap
    if (decoded != null) Image(decoded.asImageBitmap(), attachment.name, modifier, contentScale = if (full) ContentScale.Fit else ContentScale.Crop)
    else Box(modifier, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.BrokenImage, "图片不可用") }
}

@Composable
internal fun CopyableCodeBlock(language: String, code: String) {
    val context = LocalContext.current
    var copied by remember(code) { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1800); copied = false } }
    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 11.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(language.ifBlank { "code" }, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = {
                    (context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager)
                        .setPrimaryClip(ClipData.newPlainText("code", code))
                    copied = true
                }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                    Icon(if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy, null, Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp)); Text(if (copied) "已复制" else "复制", style = MaterialTheme.typography.labelSmall)
                }
            }
            SelectionContainer {
                Text(code, Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 11.dp),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), softWrap = false)
            }
        }
    }
}
