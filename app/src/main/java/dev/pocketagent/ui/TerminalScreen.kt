package dev.pocketagent.ui

import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.termux.view.TerminalView
import dev.pocketagent.ui.theme.liquidGlass
import dev.pocketagent.ui.theme.glassBackdrop
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun TerminalScreen(
    state: AppUiState,
    terminalManager: TerminalSessionManager,
    onInstallRuntime: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.5f
    val console = Color(terminalManager.consoleBackground(dark))
    val workspaceReady = state.workspaceReady && !state.workspaceChanging
    val terminalReady = workspaceReady && state.capabilities.internalTermuxReady
    LaunchedEffect(terminalManager, dark) { terminalManager.setDarkTheme(dark) }

    val scene = rememberDockBackdrop()
    Box(modifier) {
        // Keep the native terminal out of the capture, so PTY updates never redraw the lenses.
        Box(Modifier.matchParentSize().captureDockBackdrop(scene).then(glassBackdrop()))
        TerminalWorkspace(state, terminalManager, console, workspaceReady, terminalReady, scene, onInstallRuntime)
    }
}

@Composable
private fun TerminalWorkspace(
    state: AppUiState,
    terminalManager: TerminalSessionManager,
    console: Color,
    workspaceReady: Boolean,
    terminalReady: Boolean,
    scene: DockBackdrop?,
    onInstallRuntime: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
            .liquidGlass(radius = 25.dp, backdrop = scene).heightIn(min = 48.dp).padding(start = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Terminal, "终端", Modifier.size(19.dp), tint = colors.primary)
            Text(workspaceDisplayName(state.workspacePath).ifBlank { "终端" },
                Modifier.weight(1f).padding(horizontal = 9.dp),
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (terminalReady) {
                IconButton(onClick = terminalManager::pasteClipboard) {
                    Icon(Icons.Outlined.ContentPaste, "粘贴", Modifier.size(20.dp))
                }
                IconButton(onClick = terminalManager::toggleKeyboard) {
                    Icon(Icons.Outlined.Keyboard, "显示或隐藏键盘", Modifier.size(22.dp))
                }
                TerminalActions(terminalManager)
            }
        }
        if (!state.capabilities.internalTermuxReady) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("开发环境尚未就绪", style = MaterialTheme.typography.titleMedium)
                Text(state.internalRuntimeInstallMessage ?: "首次启动需要解压内置开发环境",
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                if (!state.internalRuntimeInstalling) {
                    OutlinedButton(onClick = onInstallRuntime) { Text("安装开发环境") }
                }
            }
        } else if (!workspaceReady) {
            Text(state.workspaceError ?: "正在准备当前对话的工作区", Modifier.padding(16.dp))
        } else {
            key(state.currentConversationId, state.workspacePath) {
                ConsoleViewport(terminalManager, console,
                    Modifier.weight(1f).fillMaxWidth().background(console).padding(horizontal = 4.dp, vertical = 3.dp))
            }
            TerminalShortcutBar(terminalManager, scene)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConsoleViewport(manager: TerminalSessionManager, console: Color, modifier: Modifier) {
    val ime = WindowInsets.ime
    val source = WindowInsets.imeAnimationSource
    val target = WindowInsets.imeAnimationTarget
    val navigation = WindowInsets.navigationBars
    val viewRef = remember { arrayOfNulls<TerminalView>(1) }
    AndroidView(
        factory = { context ->
            TerminalView(context, null).also { view ->
                viewRef[0] = view
                view.setBackgroundColor(console.toArgb())
                manager.attach(view)
            }
        },
        onRelease = { view -> manager.detach(view); viewRef[0] = null },
        modifier = modifier.clipToBounds().layout { measurable, constraints ->
            val visible = constraints.maxHeight
            val buffer = consoleBufferHeight(visible, ime.getBottom(this), source.getBottom(this),
                target.getBottom(this), navigation.getBottom(this) + GlassDockChromeHeight.roundToPx(),
                navigation.getBottom(this))
            val child = measurable.measure(constraints.copy(minHeight = buffer, maxHeight = buffer))
            layout(child.width, visible) {
                val view = viewRef[0]
                val cursorBottom = if (view != null && view.topRow == 0) {
                    ((view.mEmulator?.cursorRow ?: -1) + 1) * (view.mRenderer?.fontLineSpacing ?: 0)
                } else 0
                child.place(0, -consolePan(visible, buffer, cursorBottom))
            }
        },
    )
}

@Composable
private fun TerminalActions(manager: TerminalSessionManager) {
    var expanded by remember { mutableStateOf(false) }
    var restart by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) { Icon(Icons.Outlined.MoreVert, "终端操作") }
        GlassDropdownMenu(expanded, { expanded = false }) {
            fun runAction(action: () -> Unit) { expanded = false; action() }
            DropdownMenuItem(text = { Text("中断 · Ctrl+C") }, onClick = { runAction { manager.sendControlShortcut(KeyEvent.KEYCODE_C) } })
            DropdownMenuItem(text = { Text("清屏 · Ctrl+L") }, onClick = { runAction { manager.sendControlShortcut(KeyEvent.KEYCODE_L) } })
            HorizontalDivider()
            DropdownMenuItem(text = { Text(if (manager.expandedKeys) "切换为单排快捷键" else "展开双排快捷键") },
                onClick = { runAction(manager::toggleKeyRows) })
            DropdownMenuItem(text = { Text(if (manager.followAppTheme) "使用深色终端" else "终端跟随应用主题") },
                onClick = { runAction(manager::toggleThemeMode) })
            DropdownMenuItem(text = { Text("增大字号") }, onClick = { runAction(manager::increaseFont) })
            DropdownMenuItem(text = { Text("减小字号") }, onClick = { runAction(manager::decreaseFont) })
            if (!manager.expandedKeys) navigationKeys.forEach { (label, key) ->
                DropdownMenuItem(text = { Text(label) }, onClick = { runAction { manager.sendShortcutKey(key) } })
            }
            HorizontalDivider()
            DropdownMenuItem(text = { Text("重启终端", color = MaterialTheme.colorScheme.error) }, onClick = { runAction { restart = true } })
        }
    }
    if (restart) GlassAlertDialog(
        onDismissRequest = { restart = false },
        title = { Text("重启当前终端？") },
        text = { Text("当前终端正在运行的命令会结束。") },
        confirmButton = { TextButton(onClick = { restart = false; manager.restart() }) { Text("重启") } },
        dismissButton = { TextButton(onClick = LocalGlassDismiss.current) { Text("取消") } },
    )
}

private val navigationKeys = listOf(
    "Home" to KeyEvent.KEYCODE_MOVE_HOME, "End" to KeyEvent.KEYCODE_MOVE_END,
    "PgUp" to KeyEvent.KEYCODE_PAGE_UP, "PgDn" to KeyEvent.KEYCODE_PAGE_DOWN,
)

@Composable
private fun TerminalShortcutBar(manager: TerminalSessionManager, scene: DockBackdrop?) {
    val expanded = manager.expandedKeys
    Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)
        .liquidGlass(radius = 20.dp, backdrop = scene).padding(horizontal = 4.dp)) {
        if (expanded) Row(Modifier.fillMaxWidth()) {
            Key("Esc", KeyEvent.KEYCODE_ESCAPE, manager)
            Key("/", KeyEvent.KEYCODE_SLASH, manager)
            Key("-", KeyEvent.KEYCODE_MINUS, manager)
            Key("Home", KeyEvent.KEYCODE_MOVE_HOME, manager)
            Key("↑", KeyEvent.KEYCODE_DPAD_UP, manager, repeat = true)
            Key("End", KeyEvent.KEYCODE_MOVE_END, manager)
            Key("PgUp", KeyEvent.KEYCODE_PAGE_UP, manager, repeat = true)
        }
        Row(Modifier.fillMaxWidth()) {
            if (!expanded) Key("Esc", KeyEvent.KEYCODE_ESCAPE, manager)
            Key("Tab", KeyEvent.KEYCODE_TAB, manager)
            TerminalKey("Ctrl", Modifier.weight(1f), active = manager.controlPressed, action = manager::toggleControl)
            TerminalKey("Alt", Modifier.weight(1f), active = manager.altPressed, action = manager::toggleAlt)
            Key("←", KeyEvent.KEYCODE_DPAD_LEFT, manager, repeat = true)
            Key("↓", KeyEvent.KEYCODE_DPAD_DOWN, manager, repeat = true)
            if (!expanded) Key("↑", KeyEvent.KEYCODE_DPAD_UP, manager, repeat = true)
            Key("→", KeyEvent.KEYCODE_DPAD_RIGHT, manager, repeat = true)
            if (expanded) Key("PgDn", KeyEvent.KEYCODE_PAGE_DOWN, manager, repeat = true)
        }
    }
}

@Composable
private fun RowScope.Key(label: String, key: Int, manager: TerminalSessionManager, repeat: Boolean = false) {
    TerminalKey(label, Modifier.weight(1f), repeat = repeat) { manager.sendShortcutKey(key) }
}

@Composable
private fun TerminalKey(label: String, modifier: Modifier, active: Boolean? = null, repeat: Boolean = false, action: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    val currentAction by rememberUpdatedState(action)
    var held by remember { mutableStateOf(false) }
    val press = {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        currentAction()
    }
    val input = if (!repeat) Modifier.clickable(role = Role.Button, onClick = press) else Modifier
        .semantics { role = Role.Button; onClick { press(); true } }
        .pointerInput(view, label) {
            detectTapGestures(onPress = {
                coroutineScope {
                    held = true
                    val repeater = launch {
                        delay(380)
                        while (true) { currentAction(); delay(68) }
                    }
                    try { press(); tryAwaitRelease() } finally { repeater.cancel(); held = false }
                }
            })
        }
    val arrow = label.length == 1 && label[0] in "←↓↑→"
    Box(modifier.heightIn(min = 42.dp).clip(RoundedCornerShape(8.dp))
        .background(when {
            active == true -> colors.primaryContainer
            held -> colors.surfaceContainerHighest
            else -> Color.Transparent
        }).then(input).semantics { if (active != null) this.selected = active },
        contentAlignment = Alignment.Center) {
        Text(label, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium,
            fontSize = if (arrow) 19.sp else 13.sp, maxLines = 1,
            color = if (active == true) colors.onPrimaryContainer else colors.onSurface)
    }
}
