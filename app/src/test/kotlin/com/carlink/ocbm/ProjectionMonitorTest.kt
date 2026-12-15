// Author: jrs04d (Carlink 4.05 contribution)
package com.carlink.ocbm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectionMonitorTest {
    @Test fun simultaneousSilenceAndRecovery() {
        val m = ProjectionMonitor()
        val lane = Any()
        assertNull(m.sample(0, lane, 5, 10, 3))
        assertNull(m.sample(1000, lane, 1000, 15, 3))
        assertEquals("AV quiet observed ageMs=1015", m.sample(2000, lane, 2000, 1015, 3))
        assertNull(m.sample(3000, lane, 3000, 2015, 3))
        assertEquals("AV quiet ended approxMs=3015", m.sample(4000, lane, 10, 20, 4))
        assertNull(m.sample(5000, Any(), 1000, 1000, 4))
    }

    @Test fun renderProgressAndReset() {
        val m = ProjectionMonitor()
        val lane = Any()
        assertNull(m.sample(0, lane, 1, -1, 1))
        assertTrue(m.sample(2000, lane, 5, -1, 1)!!.startsWith("render quiet"))
        assertTrue(m.sample(3000, lane, 5, -1, 2)!!.contains("ended"))
        assertNull(m.sample(5000, null, 5, -1, 2))
    }

    @Test fun ignoreStartupAndIdleBeforeFreshVideo() {
        val m = ProjectionMonitor()
        val lane = Any()
        assertNull(m.sample(0, lane, -1, -1, 0))
        assertNull(m.sample(13020, lane, 9, -1, 0))
        assertNull(m.sample(14022, lane, 10, -1, 59))
        assertNull(m.sample(18000, lane, 3988, -1, 59))
        assertNull(m.sample(20000, lane, 5, -1, 59))
        assertEquals("render quiet observed ageMs=2000", m.sample(22000, lane, 5, -1, 59))
        assertNull(m.sample(24000, Any(), 5, -1, 0))
    }

    @Test fun arrivalThresholdAndReset() {
        val gaps = com.carlink.av.ArrivalGaps(250)
        gaps.record(100)
        gaps.record(349)
        assertEquals(0L, gaps.count)
        gaps.record(599)
        assertEquals(1L, gaps.count)
        assertEquals(250L, gaps.lastMs)
        assertEquals(
            0L,
            com.carlink.av
                .ArrivalGaps(250)
                .count,
        )
    }
}
