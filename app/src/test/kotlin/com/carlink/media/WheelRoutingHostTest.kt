package com.carlink.media

import android.app.NotificationManager
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.carlink.car.DrivingState
import com.carlink.logging.LogTrail
import com.carlink.media.WheelRoutingWatch.HintResult
import com.carlink.ui.WheelRoutingHint
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * The [SWC] watch's head-unit side: the persisted flag, the HUD service's presence, the hint, the start-of-run line, and
 * the guard on every way into the watch.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class WheelRoutingHostTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val nm = ctx.getSystemService(NotificationManager::class.java)

    @After
    fun notParked() {
        DrivingState.setParked(false)
    }

    private fun host(
        context: Context? = ctx,
        parked: () -> Boolean = { false },
    ) = WheelRoutingHost({ context }, { emptyList() }, { true }, parked)

    private fun install(
        pkg: String,
        name: String?,
        code: Long,
    ) {
        shadowOf(ctx.packageManager).installPackage(
            PackageInfo().apply {
                packageName = pkg
                versionName = name
                longVersionCode = code
            },
        )
    }

    @Test
    fun `the flag that the HUD service routed a press here outlives the process`() {
        assertFalse(host().routedBefore())
        host().rememberRouted()
        assertTrue("a new host, as in the next process, reads it back", host().routedBefore())
    }

    @Test
    fun `the HUD service's presence comes from the package manager`() {
        assertFalse(host().hudServiceInstalled())
        install(WheelRoutingWatch.HUD_SERVICE, "9.9.9-test", 7)
        assertTrue(host().hudServiceInstalled())
    }

    @Test
    fun `the hint is the head unit's notification`() {
        val h = host()
        assertEquals(HintResult.POSTED, h.postHint())
        assertNotNull(shadowOf(nm).getNotification(WheelRoutingHint.NOTIFICATION_ID))
        h.cancelHint()
    }

    @Test
    fun `the hint pops up only when the live drive monitor says parked as it posts, whatever DrivingState says`() {
        var parked = false
        val h = host(parked = { parked })
        // DrivingState can still say parked after Carlink closed while parked and reopened while moving.
        DrivingState.setParked(true)
        assertEquals(HintResult.POSTED, h.postHint())
        assertEquals(WheelRoutingHint.QUIET_CHANNEL_ID, shadowOf(nm).getNotification(WheelRoutingHint.NOTIFICATION_ID)?.channelId)
        h.cancelHint()

        DrivingState.setParked(false)
        parked = true
        assertEquals(HintResult.POSTED, h.postHint())
        assertEquals(WheelRoutingHint.HEADS_UP_CHANNEL_ID, shadowOf(nm).getNotification(WheelRoutingHint.NOTIFICATION_ID)?.channelId)
        h.cancelHint()
    }

    @Test
    fun `a transport callback that says nothing counts no press and doesn't know the car is parked, so the hint is quiet`() {
        val bare =
            object : MediaSessionManager.MediaControlCallback {
                override fun onPlay() = Unit

                override fun onPause() = Unit

                override fun onStop() = Unit

                override fun onSkipToNext() = Unit

                override fun onSkipToPrevious() = Unit
            }
        assertFalse(bare.countsWheelPress())
        assertFalse(bare.knownParked())
    }

    @Test
    fun `with no session to read, nothing is read, posted or kept, and nothing throws`() {
        val h = host(null)
        assertFalse(h.hudServiceInstalled())
        assertFalse(h.routedBefore())
        assertEquals(HintResult.FAILED, h.postHint())
        h.rememberRouted()
        h.cancelHint()
        assertFalse("not written without a session", host().routedBefore())
    }

    @Test
    fun `the start-of-run line names each car media service's version, or its absence, and the boot count`() {
        install(WheelRoutingWatch.HUD_SERVICE, "9.9.9-test", 7)
        install("com.android.car.media", null, 3)
        Settings.Global.putInt(ctx.contentResolver, Settings.Global.BOOT_COUNT, 12)
        assertEquals(
            "car media services: com.gm.rhmi 9.9.9-test (7), com.gm.car.media.gmcarmediaservice not installed, " +
                "com.gm.gmaudio.server not installed, com.android.car.media unknown (3); boot count 12",
            CarMediaServices.line(ctx),
        )
    }

    @Test
    fun `no boot count reads unknown`() {
        assertTrue(CarMediaServices.line(ctx), CarMediaServices.line(ctx).endsWith("; boot count unknown"))
    }

    /** Lines in the app's own trail holding [text]: each test's own, by a number no other test logs. */
    private fun trail(text: String): List<String> = LogTrail.snapshot().lines().filter { text in it }

    @Test
    fun `the start-of-run line is logged at each call, one per CarPlay session, not once per process`() {
        Settings.Global.putInt(ctx.contentResolver, Settings.Global.BOOT_COUNT, 4242)
        CarMediaServices.log(ctx)
        CarMediaServices.log(ctx)
        assertEquals(2, trail("[SWC] car media services: ").count { it.endsWith("; boot count 4242") })
    }

    @Test
    fun `a start-of-run line that could not be read logs nothing and throws nothing, and the next call logs it`() {
        Settings.Global.putInt(ctx.contentResolver, Settings.Global.BOOT_COUNT, 4343)
        val broken =
            object : ContextWrapper(ctx) {
                override fun getPackageManager(): PackageManager = error("no package manager")
            }
        CarMediaServices.log(broken)
        assertEquals(0, trail("; boot count 4343").size)
        CarMediaServices.log(ctx)
        assertEquals(1, trail("; boot count 4343").size)
    }

    @Test
    fun `a hint whose post throws is a post that failed, its cause logged once, and the episode's line is still logged`() {
        install(WheelRoutingWatch.HUD_SERVICE, "9.9.9-test", 7)
        host().rememberRouted()
        val broken =
            object : ContextWrapper(ctx) {
                override fun getSystemService(name: String): Any? = if (name == Context.NOTIFICATION_SERVICE) error("notifications gone 4646") else super.getSystemService(name)
            }
        val warnings = mutableListOf<String>()
        val watched =
            object : WheelRoutingWatch.Host by host(broken) {
                override fun warn(line: String) {
                    warnings += line
                }
            }
        val watch = WheelRoutingWatch(SKIP_ECHO_MS, SystemClock::elapsedRealtime, WheelRoutingThread.scheduler, watched)
        repeat(WheelRoutingWatch.EPISODE_PRESSES) { watch.onKey(next = true) }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(SKIP_ECHO_MS))
        assertEquals(listOf("the car's HUD service stopped routing wheel presses (3 in a row); hint not shown (it could not be posted)"), warnings)
        // One post, one line for its cause, at WARN and tagged once; nothing reached the main looper's guard.
        val cause = trail("notifications gone 4646")
        assertEquals(cause.toString(), 1, cause.size)
        assertTrue(cause.single(), cause.single().endsWith(" W [SWC] hint post failed: IllegalStateException: notifications gone 4646"))
    }

    @Test
    fun `a window close that throws (here the hint's post) is logged, never thrown on the main looper`() {
        install(WheelRoutingWatch.HUD_SERVICE, "9.9.9-test", 7)
        host().rememberRouted()
        val throwing =
            object : WheelRoutingWatch.Host by host() {
                override fun postHint(): HintResult = error("binder gone 4444")
            }
        val watch = WheelRoutingWatch(SKIP_ECHO_MS, SystemClock::elapsedRealtime, WheelRoutingThread.scheduler, throwing)
        repeat(WheelRoutingWatch.EPISODE_PRESSES) { watch.onKey(next = true) }
        // Unguarded, the third close's throw would surface here, as it would end the process on the head unit.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(SKIP_ECHO_MS))
        assertEquals(1, trail("[SWC] watch failed: IllegalStateException: binder gone 4444").size)
    }

    @Test
    fun `whatever the watch throws on the main thread is logged there, not thrown into the press`() {
        WheelRoutingThread.onMain { error("watch threw 4545") }
        assertEquals(1, trail("[SWC] watch failed: IllegalStateException: watch threw 4545").size)
    }
}
