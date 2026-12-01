package com.carlink.link

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The head unit's Wi-Fi as the link sees it (the owner's 30 Nov drive, whose log never said the head unit was on no network):
 * a line each time it joins or leaves one or it turns out to be the link's or not, the clock told of each change, and the
 * search's wait for a network.
 */
@RunWith(RobolectricTestRunner::class)
class HeadUnitWifiWatchTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val lines = ArrayList<String>()
    private val changes = ArrayList<Boolean>()
    private var settings = WifiLinkSettings(link = AdapterLink.WIFI, ssid = HOTSPOT, keyStored = true, mode = LinkMode.HOTSPOT)
    private var ssid: String? = null

    private val watch = HeadUnitWifiWatch({ cm }, { settings }, { ssid }, { lines.add(it) }) { changes.add(it) }

    @Before
    fun noNetworks() {
        // Robolectric's head unit starts on networks of its own: this one starts on none.
        shadowOf(cm).clearAllNetworks()
    }

    private fun started(): ConnectivityManager.NetworkCallback {
        val before = shadowOf(cm).networkCallbacks.toSet()
        watch.start()
        return (shadowOf(cm).networkCallbacks - before).single()
    }

    private fun validated(): NetworkCapabilities =
        ShadowNetworkCapabilities.newInstance().also {
            shadowOf(it).addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            shadowOf(it).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }

    @Test
    fun `a line as the head unit joins and leaves a network, none for the same again, and the clock told of each change`() {
        val cb = started()
        assertEquals(listOf("[WIFI] the head unit is on no Wi-Fi network"), lines)
        val net = ShadowNetwork.newInstance(41)
        cb.onAvailable(net)
        cb.onAvailable(net)
        cb.onCapabilitiesChanged(net, validated()) // a hotspot with internet: no news for the hotspot link
        assertEquals("[WIFI] the head unit is on a Wi-Fi network, maybe the link's (its name can't be read here)", lines.last())
        cb.onLost(net)
        assertEquals("[WIFI] the head unit is on no Wi-Fi network", lines.last())
        assertEquals(3, lines.size)
        assertEquals(listOf(false, true, false), changes)
        watch.stop()
        assertEquals(0, shadowOf(cm).networkCallbacks.count { it === cb })
    }

    @Test
    fun `on the AP link a network with internet is not the adapter's own, and the clock doesn't run on it`() {
        settings = WifiLinkSettings(link = AdapterLink.WIFI, keyStored = true, mode = LinkMode.AP, apName = AP_NAME)
        val cb = started()
        val net = ShadowNetwork.newInstance(42)
        cb.onAvailable(net)
        assertTrue(watch.counts())
        cb.onCapabilitiesChanged(net, validated())
        assertEquals("[WIFI] the head unit is on a Wi-Fi network, not the link's", lines.last())
        assertFalse(watch.counts())
        assertEquals(LinkNetwork.Is.ANOTHER, watch.links())
        assertEquals(listOf(false, true, false), changes)
    }

    @Test
    fun `a readable name makes it the link's, and a set-up that changes the name is looked at again`() {
        ssid = HOTSPOT
        val cb = started()
        cb.onAvailable(ShadowNetwork.newInstance(43))
        assertEquals("[WIFI] the head unit is on a Wi-Fi network, the link's (the hotspot)", lines.last())
        settings = settings.copy(ssid = "Another Test Hotspot")
        watch.refresh()
        assertEquals("[WIFI] the head unit is on a Wi-Fi network, not the link's", lines.last())
        assertFalse(lines.any { it.contains(HOTSPOT) })
    }

    @Test
    fun `off the link's network on none or another, not on it nor when its name can't be read, and nothing said while stopped`() {
        assertFalse("not watching: nothing known", watch.offLink)
        val cb = started()
        assertTrue("on no Wi-Fi network", watch.offLink)
        val net = ShadowNetwork.newInstance(45)
        cb.onAvailable(net)
        assertFalse("its name can't be read: not said", watch.offLink)
        ssid = "Another Test Network"
        watch.refresh()
        assertTrue("another network", watch.offLink)
        ssid = HOTSPOT
        watch.refresh()
        assertFalse("the hotspot", watch.offLink)
        watch.stop()
        assertFalse(watch.offLink)
    }

    @Test
    fun `the search's wait ends as a network comes, and runs its time out without one`() {
        val cb = started()
        assertFalse(watch.await(10L))
        val waited = CountDownLatch(1)
        var got = false
        Thread {
            got = watch.await(5_000L)
            waited.countDown()
        }.start()
        Thread.sleep(50L)
        cb.onAvailable(ShadowNetwork.newInstance(44))
        assertTrue(waited.await(2, TimeUnit.SECONDS))
        assertTrue(got)
        assertTrue(watch.await(0L))
    }

    @Test
    fun `stopped, it says nothing and waits out the time`() {
        started()
        watch.stop()
        val said = lines.size
        watch.refresh()
        assertEquals(said, lines.size)
        assertFalse(watch.onWifi)
    }

    private companion object {
        const val HOTSPOT = "Test Hotspot 0000"
        const val AP_NAME = "CarLink-0000"
    }
}
