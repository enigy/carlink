// Adapted from jrs04d's Carlink 4.05 contribution.
package com.carlink.ui.settings

import com.carlink.av.MusicRecovery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicRecoveryTest {
    @Test fun originalBufferRetainsOriginalCapacity() {
        val old = MusicRecovery(MusicBuffer.DEFAULT)
        assertEquals(16384, old.capacity(16384, 192000))
        assertFalse(old.observe(10000, 4, true, 150))
        assertEquals(4L, old.underruns)
        assertEquals(80, old.targetMs)
        for (mode in MusicBuffer.entries.filter { it != MusicBuffer.DEFAULT }) {
            val r = MusicRecovery(mode)
            assertTrue(r.capacity(16384, 192000) / 2 >= 192 * mode.milliseconds)
        }
    }

    @Test fun adaptiveIgnoresPausesAndRateLimitsRecovery() {
        val r = MusicRecovery(MusicBuffer.ADAPTIVE)
        assertFalse(r.observe(1000, 2, false, 300))
        assertFalse(r.observe(4000, 2, true, 2000))
        assertEquals(80, r.targetMs)
        assertTrue(r.observe(5000, 1, true, 120))
        assertFalse(r.observe(5050, 1, true, 120))
        assertEquals(100, r.targetMs)
        for (n in 1..10) r.observe(5000L + n * 6000L, 1, true, 120)
        assertEquals(160, r.targetMs)
        for (n in 1..10) r.observe(65000L + n * 60000L, 0, true, 20)
        assertEquals(40, r.targetMs)
    }
}
