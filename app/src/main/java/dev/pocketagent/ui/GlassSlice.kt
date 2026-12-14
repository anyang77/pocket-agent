package dev.pocketagent.ui

import kotlin.math.ceil
import kotlin.math.floor

/** Resolve broad shapes, not individual glyphs. Bound memory on tablets and foldables. */
internal fun windowSampleSize(width: Int, height: Int, density: Float): Pair<Int, Int> {
    val step = maxOf(1f, 2.25f * density, maxOf(width, height) / 512f)
    return ceil(width / step).toInt().coerceAtLeast(1) to ceil(height / step).toInt().coerceAtLeast(1)
}

/** Viewport top relative to the bubble. Include partial pixels on both edges. */
internal fun visibleGlassSlice(viewportTop: Float, viewportHeight: Int, height: Float): IntRange? {
    if (viewportHeight <= 0 || height <= 0f || !viewportTop.isFinite()) return null
    val from = floor(viewportTop).toInt().coerceAtLeast(0)
    val end = ceil(minOf(viewportTop + viewportHeight, height)).toInt()
    return if (end > from) from until end else null
}
