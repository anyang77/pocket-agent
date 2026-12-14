package dev.pocketagent.ui

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** One optical selection shared by the dock and segmented controls. The row remains
 * the only hit target and semantics tree. Render its glyphs exactly once on each side
 * of the moving boundary instead of superimposing a magnified duplicate. */
@Composable
internal fun Modifier.selectionLens(
    count: Int, dark: Boolean, position: () -> Float, lift: () -> Float, stretch: () -> Float,
    clear: Boolean = false,
): Modifier {
    val supported = Build.VERSION.SDK_INT >= 33
    val row = if (supported) rememberGraphicsLayer() else null
    val lens = if (supported) rememberGraphicsLayer() else null
    val optics = if (Build.VERSION.SDK_INT >= 33) remember { LiquidOptics() } else null
    return drawWithCache {
        val slot = size.width / count
        val w = (slot - 4.dp.toPx()).roundToInt().coerceAtLeast(1)
        val h = (size.height - 4.dp.toPx()).roundToInt().coerceAtLeast(1)
        val lensSize = IntSize(w, h)
        val pad = 4.dp.toPx().roundToInt()
        val sample = IntSize(w + pad * 2, h + pad * 2)
        val rtl = layoutDirection == LayoutDirection.Rtl
        if (Build.VERSION.SDK_INT >= 33 && optics != null && lens != null) {
            optics.configure(w.toFloat(), h.toFloat(), pad.toFloat(), density, minOf(w, h) / 2f, true)
            lens.renderEffect = optics.effect(Offset.Zero, 0f)
        }
        val mask = Path()
        val rim = Stroke(1.45.dp.toPx())
        val edge = Brush.linearGradient(
            listOf(Color.White.copy(alpha = if (dark) .58f else .96f), Color.Transparent,
                Color.White.copy(alpha = if (dark) .31f else .80f)),
            end = Offset(w * .70f, h.toFloat()),
        )
        val tint = if (dark) Color(0x465A74AC) else Color(0x426883D7)
        val light = Brush.verticalGradient(
            listOf(Color.White.copy(alpha = if (dark) .16f else .52f), Color.Transparent,
                Color.White.copy(alpha = if (dark) .06f else .28f)), endY = h.toFloat(),
        )
        onDrawWithContent {
            val amount = lift().coerceIn(0f, 1.1f)
            val motion = stretch().coerceIn(0f, .16f)
            val x = (position() + .5f) * slot
            val center = Offset(if (rtl) size.width - x else x, size.height * .5f)
            val width = w * (1f + .073f * amount + motion)
            val height = h * (1f + .085f * amount - .38f * motion)
            val origin = center - Offset(width / 2f, height / 2f)
            val bounds = Size(width, height)
            val corner = CornerRadius(bounds.minDimension / 2f)
            mask.reset()
            mask.addRoundRect(RoundRect(Rect(origin, bounds), corner))
            val accelerated = drawContext.canvas.nativeCanvas.isHardwareAccelerated
            if (accelerated && row != null && lens != null) {
                row.record { this@onDrawWithContent.drawContent() }
                clipPath(mask, ClipOp.Difference) { drawLayer(row) }
                // The sampled strip tracks the pointer in row space, even mid-spring.
                lens.record(size = sample) {
                    translate(pad - center.x + lensSize.width / 2f, pad - center.y + lensSize.height / 2f) {
                        drawLayer(row)
                    }
                }
            }
            clipPath(mask) {
                translate(origin.x, origin.y) {
                    if (!clear) {
                        drawRect(tint, size = bounds)
                        drawRect(light, size = bounds, alpha = .70f + .24f * amount)
                    } else {
                        // No fill: let the rail show through. Only the curved edge catches light.
                        drawRoundRect(Color.Black, size = bounds, cornerRadius = corner,
                            alpha = if (dark) .27f else .15f, style = Stroke(2.4.dp.toPx()))
                    }
                    drawRoundRect(edge, size = bounds, cornerRadius = corner, style = rim)
                }
                if (accelerated && lens != null) {
                    scale(width / w, height / h, center) {
                        translate(center.x - w / 2f - pad, center.y - h / 2f - pad) { drawLayer(lens) }
                    }
                }
            }
            if (!accelerated || lens == null) drawContent()
        }
    }
}
