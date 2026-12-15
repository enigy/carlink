package com.carlink.ui

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.carlink.MainActivity
import com.carlink.car.DrivingState
import com.carlink.media.WheelRoutingWatch.HintResult
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The [SWC] song info hint as posted: its words, its channel (heads-up only when the caller says parked), its tap and its
 * removal.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class WheelRoutingHintTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val nm = ctx.getSystemService(NotificationManager::class.java)

    @After
    fun notParked() {
        DrivingState.setParked(false)
    }

    private fun posted(): Notification? = shadowOf(nm).getNotification(WheelRoutingHint.NOTIFICATION_ID)

    @Test
    fun `parked, it may pop up, with the hint's words, and a tap opens Carlink and clears it`() {
        assertEquals(HintResult.POSTED, WheelRoutingHint.post(ctx, parked = true))
        val n = posted()
        assertNotNull(n)
        n!!
        assertEquals(WheelRoutingHint.HEADS_UP_CHANNEL_ID, n.channelId)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, nm.getNotificationChannel(n.channelId).importance)
        assertEquals("Song info missing from the cluster/HUD", n.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals(
            "Pick Carlink in the car's audio sources. If the songs still don't show, park and hold the steering wheel's End Call button for about 20 seconds to restart the radio.",
            n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString(),
        )
        assertTrue("a tap clears it", n.flags and Notification.FLAG_AUTO_CANCEL != 0)
        assertFalse("it can be dismissed", n.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertNull("never a full-screen intent over CarPlay", n.fullScreenIntent)
        assertEquals(MainActivity::class.java.name, shadowOf(n.contentIntent).savedIntent.component?.className)
    }

    @Test
    fun `moving, or not known to be parked, it goes quietly into the list`() {
        assertEquals(HintResult.POSTED, WheelRoutingHint.post(ctx, parked = false))
        val n = posted()
        assertNotNull(n)
        assertEquals(WheelRoutingHint.QUIET_CHANNEL_ID, n!!.channelId)
        assertEquals(NotificationManager.IMPORTANCE_LOW, nm.getNotificationChannel(n.channelId).importance)
    }

    @Test
    fun `DrivingState still saying parked never makes it pop up, only the caller's parked does`() {
        // Carlink closed while parked and reopened while moving: DrivingState can still say parked then.
        DrivingState.setParked(true)
        assertEquals(HintResult.POSTED, WheelRoutingHint.post(ctx, parked = false))
        val n = posted()
        assertNotNull(n)
        assertEquals(WheelRoutingHint.QUIET_CHANNEL_ID, n!!.channelId)
        assertEquals(NotificationManager.IMPORTANCE_LOW, nm.getNotificationChannel(n.channelId).importance)
    }

    @Test
    fun `cancel takes it down`() {
        WheelRoutingHint.post(ctx, parked = false)
        WheelRoutingHint.cancel(ctx)
        assertNull(posted())
    }

    @Test
    fun `with Carlink's notifications off nothing shows, and that is said`() {
        shadowOf(nm).setNotificationsEnabled(false)
        assertEquals(HintResult.NOTIFICATIONS_OFF, WheelRoutingHint.post(ctx, parked = true))
        assertNull(posted())
    }

    @Test
    @Config(sdk = [33])
    fun `from Android 13 it waits for the notification permission`() {
        assertEquals(HintResult.NOTIFICATIONS_OFF, WheelRoutingHint.post(ctx, parked = false))
        assertNull(posted())
        shadowOf(ctx as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertEquals(HintResult.POSTED, WheelRoutingHint.post(ctx, parked = false))
        assertNotNull(posted())
    }
}
