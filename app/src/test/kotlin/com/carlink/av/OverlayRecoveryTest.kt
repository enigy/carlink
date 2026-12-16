package com.carlink.av

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Settings overlay's video recovery: a rebuild only for video that flowed before the overlay and didn't come back. */
class OverlayRecoveryTest {
    @Test
    fun staticScreenAndReplacedCountersDoNotTriggerRecovery() {
        assertFalse(OverlayRecovery.rebuild(10, 10, 0))
        assertFalse(OverlayRecovery.rebuild(10, 10, -1))
        assertFalse(OverlayRecovery.rebuild(10, 0, 4))
    }

    @Test
    fun `video flowing before the overlay that doesn't resume after it closes is rebuilt, as the watchdog was written for`() {
        assertTrue(OverlayRecovery.watches(framesAtClose = 1_840))
        assertTrue(OverlayRecovery.rebuild(framesAtClose = 1_840, framesNow = 1_840, newPictures = 2))
    }

    @Test
    fun `video that resumes after the close is left alone`() {
        assertFalse(OverlayRecovery.rebuild(framesAtClose = 1_840, framesNow = 1_843, newPictures = 2))
    }

    @Test
    fun `an epoch with no frame yet has no stale picture to recover, so no watch and no rebuild`() {
        // 29 Nov, 19:11:41: the overlay closed at CONNECTING, frames=0, and the decoder was rebuilt for nothing.
        assertFalse(OverlayRecovery.watches(framesAtClose = 0))
        assertFalse(OverlayRecovery.rebuild(framesAtClose = 0, framesNow = 0, newPictures = 2))
        assertFalse("a first frame after the close is the picture, not a recovery", OverlayRecovery.rebuild(framesAtClose = 0, framesNow = 2, newPictures = 2))
    }
}
