// Adapted from jrs04d's Carlink 4.05 contribution.
package com.carlink.ui.settings

import com.carlink.av.MusicRecovery
import com.carlink.av.MusicStartup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicRecoveryTest {
    @Test fun queueOnlyForDefaultStartupOrLongResume() {
        for (mode in MusicBuffer.entries) {
            assertEquals(mode == MusicBuffer.DEFAULT, MusicStartup.shouldQueue(mode, true, false))
            assertEquals(mode == MusicBuffer.DEFAULT, MusicStartup.shouldQueue(mode, false, true))
            assertFalse(MusicStartup.shouldQueue(mode, false, false))
        }
    }

    @Test fun aacStartupStopsOnEnoughSamplesOrTimeout() {
        assertTrue(MusicStartup.waitForBurst(48000, 18, 419))
        assertFalse(MusicStartup.waitForBurst(48000, 19, 101))
        assertFalse(MusicStartup.waitForBurst(44100, 18, 101))
        assertFalse(MusicStartup.waitForBurst(48000, 0, 420))
    }

    @Test fun extraFillOnlyAppliesToFirstDefaultStart() {
        for (mode in MusicBuffer.entries) {
            val recovery = MusicRecovery(mode)
            val first = if (mode == MusicBuffer.DEFAULT) 150 else mode.milliseconds
            assertEquals(first, recovery.fillTargetMs)
            recovery.filled(107)
            assertEquals(mode.milliseconds, recovery.fillTargetMs)
            recovery.refill()
            recovery.filled(85)
            assertEquals(107, recovery.firstFillMs)
            assertEquals(85, recovery.appliedMs)
        }
    }

    @Test fun resumeBorrowsCapacityOnceWithoutChangingSteadyTarget() {
        for (mode in MusicBuffer.entries) {
            val recovery = MusicRecovery(mode)
            recovery.filled(128)
            val steady = mode.milliseconds
            recovery.refill(afterPause = true)
            assertEquals(if (mode == MusicBuffer.DEFAULT) 150 else steady, recovery.fillTargetMs)
            assertEquals(steady, recovery.targetMs)
            recovery.filled(128)
            assertEquals(steady, recovery.fillTargetMs)
            recovery.refill()
            assertEquals(steady, recovery.fillTargetMs)
            assertEquals(2L, recovery.refills)
        }
    }

    @Test fun underrunsFollowConfirmedPhoneStatusAcrossSeeks() {
        val recovery = MusicRecovery(MusicBuffer.DEFAULT)
        assertEquals("startup", recovery.classify(2))
        recovery.phoneStatus(0)
        assertEquals("paused", recovery.classify(1))
        recovery.phoneStatus(1)
        recovery.phoneStatus(3)
        assertEquals("playing", recovery.classify(4))
        recovery.phoneStatus(2)
        assertEquals("paused", recovery.classify(2))
        assertTrue(recovery.report.contains("startupUnderruns=2 pausedUnderruns=3 playingUnderruns=4"))
    }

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
