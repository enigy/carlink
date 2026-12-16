package com.carlink.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoColorTest {
    @Test
    fun neutralPreservesEveryGrayAndEndpoints() {
        assertTrue(VideoColor().neutral)
        for (code in 0..255) assertEquals(code, VideoColor().gray(code))
        assertEquals(0, graySteps.first())
        assertEquals(255, graySteps.last())
        assertTrue(graySteps.containsAll(listOf(16, 128, 235)))
    }

    @Test
    fun adjustmentsHaveCorrectDirectionAndClamp() {
        assertTrue(VideoColor(gamma = 120).gray(128) > 128)
        assertTrue(VideoColor(gamma = 80).gray(128) < 128)
        assertEquals(51, VideoColor(contrast = 60).gray(0))
        assertEquals(204, VideoColor(contrast = 60).gray(255))
        assertEquals(255, VideoColor(brightness = 20).gray(240))
        assertEquals(0, VideoColor(brightness = -20).gray(16))
        for (color in listOf(VideoColor(70, 140, -20), VideoColor(130, 60, 20))) {
            assertTrue(graySteps.map(color::gray).zipWithNext().all { (a, b) -> a <= b })
        }
    }

    @Test
    fun mediaAndDisplayRespectParkOrExplicitOptOut() {
        for (parked in listOf(true, false)) {
            assertEquals(parked, drivingLimitAllowsEdits(parked, limited = true))
            assertTrue(drivingLimitAllowsEdits(parked, limited = false))
        }
    }
}
