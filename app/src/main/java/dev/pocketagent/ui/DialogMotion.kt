package dev.pocketagent.ui

/** Raw screen coordinates work across the activity, a popup and a dialog window. */
internal data class DialogPoint(val x: Float, val y: Float)

/** One short-lived tap per host. Never reuse a previous click for a restored dialog. */
internal class DialogTaps {
    private var last: DialogPoint? = null
    private var time = 0L

    fun record(x: Float, y: Float, uptime: Long) {
        last = DialogPoint(x, y)
        time = uptime
    }

    fun take(uptime: Long): DialogPoint? {
        val tap = last
        last = null
        return tap?.takeIf { uptime - time in 0L..600L }
    }
}

internal data class DialogFrame(val dx: Float, val dy: Float, val scale: Float, val opacity: Float)

internal data class LensTransform(val cx: Float, val cy: Float, val scale: Float)

internal fun DialogFrame.lensAt(center: DialogPoint) =
    LensTransform(center.x + dx, center.y + dy, scale)

internal fun dialogFrame(source: DialogPoint?, cx: Float, cy: Float, progress: Float): DialogFrame {
    val p = progress.coerceIn(0f, 1f)
    val remaining = 1f - p
    val initial = if (source == null) .91f else .12f
    // The card arrives just before its corners settle; close follows precisely the same path.
    val travel = remaining * remaining
    return DialogFrame(
        ((source?.x ?: cx) - cx) * travel,
        ((source?.y ?: cy) - cy) * travel,
        initial + (1f - initial) * p,
        (p * 2.4f).coerceAtMost(1f),
    )
}
