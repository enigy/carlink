package com.carlink.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HudRoutingTest {
    @Test fun truckReplayRequiresANewGmCommandNotJustAttachment() {
        val state = HudRouting()
        state.verdict(true, 100)
        state.arm(200)
        assertFalse(state.verdict(true, 199))
        assertTrue("Skip a song" in state.describe(true, true))
        assertTrue(state.verdict(false, 300))
        assertTrue("raw key" in state.describe(true, true))
        assertTrue("reselect Carlink" in state.describe(false, true))
        assertFalse(state.verdict(true, 400))
        assertTrue("routed through GM" in state.describe(true, true))
        assertFalse("routed through GM" in state.describe(false, true))
    }

    @Test fun disconnectClearsVerificationAndIgnoresLateVerdicts() {
        val state = HudRouting()
        state.arm(1)
        state.reset(20)
        assertFalse(state.verdict(true, 10))
        assertFalse("routed through GM" in state.describe(true, true))
        assertTrue("unavailable" in state.describe(false, false))
        state.arm(30)
        assertTrue(state.verdict(true, 35))
        assertFalse(state.verdict(true, 40))
    }
}
