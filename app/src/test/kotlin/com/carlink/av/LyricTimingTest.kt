package com.carlink.av

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricTimingTest {
    @Test fun onlyRecentQueueDepthIsReported() {
        LyricTiming.sample(1000, 90)
        assertEquals("[LYRIC_SYNC] lineDeltaMs=75 phoneAgeMs=350 queueMs=90 queueAgeMs=50", LyricTiming.report(1050, 700, 75))
        assertEquals("[LYRIC_SYNC] lineDeltaMs=75 phoneAgeMs=500 queueMs=-1 queueAgeMs=-1", LyricTiming.report(1200, 700, 75))
        LyricTiming.sample(1200, null)
        assertNull(LyricTiming.report(1200, 0, 80))
        assertNull(LyricTiming.report(1200, 800, 5000))
    }
}
