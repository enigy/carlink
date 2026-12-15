package com.carlink.car

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** How [DrivingState.parked] combines the running monitors' readings: parked only while every one of them reads parked. */
class DrivingStateTest {
    private val a = Any()
    private val b = Any()

    private val parked: Boolean get() = DrivingState.parked.value

    @After
    fun stopAll() {
        DrivingState.monitorStopped(a)
        DrivingState.monitorStopped(b)
        DrivingState.setParked(false)
    }

    @Test
    fun `parked only while every running monitor reads parked`() {
        assertFalse("none running", parked)
        DrivingState.monitorStarted(a)
        assertFalse("a has not read yet", parked)
        DrivingState.monitorReading(a, true)
        assertTrue(parked)
        DrivingState.monitorStarted(b)
        assertFalse("b has not read yet", parked)
        DrivingState.monitorReading(b, true)
        assertTrue(parked)
        DrivingState.monitorReading(a, false)
        assertFalse("a reads moving", parked)
        DrivingState.monitorStopped(a)
        assertTrue("b, still running, reads parked", parked)
        DrivingState.monitorStopped(b)
        assertFalse("none running", parked)
    }

    @Test
    fun `a monitor that is not running does not count`() {
        DrivingState.monitorStarted(a)
        DrivingState.monitorStopped(a)
        DrivingState.monitorReading(a, true)
        assertFalse("a late reading after its stop", parked)
        DrivingState.monitorReading(b, true)
        assertFalse("a reading from one never started", parked)
    }

    @Test
    fun `the tests' stand-in parks it unless a running monitor has not read parked`() {
        DrivingState.setParked(true)
        assertTrue(parked)
        DrivingState.monitorStarted(a)
        assertFalse(parked)
        DrivingState.monitorStopped(a)
        assertTrue(parked)
        DrivingState.setParked(false)
        assertFalse(parked)
    }
}
