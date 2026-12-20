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

    @Test fun repeatedLowQueueRaisesOnlyNextAdaptiveFill() {
        for (mode in MusicBuffer.entries) {
            val r = MusicRecovery(mode)
            r.filled(125)
            repeat(20) { r.queue(it.toLong(), 10, true) }
            r.queue(300, 50, true)
            assertEquals(mode.milliseconds, r.targetMs)
            r.queue(650, 59, true)
            assertEquals(if (mode == MusicBuffer.ADAPTIVE) 140 else mode.milliseconds, r.targetMs)
            assertEquals(125, r.appliedMs)
            assertEquals(0L, r.refills)
        }
    }

    @Test fun lowReadingsExpireAndPausedPlaybackCannotRaiseTarget() {
        val r = MusicRecovery(MusicBuffer.ADAPTIVE)
        for (t in listOf(0L, 500L, 11000L)) r.queue(t, 20, true)
        r.phoneStatus(0)
        repeat(4) { r.queue(12000L + it * 500, 0, true) }
        assertFalse(r.observe(14500, 1, true, 100))
        assertEquals(120, r.targetMs)
    }

    @Test fun adaptiveRequiresThreeMinutesAndResetsAfterRefill() {
        val r = MusicRecovery(MusicBuffer.ADAPTIVE)
        r.observe(0, 0, true, 20)
        r.observe(179999, 0, true, 20)
        assertEquals(120, r.targetMs)
        r.observe(180000, 0, true, 20)
        assertEquals(100, r.targetMs)
        r.refill(true)
        r.observe(370000, 0, true, 20)
        assertEquals(100, r.targetMs)
    }

    @Test fun lowQueueRaiseDoesNotBlockRecoveryOrDoubleIncrease() {
        val r = MusicRecovery(MusicBuffer.ADAPTIVE)
        repeat(3) { r.queue(it * 300L, 25, true) }
        assertEquals(140, r.targetMs)
        assertTrue(r.observe(700, 1, true, 150))
        assertEquals(140, r.targetMs)
        assertEquals(76800, r.capacity(16384, 192000))
    }

    @Test fun adaptiveIgnoresPausesAndRateLimitsRecovery() {
        val r = MusicRecovery(MusicBuffer.ADAPTIVE)
        assertFalse(r.observe(1000, 2, false, 300))
        assertFalse(r.observe(4000, 2, true, 2000))
        assertEquals(120, r.targetMs)
        assertTrue(r.observe(5000, 1, true, 120))
        assertFalse(r.observe(5050, 1, true, 120))
        assertEquals(140, r.targetMs)
        for (n in 1..10) r.observe(5000L + n * 6000L, 1, true, 120)
        assertEquals(200, r.targetMs)
        for (n in 1..10) r.observe(65000L + n * 180000L, 0, true, 20)
        assertEquals(80, r.targetMs)
    }
}
