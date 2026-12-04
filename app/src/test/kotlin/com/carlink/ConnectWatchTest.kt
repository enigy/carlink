package com.carlink

import com.carlink.link.AdapterLink
import com.carlink.link.LinkMode
import com.carlink.link.WifiAttach
import com.carlink.link.WifiLinkSettings
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The emulator of 30 Nov (19:58-20:03): Carlink waited for the hotspot ("USB in 20 s"), the driver removed the Wi-Fi link,
 * and the wait ended with nothing scheduled for 4.5 minutes, the adapter on USB throughout. A change of the link now starts
 * an attempt under the new settings at once, and one safety net starts Carlink whenever it finds it idle with an adapter to
 * reach, without ever spinning. CarlinkManager is a fake that writes down what it is asked.
 */
class ConnectWatchTest {
    /** CarlinkManager as the watch sees it: what it was asked, in order, with the log's lines. */
    private class FakeHost(
        var up: Boolean = false,
    ) : ConnectWatch.Host {
        val did = mutableListOf<String>()
        var duringStart: () -> Unit = {}

        override fun sessionUp(): Boolean = up

        override suspend fun endWait() {
            did += "end the old wait"
        }

        override suspend fun start(reason: String) {
            duringStart()
            did += "start: $reason"
        }

        override fun log(line: String) {
            did += line
        }
    }

    /** 19:58:58 on the emulator: Wi-Fi chosen and set up on the hotspot link, the head unit on another network. */
    private val waiting = WifiLinkSettings(link = AdapterLink.WIFI, ssid = "example-hotspot", keyStored = true, mode = LinkMode.HOTSPOT)

    /** 19:58:59: Remove with no session (HERE_ONLY): nothing kept here, the road USB bridge again (WifiLinkStore.forget). */
    private val removed = WifiLinkSettings()

    /** Carlink idle with the adapter on USB: the display on, disconnected, nothing scheduled or holding it off. */
    private val idleOnUsb = ConnectWatch.Look(displayOn = true, disconnected = true, scheduled = null, held = null, adapterOnUsb = true, wifiActive = false)

    @Test
    fun `the link removed during the countdown starts an attempt under the new settings at once`() =
        runBlocking {
            val host = FakeHost()
            val watch = ConnectWatch(host)
            // The search between starts, which counted down, ends with the change (Wi-Fi no longer chosen and set up)...
            assertFalse(WifiAttach.keepLooking(removed.wifiActive, disconnected = true, stopped = false))
            // ...and in its place, at once: the old settings' wait ended, then a start under the new ones.
            watch.linkChanged(waiting, removed)
            assertEquals(
                listOf(
                    "[CONNECT] the Wi-Fi link was removed while Carlink isn't connected: a start under the new settings now",
                    "end the old wait",
                    "start: the Wi-Fi link was removed",
                ),
                host.did,
            )
        }

    @Test
    fun `then Wi-Fi chosen again starts again on its road, and a pick of the mode, which sends nothing, starts nothing`() =
        runBlocking {
            val host = FakeHost()
            val watch = ConnectWatch(host)
            val chosen = WifiLinkSettings(link = AdapterLink.WIFI)
            watch.linkChanged(removed, chosen)
            assertEquals("start: Adapter connection is now Wi-Fi", host.did.last())
            host.did.clear()
            watch.linkChanged(chosen, chosen.copy(pickedMode = LinkMode.HOTSPOT))
            assertTrue(host.did.toString(), host.did.isEmpty())
        }

    @Test
    fun `with a session up the change waits for the next connection, and nothing is ended or started`() =
        runBlocking {
            val host = FakeHost(up = true)
            ConnectWatch(host).linkChanged(WifiLinkSettings(link = AdapterLink.WIFI), waiting)
            assertEquals(
                listOf("[CONNECT] the Wi-Fi link was set up: the session stays on its road; the change applies from the next connection"),
                host.did,
            )
        }

    @Test
    fun `the start a change asks for counts as scheduled until it is over`() =
        runBlocking {
            val host = FakeHost()
            val watch = ConnectWatch(host)
            var seen = false
            host.duringStart = { seen = watch.relinking }
            assertFalse(watch.relinking)
            watch.linkChanged(waiting, removed)
            assertTrue("the safety net leaves it be meanwhile", seen)
            assertFalse(watch.relinking)
        }

    @Test
    fun `should a wait end with nothing after it, the safety net starts within two looks`() {
        val watch = ConnectWatch(FakeHost())
        // The countdown: the search between starts is scheduled, so nothing, however long it lasts.
        repeat(4) { assertNull(watch.look(idleOnUsb.copy(scheduled = "Wi-Fi's search between starts"))) }
        // It ended and nothing took its place, the adapter on USB: the first look waits, the second starts.
        assertNull(watch.look(idleOnUsb))
        assertEquals("the adapter is attached on USB", watch.look(idleOnUsb))
        // Wi-Fi chosen and set up with no adapter on USB is an adapter to reach too.
        assertNull(watch.look(idleOnUsb.copy(adapterOnUsb = false, wifiActive = true)))
        assertEquals("Wi-Fi is chosen and set up", watch.look(idleOnUsb.copy(adapterOnUsb = false, wifiActive = true)))
    }

    @Test
    fun `never with the display off, connected, a wait or a start scheduled, Carlink held off, or no adapter to reach`() {
        val busy =
            listOf(
                idleOnUsb.copy(displayOn = false),
                idleOnUsb.copy(disconnected = false),
                idleOnUsb.copy(scheduled = "a reconnect's backoff"),
                idleOnUsb.copy(scheduled = "a start or stop under way"),
                idleOnUsb.copy(held = "disconnected on purpose (Disconnect adapter, Close app, or the display off)"),
                idleOnUsb.copy(held = "the adapter is handed to another app"),
                idleOnUsb.copy(adapterOnUsb = false, wifiActive = false),
            )
        for (l in busy) {
            val watch = ConnectWatch(FakeHost())
            repeat(5) { assertNull(l.toString(), watch.look(l)) }
            assertNull(l.toString(), ConnectWatch.idle(l))
        }
    }

    // ---- the reconnect chain's give-up (the review of 2 Dec: 3.31's give-up stood until a trigger, the net restarted it) ----

    @Test
    fun `once the chain gave up, an adapter on USB starts nothing however long, until a trigger starts Carlink, as in 3_31`() {
        val watch = ConnectWatch(FakeHost())
        watch.chainGaveUp()
        // An owner who never set up Wi-Fi, the adapter attached and not answering: the advice stands while the display is on.
        repeat(40) { assertNull("ten minutes of looks", watch.look(idleOnUsb)) }
        assertNull(ConnectWatch.idle(idleOnUsb, chainGaveUp = true))
        // A trigger started Carlink (the adapter attaching, the display on, Reset connection, a change of road or link)...
        watch.started()
        // ...and that start ended with nothing scheduled: the net covers it again, within two looks.
        assertNull(watch.look(idleOnUsb))
        assertEquals("the adapter is attached on USB", watch.look(idleOnUsb))
    }

    @Test
    fun `once the chain gave up, Wi-Fi chosen and set up still tries again`() {
        val watch = ConnectWatch(FakeHost())
        watch.chainGaveUp()
        val wifi = idleOnUsb.copy(adapterOnUsb = false, wifiActive = true)
        assertNull(watch.look(wifi))
        assertEquals("Wi-Fi is chosen and set up", watch.look(wifi))
        // The adapter on USB as well changes nothing: Wi-Fi's fair chance runs first in any start.
        assertNull(watch.look(wifi.copy(adapterOnUsb = true)))
        assertEquals("the adapter is attached on USB", watch.look(wifi.copy(adapterOnUsb = true)))
    }

    @Test
    fun `a give-up holds back neither the 30 Nov cure nor any other change of the link`() =
        runBlocking {
            val host = FakeHost()
            val watch = ConnectWatch(host)
            watch.chainGaveUp()
            watch.linkChanged(waiting, removed)
            assertEquals(listOf("end the old wait", "start: the Wi-Fi link was removed"), host.did.takeLast(2))
            watch.linkChanged(removed, WifiLinkSettings(link = AdapterLink.USB_DIRECT))
            assertTrue(host.did.toString(), host.did.last().startsWith("start: "))
        }

    @Test
    fun `it can't spin - one start per two looks at most, and any look that finds otherwise starts the count over`() {
        val watch = ConnectWatch(FakeHost())
        // An adapter that never connects, each start ending with nothing scheduled again: every second look, no more.
        val starts = (1..10).map { watch.look(idleOnUsb) }
        assertEquals(listOf(null, "the adapter is attached on USB").let { pair -> List(5) { pair }.flatten() }, starts)
        // A moment with something scheduled between two idle looks: two more idle looks before the next start.
        assertNull(watch.look(idleOnUsb))
        assertNull(watch.look(idleOnUsb.copy(scheduled = "a reconnect's backoff")))
        assertNull(watch.look(idleOnUsb))
        assertEquals("the adapter is attached on USB", watch.look(idleOnUsb))
        assertEquals(15_000L, ConnectWatch.PERIOD_MS)
        assertEquals(2, ConnectWatch.IDLE_LOOKS)
    }
}
