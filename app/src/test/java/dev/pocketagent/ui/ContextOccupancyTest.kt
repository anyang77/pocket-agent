package dev.pocketagent.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextOccupancyTest {
    @Test fun `live occupancy drives the ring and remaining space`() {
        val usage = contextOccupancy(40_000, 90_000, 128_000)
        assertEquals(0.3125f, usage.fraction!!, 0.0001f)
        assertEquals(31, usage.percent)
        assertEquals(88_000, usage.remaining)
        assertFalse(usage.nearLimit)
    }

    @Test fun `restored conversation can use last request input`() {
        assertEquals(25, contextOccupancy(0, 32_000, 128_000).percent)
    }

    @Test fun `missing usage leaves the ring empty without reporting zero percent`() {
        val usage = contextOccupancy(0, 0, 128_000)
        assertNull(usage.fraction)
        assertNull(usage.percent)
        assertNull(usage.remaining)
        assertFalse(usage.nearLimit)
    }

    @Test fun `warning starts at compaction and over budget stays at a full ring`() {
        assertFalse(contextOccupancy(95_999, null, 128_000).nearLimit)
        assertTrue(contextOccupancy(96_000, null, 128_000).nearLimit)
        val exhausted = contextOccupancy(130_000, null, 128_000)
        assertEquals(100, exhausted.percent)
        assertEquals(0, exhausted.remaining)
        assertEquals(1f, exhausted.fraction!!, 0f)
    }
}
