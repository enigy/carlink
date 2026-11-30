package com.carlink.ledger

import com.carlink.ledger.ConnectRecord.Kind
import com.carlink.ledger.ConnectRecord.UsbPrompt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean

/**
 * What the connect timer keeps beside the steps of a connect (29 Nov): a USB permission prompt asked for during it and how
 * it ended, and an app start's head unit uptime at the process start and why the process before it ended. Driven event by
 * event as CarlinkManager reports them, with made-up times, as in [ConnectTimerTest].
 */
class ConnectTimerPromptTest {
    private val committed = mutableListOf<ConnectRecord>()
    private val wall = 1_795_330_000_000L
    private val begun = AtomicBoolean(false)

    private fun timer(
        processStartMs: Long = 11_100L,
        lastExit: () -> LastExit? = { null },
    ) = ConnectTimer(
        processStartMs = processStartMs,
        commit = { committed += it },
        wallClock = { wall },
        processBegun = begun,
        lastExit = lastExit,
    ).also { it.appVisible(true, 0L) }

    /** The display off at 100 s and on at [onAt], all of it awake. */
    private fun ConnectTimer.offThenOn(onAt: Long) {
        displayOff(100_000L, 90_000L)
        displayOn(onAt, 90_000L + (onAt - 100_000L))
    }

    @Test
    fun `a USB prompt during the connect is kept with how it ended, from the origin`() {
        val t = timer()
        t.startBegan(15_000L)
        t.usbPromptAsked(17_000L)
        t.usbPromptEnded(UsbPrompt.ALLOWED, 20_600L)
        t.subscribed(21_000L)
        t.picture(24_000L, 24_000L)
        t.closing(25_000L)
        val r = committed.single()
        assertEquals("from the process start, an app start's origin", 5_900L, r.usbPromptMs)
        assertEquals(UsbPrompt.ALLOWED, r.usbPrompt)
        assertEquals(9_500L, r.usbPromptEndMs)
    }

    @Test
    fun `no answer in the wait, then a late OK and the retry it starts, is one connect with the late OK`() {
        val t = timer()
        t.offThenOn(onAt = 300_000L)
        t.wake(300_000L, adapterListed = true, nowMs = 300_000L)
        t.startBegan(300_010L)
        t.usbPromptAsked(302_000L)
        t.usbPromptEnded(UsbPrompt.NO_ANSWER, 332_000L)
        t.sessionDown(332_000L)
        t.usbPromptEnded(UsbPrompt.LATE_ALLOWED, 340_000L)
        t.startBegan(340_050L)
        t.subscribed(340_600L)
        t.picture(343_000L, 343_000L)
        t.closing(344_000L)
        val r = committed.single()
        assertEquals(2, r.starts)
        assertEquals(2_000L, r.usbPromptMs)
        assertEquals(UsbPrompt.LATE_ALLOWED, r.usbPrompt)
        assertEquals(40_000L, r.usbPromptEndMs)
    }

    @Test
    fun `a prompt still up when the connect ends has no end, and one with no connect in flight or after the picture is none's`() {
        val t = timer()
        t.usbPromptAsked(9_000L) // nothing in flight yet
        t.startBegan(15_000L)
        t.usbPromptAsked(16_000L)
        t.displayOff(18_000L, 18_000L)
        val r = committed.single()
        assertEquals(4_900L, r.usbPromptMs)
        assertNull(r.usbPrompt)
        assertNull(r.usbPromptEndMs)
        t.displayOn(30_000L, 30_000L)
        t.wake(30_000L, adapterListed = true, nowMs = 30_000L)
        t.startBegan(30_010L)
        t.subscribed(30_500L)
        t.picture(32_000L, 32_000L)
        t.usbPromptAsked(32_100L)
        t.closing(33_000L)
        assertNull("after the picture", committed[1].usbPromptMs)
    }

    @Test
    fun `an app start keeps the head unit's uptime at the process start and why the process before it ended`() {
        var asked = 0
        val t =
            timer(processStartMs = 412_300L) {
                asked++
                LastExit("low_memory", "remove task")
            }
        t.startBegan(415_000L)
        t.closing(416_000L)
        t.startBegan(420_000L) // a reconnect: neither
        t.closing(421_000L)
        assertEquals(listOf(Kind.APP_START, Kind.RECONNECT), committed.map { it.kind })
        assertEquals(412_300L, committed[0].processUptimeMs)
        assertEquals(LastExit("low_memory", "remove task"), committed[0].lastExit)
        assertNull(committed[1].processUptimeMs)
        assertNull(committed[1].lastExit)
        assertEquals("asked once, for the app start", 1, asked)
    }

    @Test
    fun `a wake that takes over an app start is a wake, with neither`() {
        // The process came up just after the display on, and its first start began before the wake's report of it.
        val t = timer(processStartMs = 300_200L) { LastExit("crash") }
        t.startBegan(300_500L)
        t.wake(displayOnMs = 300_000L, adapterListed = true, nowMs = 300_600L)
        t.closing(301_000L)
        val r = committed.single()
        assertEquals(Kind.WAKE_LISTED, r.kind)
        assertNull(r.processUptimeMs)
        assertNull(r.lastExit)
    }
}
