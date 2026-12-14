package dev.pocketagent.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.window.DialogWindowProvider
import androidx.annotation.RequiresApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.pocketagent.ui.theme.wallpaperPainter
import kotlin.math.ceil

/** A RenderNode must not cross windows. Use a reduced, in-memory sample of the
 * presenting app window only. Never sample the new dialog, system UI or other apps. */
internal class WindowLens(val presenter: View, val transform: (() -> LensTransform?)?)

private tailrec fun Context.hostWindow(): Window? = when (this) {
    is Activity -> window
    is ContextWrapper -> baseContext.hostWindow()
    else -> null
}

@Composable
private fun rememberWindowSample(view: View): State<ImageBitmap?> {
    val sample = remember(view) { mutableStateOf<ImageBitmap?>(null) }
    DisposableEffect(view) {
        val root = view.rootView
        val window = (view.parent as? DialogWindowProvider)?.window ?: view.context.hostWindow()
        var active = true
        if (window != null && window.peekDecorView() === root && root.isAttachedToWindow &&
            window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0 &&
            root.width > 0 && root.height > 0) {
            val size = windowSampleSize(root.width, root.height, view.resources.displayMetrics.density)
            val target = Bitmap.createBitmap(size.first, size.second, Bitmap.Config.ARGB_8888)
            try {
                PixelCopy.request(window, target, { result ->
                    if (active && result == PixelCopy.SUCCESS) sample.value = target.asImageBitmap()
                    else target.recycle()
                }, Handler(Looper.getMainLooper()))
            } catch (_: IllegalArgumentException) {
                // The presenter's surface can disappear during rotation or dismissal.
                target.recycle()
            }
        }
        onDispose { active = false }
    }
    return sample
}

@RequiresApi(33)
@Composable
internal fun Modifier.refractWindow(
    lens: WindowLens, corner: Dp, dark: Boolean, point: () -> Offset, pressure: () -> Float,
): Modifier {
    val root = lens.presenter.rootView
    val sample = rememberWindowSample(lens.presenter)
    val background = MaterialTheme.colorScheme.background
    val glass = rememberGraphicsLayer()
    val optics = remember { LiquidOptics() }
    var menuOrigin by remember { mutableStateOf<Offset?>(null) }
    val placed = if (lens.transform != null) this else onGloballyPositioned {
        menuOrigin = it.positionOnScreen().takeIf { p -> p.x.isFinite() && p.y.isFinite() }
    }
    return placed.drawWithCache {
        val w = size.width
        val h = size.height
        val origin = IntArray(2).also(root::getLocationOnScreen)
        val pageSize = Size(root.width.coerceAtLeast(1).toFloat(), root.height.coerceAtLeast(1).toFloat())
        val paintPage = wallpaperPainter(pageSize, background, dark, true, density)
        val pad = ceil(10.dp.toPx()).toInt()
        val bounds = IntSize(ceil(w).toInt() + 2 * pad, ceil(h).toInt() + 2 * pad)
        optics.configure(w, h, pad.toFloat(), density, minOf(corner.toPx(), size.minDimension / 2f),
            magnifier = false, clear = true, scene = true, dark = dark)
        val resting = optics.effect(Offset.Zero, 0f)
        onDrawBehind {
            // Always cover the dimmed presenter, including the first frame before placement.
            drawRect(background)
            if (!drawContext.canvas.nativeCanvas.isHardwareAccelerated || w <= 0f || h <= 0f) return@onDrawBehind
            val frame = lens.transform?.invoke() ?: menuOrigin?.let {
                LensTransform(it.x + w / 2f, it.y + h / 2f, 1f)
            } ?: return@onDrawBehind
            val force = pressure().coerceIn(0f, 1f)
            glass.renderEffect = if (force > .001f) optics.effect(point(), force) else resting
            glass.record(size = bounds) {
                translate(pad + w / 2f, pad + h / 2f) {
                    scale(1f / frame.scale, Offset.Zero) {
                        translate(origin[0] - frame.cx, origin[1] - frame.cy) {
                            paintPage()
                            sample.value?.let {
                                drawImage(it, dstSize = IntSize(pageSize.width.toInt(), pageSize.height.toInt()),
                                    filterQuality = FilterQuality.Low, alpha = .82f)
                            }
                        }
                    }
                }
            }
            translate(-pad.toFloat(), -pad.toFloat()) { drawLayer(glass) }
        }
    }
}
