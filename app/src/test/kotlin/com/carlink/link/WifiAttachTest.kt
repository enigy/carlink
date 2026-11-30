package com.carlink.link

import com.carlink.link.WifiAttach.Action
import com.carlink.ocbm.HelloReplay
import com.carlink.ocbm.Ocbm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** M2 on Carlink's side: attaching over Wi-Fi to a session the adapter already runs, and looking for it while Wi-Fi mode lasts. */
class WifiAttachTest {
    @Test
    fun `a running session over Wi-Fi is attached to, with no wait for the phone`() {
        assertEquals(Action.ATTACH, WifiAttach.onDecided(live = true, mode = Ocbm.PM_WIRELESS_CP, overWifi = true))
        assertEquals(Action.WAIT_FOR_PHONE, WifiAttach.onDecided(live = true, mode = Ocbm.PM_NONE, overWifi = true))
        assertEquals(Action.WAIT_FOR_PHONE, WifiAttach.onDecided(live = false, mode = Ocbm.PM_WIRELESS_CP, overWifi = true))
        assertEquals(Action.WAIT_FOR_PHONE, WifiAttach.onDecided(live = true, mode = null, overWifi = true))
    }

    @Test
    fun `over USB nothing changes`() {
        assertEquals(Action.AS_BEFORE, WifiAttach.onDecided(live = true, mode = Ocbm.PM_WIRELESS_CP, overWifi = false))
        assertEquals(Action.AS_BEFORE, WifiAttach.onDecided(live = true, mode = Ocbm.PM_NONE, overWifi = false))
    }

    @Test
    fun `the box's live mode right after its replay decides at once that the session is the attach's`() {
        val replay = HelloReplay()
        replay.start()
        assertEquals(HelloReplay.Verdict.Hold, replay.onProjMode(Ocbm.PM_WIRELESS_CP, replay = true))
        val v = replay.onProjMode(Ocbm.PM_WIRELESS_CP, replay = false) as HelloReplay.Verdict.Decided
        assertEquals(Action.ATTACH, WifiAttach.onDecided(v.release.live, v.release.mode, overWifi = true))
    }

    @Test
    fun `Carlink keeps looking only while Wi-Fi mode is on, nothing is linked and nothing stopped it`() {
        assertTrue(WifiAttach.keepLooking(wifiActive = true, disconnected = true, stopped = false))
        assertFalse(WifiAttach.keepLooking(wifiActive = false, disconnected = true, stopped = false))
        assertFalse(WifiAttach.keepLooking(wifiActive = true, disconnected = false, stopped = false))
        assertFalse(WifiAttach.keepLooking(wifiActive = true, disconnected = true, stopped = true))
    }

    @Test
    fun `a USB detach ends a session outside Wi-Fi mode, and in Wi-Fi mode only one that rides USB`() {
        assertTrue(WifiAttach.detachEndsSession(wifiChosen = false, overUsb = false)) // a USB start before its client: as before
        assertTrue(WifiAttach.detachEndsSession(wifiChosen = false, overUsb = true))
        assertTrue("Wi-Fi mode, fallen back to the bridge", WifiAttach.detachEndsSession(wifiChosen = true, overUsb = true))
        assertFalse("Wi-Fi mode, linked over Wi-Fi or still searching", WifiAttach.detachEndsSession(wifiChosen = true, overUsb = false))
    }

    @Test
    fun `a start in Wi-Fi mode takes only Wi-Fi until Wi-Fi's fair chance is over, and USB users are as always`() {
        val wifi = WifiLinkSettings(link = AdapterLink.WIFI, ssid = "MyCar", keyStored = true)
        val routes = ConnectOrder.routes(wifi, bridgeInstalled = true)
        val chance = WifiChance(WifiChance.Trigger.APP_START, startedAtMs = 1_000L).also { it.searching(1_000L) }
        val shut = chance.verdict(30_000L, wifi.wifiActive, UsbGates()).usb
        assertEquals(listOf(ConnectOrder.Route.WIFI), routes.filter { it == ConnectOrder.Route.WIFI || shut })
        assertTrue(chance.verdict(61_000L, wifi.wifiActive, UsbGates()).usb)
        assertTrue("USB and USB direct users: as always", chance.verdict(1_000L, wifiActive = false, gates = UsbGates()).usb)
    }
}
