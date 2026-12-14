package dev.pocketagent.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GlassSliceTest {
    @Test fun dialogOnlyKeepsABoundedLowResolutionSample() {
        assertEquals(160 to 320, windowSampleSize(1080, 2160, 3f))
        assertEquals(512 to 256, windowSampleSize(4096, 2048, 1f))
        assertEquals(1 to 1, windowSampleSize(1, 1, 4f))
    }

    @Test fun shortMessageKeepsBothEdges() {
        assertEquals(0..129, visibleGlassSlice(-300f, 2000, 130f))
    }

    @Test fun longReplyIsBoundedToViewportAndIncludesFractionalPixels() {
        assertEquals(20000..22400, visibleGlassSlice(20000.25f, 2400, 75000f))
        assertEquals(74900..74999, visibleGlassSlice(74900f, 2400, 75000f))
        assertEquals(0..99, visibleGlassSlice(-2300f, 2400, 75000f))
    }

    @Test fun prefetchAndDetachedItemsDontAllocate() {
        assertNull(visibleGlassSlice(-2400f, 2400, 500f))
        assertNull(visibleGlassSlice(500f, 2400, 500f))
        assertNull(visibleGlassSlice(Float.NaN, 2400, 500f))
        assertNull(visibleGlassSlice(0f, 0, 500f))
    }
}
