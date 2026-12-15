package com.carlink.car

import android.content.Context
import android.content.pm.PackageManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * [DrivingState.parked] across drive monitors, as the screens' parked-only actions read it (the Fuel card's permission
 * request, Settings' fuel entries): never parked once the monitor that read parked has stopped, nor before a new one
 * reads parked, and an old monitor's late stop never speaks for a newer one. There is no car service here, so its
 * readings are played through [DriveStateMonitor.onReading].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32]) // the head unit's Android
class DriveStateMonitorTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val monitors = mutableListOf<DriveStateMonitor>()

    private val parked: Boolean get() = DrivingState.parked.value

    @Before
    fun automotive() = shadowOf(ctx.packageManager).setSystemFeature(PackageManager.FEATURE_AUTOMOTIVE, true)

    @After
    fun stopAll() = monitors.forEach { it.stop() }

    /** As CarlinkManager.initialize builds one. */
    private fun started() =
        DriveStateMonitor(ctx).also {
            monitors += it
            it.start()
        }

    private fun DriveStateMonitor.readsParked() = onReading(requiresDistractionOptimization = false)

    private fun DriveStateMonitor.readsMoving() = onReading(requiresDistractionOptimization = true)

    @Test
    fun `closed while parked and reopened while moving, it is not parked`() {
        val old = started()
        old.readsParked()
        assertTrue(parked)
        old.stop() // Carlink closed; the process lives on through the media service
        assertFalse("no monitor running: not known to be parked", parked)

        val new = started()
        assertFalse("no reading yet", parked)
        new.readsMoving()
        assertFalse(parked)
        assertFalse(new.parked)
    }

    @Test
    fun `the old monitor's stop after the new one's first reading of moving leaves it not parked`() {
        val old = started()
        old.readsParked()
        // A new CarlinkManager can start before the old one's release.
        val new = started()
        assertFalse("the new monitor has not read yet", parked)
        new.readsMoving()
        assertFalse(parked)
        old.stop()
        assertFalse(parked)
        new.readsParked()
        assertTrue(parked)
    }

    @Test
    fun `the old monitor's stop after the new one's first reading of parked leaves it parked`() {
        val old = started()
        old.readsParked()
        val new = started()
        new.readsParked()
        assertTrue(parked)
        old.stop()
        assertTrue("the new monitor still reads parked", parked)
        new.readsMoving()
        assertFalse(parked)
    }

    @Test
    fun `parking and driving off again, the monitor's own callback hearing only the changes`() {
        val m = started()
        val heard = mutableListOf<Boolean>()
        m.onParkedChanged = { heard += it }
        m.readsMoving()
        assertFalse(parked)
        m.readsParked()
        assertTrue(parked)
        assertTrue(m.parked)
        m.readsParked()
        m.readsMoving()
        assertFalse(parked)
        assertFalse(m.parked)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf(true, false), heard)
        m.stop()
        assertFalse(parked)
    }

    @Test
    fun `a first reading the car service could not give is not parked`() {
        val m = started()
        m.onReading(null)
        assertFalse(parked)
        assertFalse(m.parked)
    }
}
