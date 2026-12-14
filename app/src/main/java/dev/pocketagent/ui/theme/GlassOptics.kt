package dev.pocketagent.ui.theme

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Dp

/** Local fallback for floating windows and lightweight optics for scrolling groups.
 * No blur layer or readback per row. */
@Composable
internal fun Modifier.localGlassOptics(
    corner: Dp, dark: Boolean, floating: Boolean, sheet: Boolean,
    point: () -> Offset, pressure: () -> Float,
): Modifier {
    if (Build.VERSION.SDK_INT < 33) return this
    val light = remember { GlassLight() }
    return drawWithCache {
        val radius = minOf(corner.toPx(), size.width / 2f, if (sheet) size.height else size.height / 2f)
        light.configure(size.width, size.height, density, radius, dark, floating, sheet)
        onDrawBehind {
            if (size.minDimension > 0f && drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                val power = pressure().coerceIn(0f, 1f)
                light.move(if (power > 0f) point() else Offset.Zero, power)
                drawRect(light.brush)
            }
        }
    }
}

@RequiresApi(33)
private class GlassLight {
    private val shader = RuntimeShader(GLASS_LIGHT)
    val brush = ShaderBrush(shader)
    private var last = Offset.Unspecified
    private var energy = -1f

    fun configure(w: Float, h: Float, dp: Float, radius: Float, dark: Boolean, floating: Boolean, sheet: Boolean) {
        // Extend the virtual bottom of a sheet past the window: only its top corners bend.
        shader.setFloatUniform("extent", w, if (sheet) h + radius else h)
        shader.setFloatUniform("scale", dp)
        shader.setFloatUniform("radius", radius)
        shader.setFloatUniform("night", if (dark) 1f else 0f)
        shader.setFloatUniform("floating", if (floating) 1f else 0f)
    }

    fun move(point: Offset, power: Float) {
        if (last == point && energy == power) return
        last = point
        energy = power
        shader.setFloatUniform("finger", point.x, point.y, power)
    }
}

private const val GLASS_LIGHT = """
uniform float2 extent;
uniform float scale;
uniform float radius;
uniform float night;
uniform float floating;
uniform float3 finger;

half4 main(float2 xy) {
    float2 p = xy - extent * 0.5;
    float2 q = abs(p) - extent * 0.5 + radius;
    float2 outside = max(q, float2(0.0));
    float len = length(outside);
    float depth = max(radius - len - min(max(q.x,q.y),0.0), 0.0) / scale;
    float2 normal = sign(p) * outside / max(0.001, len);
    float2 delta = (xy - finger.xy) / scale;
    float force = finger.z * exp(-dot(delta,delta) / 7500.0);
    float band = clamp(radius / scale, 1.0, 15.0);
    float curve = 1.0 - smoothstep(0.0, band, depth);
    float2 uv = (xy - normal * curve * band * scale * (1.25 + force) - delta * scale * force * 0.22)
        / max(float2(1.0), min(extent, float2(560.0, 330.0) * scale));
    float wave = uv.x + 0.40 * uv.y - 0.44;
    float fold = exp(-wave * wave * 37.0);
    float incidence = dot(normal, float2(-0.68, -0.7332));
    float glint = pow(abs(incidence), 5.0);
    float rim = exp(-depth * 1.45) * (0.24 + 0.67 * glint);
    float focus = exp(-abs(depth - 2.4) * 0.94) * (0.14 * glint + 0.46 * force);
    float3 sky = mix(float3(0.58,0.77,1.0), float3(0.76,0.67,1.0), smoothstep(0.0,1.0,uv.x));
    float3 tint = mix(float3(0.98,0.99,1.0), float3(0.10,0.12,0.16), night);
    // A clear centre for text, a denser lens along the silhouette. Keep the
    // underside luminous even on tall sheets and avoid bleaching dark surfaces.
    float light = (0.17 + 0.24 * fold + 0.34 * curve + 0.32 * force) / (1.0 + 1.9 * max(uv.y, 0.0));
    float3 rgb = mix(tint, sky, clamp(light,0.0,1.0) * (1.0 - night * 0.54));
    rgb *= 1.0 - curve * (0.23 - 0.10 * incidence);
    float caustic = exp(-abs(depth - 3.6) * 0.65) * max(-incidence, 0.0);
    rgb = mix(rgb, float3(1.0), clamp(rim + focus + 0.22 * caustic, 0.0, 1.0));
    float alpha = mix(0.24 + 0.58 * curve, 0.80 + 0.12 * curve, floating);
    alpha = clamp(max(alpha, rim + focus), 0.0, 1.0);
    return half4(rgb * alpha, alpha);
}
"""
