package dev.pocketagent.ui

import kotlin.math.roundToInt

/** The keyboard replaces the dock over the entire journey, not just the first dock-height. */
internal fun dockCoverage(ime: Int, navigation: Int, height: Int, source: Int, target: Int): Float {
    val lower = minOf(source, target)
    val upper = maxOf(source, target)
    val range = if (ime > lower && ime < upper && lower <= navigation) upper else height
    return ((ime - navigation).coerceAtLeast(0) / (range - navigation).coerceAtLeast(1).toFloat()).coerceAtMost(1f)
}

/** Additional lift after the resting navigation slot has already been consumed. */
internal fun keyboardLift(ime: Int, navigation: Int, dock: Int, fraction: Float): Int =
    (ime - navigation - ((dock - navigation) * fraction).roundToInt()).coerceAtLeast(0)

/**
 * Keep the PTY at the larger endpoint throughout IME motion. Android otherwise resizes the
 * shell (and sends SIGWINCH) once for every row the keyboard traverses. A cancelled or
 * non-animated transition must immediately use the actual available height.
 */
internal fun consoleBufferHeight(available: Int, ime: Int, source: Int, target: Int, dock: Int, navigation: Int = 0): Int {
    val lower = minOf(source, target)
    val upper = maxOf(source, target)
    if (ime <= lower || ime >= upper) return available
    val fraction = dockCoverage(ime, navigation, dock, source, target)
    return available + (keyboardLift(ime, navigation, dock, fraction) - (lower - dock).coerceAtLeast(0)).coerceAtLeast(0)
}

/** Pan just enough to keep the prompt visible, without moving a prompt near the top. */
internal fun consolePan(visible: Int, buffer: Int, cursorBottom: Int): Int =
    (cursorBottom - visible).coerceIn(0, (buffer - visible).coerceAtLeast(0))
