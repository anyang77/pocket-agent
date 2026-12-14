package dev.pocketagent.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardMotionTest {
    @Test fun dockKeepsSystemGestureAreaSeparate() {
        assertEquals(0f, dockCoverage(0, 24, 94, 0, 0), 0f)
        assertEquals(0f, dockCoverage(24, 24, 94, 0, 324), 0f)
        assertEquals(.5f, dockCoverage(174, 24, 94, 0, 324), .001f)
        assertEquals(1f, dockCoverage(324, 24, 94, 0, 324), 0f)
        assertEquals(1f, dockCoverage(385, 0, 70, 385, 385), 0f)
        assertTrue(dockCoverage(0, 0, 0, 0, 0).isFinite())
    }

    @Test fun dockTracksReversedGestureWithoutLatching() {
        val movement = (0..310).map { dockCoverage(it, 10, 90, 0, 310) }
        assertEquals(movement.reversed(), (310 downTo 0).map { dockCoverage(it, 10, 90, 310, 0) })
        assertTrue(movement.zipWithNext().all { (a, b) -> (b - a) in 0f..0.004f })
    }

    @Test fun liftDoesNotDoubleCountNavigationOrLeaveBlankSpace() {
        val lift = (0..310).map { keyboardLift(it, 10, 90, dockCoverage(it, 10, 90, 0, 310)) }
        assertEquals(0, lift.first())
        assertEquals(110, lift[160])
        assertEquals(220, lift.last())
        assertTrue(lift.zipWithNext().all { (a, b) -> b - a in 0..1 })
    }

    @Test fun keyboardMotionDoesNotResizePtyForEveryRow() {
        for ((source, target) in listOf(0 to 300, 300 to 0, 240 to 300, 300 to 240)) {
            val heights = (minOf(source, target)..maxOf(source, target)).map { ime ->
                val lift = keyboardLift(ime, 0, 90, dockCoverage(ime, 0, 90, source, target))
                consoleBufferHeight(710 - lift, ime, source, target, 90)
            }
            assertEquals(2, heights.distinct().size)
            assertEquals(500, heights.last())
            assertEquals(heights.first(), heights[heights.lastIndex - 1])
        }
    }

    @Test fun noAnimationAndCancelledImeUseActualBounds() {
        assertEquals(410, consoleBufferHeight(410, 300, 300, 300, 90))
        assertEquals(620, consoleBufferHeight(620, 0, 160, 350, 90))
    }

    @Test fun panOnlyWhenPromptWouldBeObscured() {
        assertEquals(0, consolePan(420, 640, 80))
        assertEquals(12, consolePan(420, 640, 432))
        assertEquals(220, consolePan(420, 640, 668))
        assertEquals(0, consolePan(420, 420, 450))
    }
}
