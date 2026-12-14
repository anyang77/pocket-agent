package dev.pocketagent.ui

import org.junit.Assert.*
import org.junit.Test

class DialogMotionTest {
    @Test fun startsAtTapOutsideCardAndSettlesAtMeasuredCenter() {
        val p = DialogPoint(940f, 241f)
        val start = dialogFrame(p, 610f, 1350f, 0f)
        assertEquals(p.x, 610f + start.dx, .01f)
        assertEquals(p.y, 1350f + start.dy, .01f)
        assertEquals(0f, start.opacity, .01f)
        val end = dialogFrame(p, 610f, 1350f, 1f)
        assertEquals(0f, end.dx, .01f)
        assertEquals(0f, end.dy, .01f)
        assertEquals(1f, end.scale, .01f)
        assertEquals(1f, end.opacity, .01f)
    }

    @Test fun closingReturnsToOriginalTapEvenAfterKeyboardResizesCard() {
        val p = DialogPoint(125f, 2200f)
        val mid = dialogFrame(p, 600f, 900f, .5f)
        val end = dialogFrame(p, 600f, 900f, 0f)
        assertTrue(mid.dy in 1f..end.dy && mid.scale > end.scale)
        assertEquals(2200f, end.dy + 900f, .01f)
    }

    @Test fun lensTracksPhysicalScreenCoordinatesWhileCardMovesAndResizes() {
        val anchor = DialogPoint(930f, 170f)
        for (center in listOf(DialogPoint(540f, 1190f), DialogPoint(540f, 720f))) {
            fun pose(progress: Float) = dialogFrame(anchor, center.x, center.y, progress).lensAt(center)
            assertEquals(LensTransform(anchor.x, anchor.y, .12f), pose(0f))
            assertEquals(LensTransform(center.x, center.y, 1f), pose(1f))
            val mid = pose(.5f)
            assertEquals(center.x + (anchor.x - center.x) * .25f, mid.cx, .01f)
            assertEquals(center.y + (anchor.y - center.y) * .25f, mid.cy, .01f)
            assertEquals(.56f, mid.scale, .001f)
        }
    }

    @Test fun restoredDialogDoesNotUseStaleOrReplayedTap() {
        val taps = DialogTaps()
        taps.record(90f, 30f, 1000)
        assertEquals(DialogPoint(90f, 30f), taps.take(1100))
        assertNull(taps.take(1101))
        taps.record(30f, 40f, 1200)
        assertNull(taps.take(2100))
        val fallback = dialogFrame(null, 450f, 500f, .2f)
        assertEquals(0f, fallback.dx, 0f)
        assertEquals(0f, fallback.dy, 0f)
    }
}
