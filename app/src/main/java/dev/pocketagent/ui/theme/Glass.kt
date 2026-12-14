package dev.pocketagent.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.pocketagent.ui.DockBackdrop
import dev.pocketagent.ui.refractDockBackdrop
import dev.pocketagent.ui.refractWindow

/** Diffuse light at the edges; the middle of the reading column stays neutral. */
@Composable
internal fun glassBackdrop(wallpaper: DockBackdrop? = null): Modifier {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < .5f
    val position = if (wallpaper == null) Modifier else Modifier.onGloballyPositioned {
        wallpaper.pageOrigin = it.positionInRoot()
        wallpaper.viewport = it.size
    }
    return position.drawWithCache {
        val paintPage = wallpaperPainter(size, colors.background, dark, wallpaper != null, density)
        onDrawBehind {
            if (wallpaper != null && drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                wallpaper.page.record { paintPage() }
                drawLayer(wallpaper.page)
            } else paintPage()
        }
    }
}

/** Repaint the same light field across window boundaries without ever sampling UI text. */
internal fun wallpaperPainter(
    pageSize: androidx.compose.ui.geometry.Size, background: Color, dark: Boolean, arcs: Boolean, density: Float,
): DrawScope.() -> Unit {
    val span = pageSize.width.coerceIn(1f, 640f * density)
    fun glow(color: Color, x: Float, y: Float, radius: Float) = Brush.radialGradient(
        listOf(color, color.copy(alpha = 0f)), Offset(x, y), span * radius,
    )
    val sky = glow(Color(0xFF629EFF).copy(alpha = if (dark) .24f else .28f), pageSize.width * .08f, 0f, .84f)
    val iris = glow(Color(0xFF9975FA).copy(alpha = if (dark) .19f else .21f), pageSize.width, pageSize.height * .14f, .63f)
    val reflection = glow(Color(0xFF8496FC).copy(alpha = if (dark) .25f else .29f), pageSize.width * .16f, pageSize.height, .84f)
    val ice = glow(Color(0xFF65BCFF).copy(alpha = if (dark) .18f else .23f), pageSize.width, pageSize.height, .61f)
    // A soft fold of light gives even an empty toolbar something to refract.
    // Keep it at the ends of the viewport, away from the reading column.
    fun fold(x: Float, y: Float, radius: Float, tint: Color) = Brush.radialGradient(
        0f to Color.Transparent, .71f to Color.Transparent,
        .92f to tint.copy(alpha = if (dark) .23f else .21f),
        .964f to tint.copy(alpha = if (dark) .34f else .32f),
        .98f to Color.White.copy(alpha = if (dark) .09f else .48f),
        1f to Color.Transparent, center = Offset(x, y), radius = radius,
    )
    val north = fold(.17f * pageSize.width, -.55f * span, .74f * span, Color(0xFF629EFF))
    val south = fold(.90f * pageSize.width, pageSize.height + .49f * span, .78f * span, Color(0xFF967BFF))
    // Two off-axis arcs cross the reading area, so scrolling lenses bend a
    // real, stationary detail even halfway down an otherwise flat page.
    val left = fold(-.32f * span, pageSize.height * .38f, .71f * span, Color(0xFF84B6F0))
    val right = fold(pageSize.width + .29f * span, pageSize.height * .62f, .76f * span, Color(0xFF9889DA))
    return {
        drawRect(background, size = pageSize)
        drawRect(sky, size = pageSize); drawRect(iris, size = pageSize)
        drawRect(reflection, size = pageSize); drawRect(ice, size = pageSize)
        drawRect(north, size = pageSize); drawRect(south, size = pageSize)
        if (arcs) { drawRect(left, size = pageSize); drawRect(right, size = pageSize) }
    }
}

/** RenderNode elevation can leave an opaque rectangular cutout visible through a clear face.
 * The cast shadow must never paint a single pixel inside the rounded silhouette. */
internal fun Modifier.glassShadow(radius: Dp, elevation: Dp, dark: Boolean): Modifier {
    if (elevation <= 0.dp) return this
    return drawWithCache {
        val r = CornerRadius(radius.toPx().coerceAtMost(size.minDimension / 2f))
        val outline = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), r)) }
        val light = if (dark) Color.Black else Color(0xFF30426D)
        val shift = Offset(0f, elevation.toPx() * .48f)
        val strokes = List(6) { i ->
            val t = (i + 1) / 6f
            light.copy(alpha = (if (dark) .058f else .029f) * (1.12f - t)) to
                Stroke(width = elevation.toPx() * 3.6f * t)
        }
        onDrawBehind {
            clipPath(outline, clipOp = ClipOp.Difference) {
                for ((tint, stroke) in strokes) {
                    drawRoundRect(tint, shift, size, r, style = stroke)
                }
            }
        }
    }
}

/** The highlight is a continuous wash, not an inset stroke or a second panel. */
@Composable
internal fun Modifier.glassFace(
    focused: Boolean = false, dense: Boolean = false, radius: Dp = 22.dp,
    backdrop: DockBackdrop? = null,
    floating: Boolean = false, sheet: Boolean = false,
    windowLens: dev.pocketagent.ui.WindowLens? = null,
): Modifier {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < .5f
    val light = if (dark) Color(0xFF9BB9F9) else Color.White
    val focus = animateColorAsState(
        colors.primary.copy(alpha = if (focused) .44f else 0f), tween(160), label = "glass rim",
    )
    val clear = !dense && (backdrop?.wallpaper == true || backdrop?.underlay != null || windowLens != null)
    val face = if (dark) Color(0xFF1D2330) else Color.White
    val opacity = when {
        dense -> .90f
        clear -> if (dark) .14f else .11f
        floating -> if (dark) .28f else .23f
        backdrop != null -> if (dark) .35f else .26f
        else -> if (dark) .46f else .37f
    }
    // Read position only during drawing. Observe before child controls consume the event;
    // never claim taps, text selection, drags, or the sheet's dismiss gesture.
    val spot = remember { mutableStateOf(Offset.Zero) }
    var touching by remember { mutableStateOf(false) }
    val energy = animateFloatAsState(if (touching) 1f else 0f,
        if (touching) spring(.86f, 1100f) else tween(280), label = "glass reflection")
    return pointerInput(Unit) {
        awaitEachGesture {
            val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            spot.value = first.position
            touching = true
            try {
                while (true) {
                    val pointer = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == first.id }
                    if (pointer == null || !pointer.pressed) break
                    spot.value = pointer.position
                }
            } finally {
                touching = false
            }
        }
    }.then(
        when {
            windowLens != null && android.os.Build.VERSION.SDK_INT >= 33 -> Modifier.refractWindow(
                windowLens, radius, dark, { spot.value }, { energy.value },
            )
            backdrop == null && !dense -> Modifier.localGlassOptics(
                radius, dark, floating, sheet, { spot.value }, { energy.value },
            )
            else -> Modifier
        }
    ).refractDockBackdrop(backdrop, radius, dark, { spot.value }, { energy.value }).drawWithCache {
        val body = Brush.verticalGradient(
            0f to face.copy(alpha = opacity + .08f),
            .62f to face.copy(alpha = opacity - .06f),
            1f to face.copy(alpha = opacity + .02f),
        )
        val shine = Brush.radialGradient(
            listOf(light.copy(alpha = if (dark) .085f else .24f), light.copy(alpha = 0f)),
            Offset(size.width * .13f, -size.height * .1f), size.width.coerceAtLeast(1f) * .75f,
        )
        val rim = Brush.linearGradient(
            0f to Color.White.copy(alpha = if (dark) .64f else .96f),
            .33f to Color.Transparent, .67f to Color.Transparent,
            1f to Color.White.copy(alpha = if (dark) .37f else .90f),
            end = Offset(size.width * .72f, size.height.coerceAtMost(148.dp.toPx())),
        )
        val edge = Stroke((if (clear) 1.1.dp else 1.65.dp).toPx())
        val rounding = CornerRadius(radius.toPx().coerceAtMost(size.minDimension / 2f))
        val caustic = Brush.radialGradient(
            listOf(Color.White.copy(alpha = if (dark) .22f else .72f), Color.Transparent),
            center = Offset(size.width * .88f, size.height + 8.dp.toPx()),
            radius = 74.dp.toPx(),
        )
        val reach = 52.dp.toPx()
        val reflection = Brush.radialGradient(
            0f to Color.White.copy(alpha = if (dark) .09f else .22f),
            .58f to Color.White.copy(alpha = .04f), 1f to Color.Transparent,
            center = Offset.Zero, radius = reach,
        )
        onDrawBehind {
            drawRect(body)
            drawRect(shine, alpha = if (clear) .38f else 1f)
            drawRect(caustic, alpha = if (clear) .22f else 1f)
            if (backdrop != null || dense || clear) drawRoundRect(rim, cornerRadius = rounding, style = edge)
            if (focus.value.alpha > 0f) drawRoundRect(focus.value, cornerRadius = rounding, style = edge)
            val power = energy.value.coerceIn(0f, 1f)
            if (power > 0f) {
                val point = spot.value
                translate(point.x, point.y) { drawCircle(reflection, reach, Offset.Zero, alpha = power) }
            }
        }
    }
}

@Composable
internal fun Modifier.liquidGlass(
    radius: Dp = 22.dp,
    elevation: Dp = 3.dp,
    focused: Boolean = false,
    backdrop: DockBackdrop? = null,
): Modifier {
    val dark = MaterialTheme.colorScheme.background.luminance() < .5f
    return glassShadow(radius, elevation, dark).clip(RoundedCornerShape(radius))
        .glassFace(focused, dense = android.os.Build.VERSION.SDK_INT < 33, radius = radius, backdrop = backdrop)
}

@Composable
internal fun GlassPanel(
    modifier: Modifier = Modifier,
    radius: Dp = 22.dp,
    elevation: Dp = 3.dp,
    focused: Boolean = false,
    backdrop: DockBackdrop? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.liquidGlass(radius, elevation, focused, backdrop)) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) { content() }
    }
}
