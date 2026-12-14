package dev.pocketagent.ui

import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.motionEventSpy
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider

private val LocalTaps = staticCompositionLocalOf<DialogTaps?> { null }
internal val LocalGlassDismiss = staticCompositionLocalOf<() -> Unit> { {} }

@Composable
internal fun DialogHost(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalTaps provides remember { DialogTaps() }) {
        Box(Modifier.fillMaxSize().observeDialogTap()) { content() }
    }
}

// Popup and Dialog windows receive their own events. Observe, never consume, the release.
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun Modifier.observeDialogTap(): Modifier {
    val taps = LocalTaps.current ?: return this
    return motionEventSpy { event ->
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            taps.record(event.rawX, event.rawY, event.eventTime)
        }
    }
}

/** The window is full screen so the effect can start *outside* the final card bounds. */
@Composable
internal fun GlassDialog(
    onDismissRequest: () -> Unit,
    maxWidth: Dp = 560.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val taps = LocalTaps.current
    val anchor = remember { taps?.take(SystemClock.uptimeMillis()) }
    var center by remember { mutableStateOf<DialogPoint?>(null) }
    val progress = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    val onClosed by rememberUpdatedState(onDismissRequest)
    val close: () -> Unit = remember { { closing = true } }
    LaunchedEffect(closing, center != null) {
        if (closing) {
            progress.animateTo(0f, tween(205, easing = CubicBezierEasing(.42f, 0f, .72f, 1f)))
            onClosed()
            // A busy editor may decline dismissal. Restore it rather than leaving a clear overlay.
            closing = false
        } else if (center != null) {
            progress.animateTo(1f, tween(350, easing = CubicBezierEasing(.2f, .86f, .24f, 1f)))
        }
    }
    val presenter = LocalView.current
    val lens = remember(presenter) {
        WindowLens(presenter) {
            center?.let { c -> dialogFrame(anchor, c.x, c.y, progress.value).lensAt(c) }
        }
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
    )) {
        val view = LocalView.current
        DisposableEffect(view) {
            val window = (view.parent as? DialogWindowProvider)?.window
            window?.setDimAmount(0f)
            window?.setWindowAnimations(0)
            onDispose { }
        }
        Box(Modifier.fillMaxSize().observeDialogTap(), contentAlignment = Alignment.Center) {
            Box(Modifier.matchParentSize().drawBehind {
                drawRect(Color(0xFF0A1126), alpha = .28f * progress.value)
            }.pointerInput(Unit) { detectTapGestures { close() } })
            Box(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp, vertical = 24.dp),
                contentAlignment = Alignment.Center) {
                // Measure outside the animated layer so its own translation never feeds back.
                Box(Modifier.widthIn(max = maxWidth).heightIn(max = 760.dp).fillMaxWidth()
                    .onGloballyPositioned {
                        val top = it.positionOnScreen()
                        if (top.isSpecified && top.x.isFinite() && top.y.isFinite()) {
                            center = DialogPoint(top.x + it.size.width / 2f, top.y + it.size.height / 2f)
                        }
                    }) {
                    Box(Modifier.fillMaxWidth().graphicsLayer {
                        val c = center ?: run { alpha = 0f; return@graphicsLayer }
                        val frame = dialogFrame(anchor, c.x, c.y, progress.value)
                        translationX = frame.dx
                        translationY = frame.dy
                        scaleX = frame.scale
                        scaleY = frame.scale
                        alpha = frame.opacity
                    }.floatingGlass(30.dp, lens)
                        .semantics { dismiss { close(); true } }
                        .pointerInput(closing) {
                            // Block the scrim behind empty card space, but not scrolling or selection.
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (closing) event.changes.forEach { it.consume() }
                                }
                            }
                        }) {
                        CompositionLocalProvider(
                            LocalGlassDismiss provides close,
                            LocalContentColor provides MaterialTheme.colorScheme.onSurface,
                        ) {
                            Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), content = content)
                        }
                    }
                }
            }
        }
    }
}
