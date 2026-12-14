package dev.pocketagent.ui

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

/** Only record siblings below the glass. Never include the lens in its own input. */
internal class DockBackdrop(val page: GraphicsLayer, val wallpaper: Boolean, val underlay: DockBackdrop?) {
    var pageOrigin by mutableStateOf<Offset?>(null)
    var viewport by mutableStateOf(IntSize.Zero)
}

@Composable
internal fun rememberDockBackdrop(wallpaper: Boolean = false, underlay: DockBackdrop? = null): DockBackdrop? {
    if (Build.VERSION.SDK_INT < 33) return null
    val page = rememberGraphicsLayer()
    return remember(page, wallpaper, underlay) { DockBackdrop(page, wallpaper, underlay) }
}

internal fun Modifier.captureDockBackdrop(backdrop: DockBackdrop?): Modifier {
    if (backdrop == null) return this
    return onGloballyPositioned { backdrop.pageOrigin = it.positionInRoot() }
        .drawWithContent {
            if (drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                backdrop.page.record { this@drawWithContent.drawContent() }
                drawLayer(backdrop.page)
            } else drawContent()
        }
}

/** The touch point is in the local, unpadded coordinates of the glass, not the screen. */
@Composable
internal fun Modifier.refractDockBackdrop(
    backdrop: DockBackdrop?, corner: Dp, dark: Boolean, touch: () -> Offset, pressure: () -> Float,
): Modifier {
    if (Build.VERSION.SDK_INT < 33 || backdrop == null) return this
    val glass = rememberGraphicsLayer()
    var dockOrigin by remember { mutableStateOf<Offset?>(null) }
    // RuntimeShader compiles once per surface, never on scroll or keyboard resize.
    val optics = remember { LiquidOptics() }
    val placed = onGloballyPositioned { dockOrigin = it.positionInRoot() }
    if (backdrop.wallpaper) return placed.drawWithCache {
        val radius = minOf(corner.toPx(), size.minDimension / 2f)
        val pad = ceil(10.dp.toPx()).toInt()
        // A Markdown reply can be many screens tall. Allocate only the visible
        // strip, keeping the curvature and touch point in whole-bubble coordinates.
        var lastTop = -1
        var resting: androidx.compose.ui.graphics.RenderEffect? = null
        onDrawBehind {
            val page = backdrop.pageOrigin ?: return@onDrawBehind
            val origin = dockOrigin ?: return@onDrawBehind
            if (!drawContext.canvas.nativeCanvas.isHardwareAccelerated) return@onDrawBehind
            val offset = page - origin
            val slice = visibleGlassSlice(offset.y, backdrop.viewport.height, size.height) ?: return@onDrawBehind
            val top = slice.first
            if (top != lastTop) {
                optics.configure(size.width, size.height, pad.toFloat(), density, radius,
                    magnifier = false, clear = true, sliceTop = top.toFloat(), dark = dark)
                resting = optics.effect(Offset.Zero, 0f)
                lastTop = top
            }
            val force = pressure().coerceIn(0f, 1f)
            glass.renderEffect = if (force > .001f) optics.effect(touch(), force) else resting
            val bounds = IntSize(size.width.toInt() + 2 * pad, slice.last - top + 1 + 2 * pad)
            glass.record(size = bounds) {
                translate(offset.x + pad, offset.y + pad - top) { drawLayer(backdrop.page) }
            }
            translate(-pad.toFloat(), (top - pad).toFloat()) { drawLayer(glass) }
        }
    }
    return placed.drawWithCache {
        val pad = ceil(12.dp.toPx()).toInt()
        val sampleSize = IntSize(ceil(size.width).toInt() + pad * 2, ceil(size.height).toInt() + pad * 2)
        val radius = minOf(corner.toPx(), size.minDimension / 2f)
        val mask = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(radius))) }
        optics.configure(size.width, size.height, pad.toFloat(), density, radius, magnifier = false,
            clear = backdrop.underlay != null, scene = backdrop.underlay != null, dark = dark)
        val resting = optics.effect(Offset.Zero, 0f)
        glass.renderEffect = resting
        onDrawBehind {
            val pageOrigin = backdrop.pageOrigin
            val origin = dockOrigin
            if (pageOrigin != null && origin != null && drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                val force = pressure().coerceIn(0f, 1f)
                // RenderEffect snapshots uniforms. Only allocate a new snapshot during interaction.
                glass.renderEffect = if (force > .001f) optics.effect(touch(), force) else resting
                val offset = pageOrigin - origin + Offset(pad.toFloat(), pad.toFloat())
                val wall = backdrop.underlay
                val wallOrigin = wall?.pageOrigin
                glass.record(size = sampleSize) {
                    // Opaque underlay prevents the unfiltered glyphs from showing through.
                    if (wall != null && wallOrigin != null) {
                        translate(wallOrigin.x - origin.x + pad, wallOrigin.y - origin.y + pad) { drawLayer(wall.page) }
                    }
                    translate(offset.x, offset.y) { drawLayer(backdrop.page) }
                }
                clipPath(mask) { translate(-pad.toFloat(), -pad.toFloat()) { drawLayer(glass) } }
            }
        }
    }
}

@RequiresApi(33)
internal class LiquidOptics {
    private val shader = RuntimeShader(LIQUID_SHADER)
    private var blur: RenderEffect? = null

    fun configure(width: Float, height: Float, pad: Float, dp: Float, radius: Float, magnifier: Boolean,
                  clear: Boolean = false, sliceTop: Float = 0f, scene: Boolean = false, dark: Boolean = false) {
        shader.setFloatUniform("scene", if (scene) 1f else 0f)
        shader.setFloatUniform("night", if (dark) 1f else 0f)
        shader.setFloatUniform("center", width / 2f + pad, height / 2f + pad - sliceTop)
        shader.setFloatUniform("clearFace", if (clear) 1f else 0f)
        shader.setFloatUniform("halfSize", width / 2f, height / 2f)
        shader.setFloatUniform("density", dp)
        shader.setFloatUniform("radius", radius)
        shader.setFloatUniform("magnifier", if (magnifier) 1f else 0f)
        // The travelling lens samples the labels themselves. Never blur their glyphs.
        val soft = if (scene) 2.35f * dp else 3.4f * dp
        blur = if (magnifier || (clear && !scene)) null else RenderEffect.createBlurEffect(soft, soft, Shader.TileMode.CLAMP)
    }

    fun effect(point: Offset, pressure: Float): androidx.compose.ui.graphics.RenderEffect {
        shader.setFloatUniform("touch", point.x, point.y)
        shader.setFloatUniform("pressure", pressure)
        val lens = RenderEffect.createRuntimeShaderEffect(shader, "backdrop")
        return (blur?.let { RenderEffect.createChainEffect(lens, it) } ?: lens).asComposeRenderEffect()
    }
}

// SDF of the actual silhouette. The core and bevel meet with zero slope. Only the
// perimeter bends light; all channels stay registered, including under pressure.
private const val LIQUID_SHADER = """
uniform shader backdrop;
uniform float2 center;
uniform float2 halfSize;
uniform float density;
uniform float radius;
uniform float magnifier;
uniform float clearFace;
uniform float scene;
uniform float night;
uniform float2 touch;
uniform float pressure;

half4 main(float2 coord) {
    float2 p = coord - center;
    float2 q = abs(p) - halfSize + radius;
    float2 outside = max(q, float2(0.0));
    float len = length(outside);
    float depth = max(radius - len - min(max(q.x, q.y), 0.0), 0.0);
    float2 n = sign(p) * outside / max(len, 0.001);
    float2 delta = (p + halfSize - touch) / density;
    float push = pressure * exp(-dot(delta, delta) / 4300.0);
    float band = max(min(radius, (9.0 + 7.0 * clearFace - 3.0 * magnifier) * density), 0.01);
    float u = clamp(1.0 - depth / band, 0.0, 1.0);
    float curve = u * u * (1.7 - 0.7 * u);
    float2 sampleAt = coord - p * magnifier * 0.060 - delta * density * push * 0.20;
    float2 uv = sampleAt - n * band * curve * (1.13 - 0.69 * magnifier + 0.39 * clearFace + 0.53 * push);
    half4 base = backdrop.eval(uv);
    float3 rgb = float3(base.rgb);
    if (scene > 0.5) {
        // Only the curved lip resolves the scene. Suppress glyph contrast across the
        // reading area without putting a milky blur over the entire lens.
        float2 d = float2(3.6, 3.6) * density * (1.0 - curve);
        float3 broad = float3(backdrop.eval(uv + d).rgb + backdrop.eval(uv - d).rgb
            + backdrop.eval(uv + float2(d.x,-d.y)).rgb + backdrop.eval(uv + float2(-d.x,d.y)).rgb) * 0.25;
        float3 neutral = mix(float3(0.965,0.978,1.0),float3(0.085,0.103,0.145),night);
        float luma = dot(broad, float3(0.2126,0.7152,0.0722));
        float3 field = neutral + (broad - neutral) * 0.29 + (broad - float3(luma)) * 0.62;
        rgb = mix(field, rgb, 0.85 * curve);
    }
    if (u <= 0.0) return half4(clamp(rgb, float3(0.0), float3(base.a)), base.a);
    // Light travels around the silhouette with the finger. A shallow trough and
    // focused light on the opposite wall give the lens thickness on a pale page.
    float2 local = p / max(halfSize, float2(1.0));
    float angle = -2.18 + 0.55 * local.x - 0.32 * local.y + pressure * 0.68;
    float incidence = dot(n, float2(cos(angle), sin(angle)));
    float shine = pow(abs(incidence), 4.0);
    float z = depth / density;
    float rim = exp(-z * 1.14);
    float trough = exp(-abs(z - 2.8) * 0.65);
    float focus = exp(-abs(z - 5.2 - 1.7 * push) * 0.48);
    float light = rim * (0.27 + 0.72 * shine) + clearFace * focus * (0.08 + 0.26 * shine + 0.24 * push);
    float shade = curve * (0.11 - 0.07 * incidence) + clearFace * trough * (0.085 - 0.04 * incidence);
    rgb *= 1.0 - shade * (1.0 - 0.42 * night);
    rgb = mix(rgb, float3(base.a), clamp(light * (1.0 - 0.42 * night), 0.0, 1.0));
    return half4(clamp(rgb, float3(0.0), float3(base.a)), base.a);
}
"""
