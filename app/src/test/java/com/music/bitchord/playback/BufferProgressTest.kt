package com.music.bitchord.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BufferProgressTest {
    @Test fun stalledReadAndSlowLookup() {
        val buffer = BufferProgress(0, 0, 0)
        assertFalse(buffer.stalled(44_999, 0, 0, false, false))
        assertTrue(buffer.stalled(45_000, 0, 0, false, false))
        assertFalse(buffer.stalled(90_000, 0, 0, true, false))
        assertTrue(buffer.stalled(125_000, 0, 0, true, false))
    }

    @Test fun longSessionWithProgress() {
        val buffer = BufferProgress(0, 0, 0)
        for (tick in 1L..17280L) {
            assertFalse(buffer.stalled(tick * 5000L, 0, tick, false, false))
        }
    }

    @Test fun outageAndSeekRestartWindow() {
        val buffer = BufferProgress(0, 0, 0)
        assertFalse(buffer.stalled(120_000, 0, 0, false, true))
        assertFalse(buffer.stalled(150_000, 0, 0, false, false))
        assertFalse(buffer.stalled(160_000, 12_000, 0, false, false))
        assertTrue(buffer.stalled(205_000, 12_000, 0, false, false))
    }
}
