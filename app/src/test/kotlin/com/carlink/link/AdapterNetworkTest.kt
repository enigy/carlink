package com.carlink.link

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.net.InetAddress

/**
 * The AP link's network (ADDENDUM 24 items 3 and 8): the adapter found at the gateway Android reports, and the network
 * asked of Android explicitly, internet not required, held once and let go.
 */
@RunWith(RobolectricTestRunner::class)
class AdapterNetworkTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val lines = ArrayList<String>()

    private fun ip(s: String): InetAddress = InetAddress.getByName(s)

    @Test
    fun `the DHCP server comes first, then a default route's gateway that differs`() {
        assertEquals(listOf("192.0.2.1"), WifiGateway.addresses(ip("192.0.2.1"), listOf(ip("192.0.2.1"))))
        assertEquals(listOf("192.0.2.1", "192.0.2.254"), WifiGateway.addresses(ip("192.0.2.1"), listOf(ip("192.0.2.254"))))
        assertEquals("no DHCP server known: the gateway alone", listOf("192.0.2.254"), WifiGateway.addresses(null, listOf(ip("192.0.2.254"))))
        assertEquals(emptyList<String>(), WifiGateway.addresses(null, emptyList()))
    }

    @Test
    fun `only an IPv4 unicast address a connect can reach is tried`() {
        for (no in listOf("0.0.0.0", "127.0.0.1", "169.254.1.1", "224.0.0.251", "255.255.255.255", "2001:db8::1")) {
            assertFalse(no, WifiGateway.usable(ip(no)))
        }
        assertTrue(WifiGateway.usable(ip("192.0.2.1")))
        assertEquals(listOf("198.51.100.1"), WifiGateway.addresses(ip("0.0.0.0"), listOf(ip("2001:db8::1"), ip("198.51.100.1"))))
    }

    @Test
    fun `the request is any Wi-Fi network, internet not required`() {
        val r = AdapterNetworkRequest.request()
        assertTrue(r.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))
        assertFalse(r.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
        assertFalse("never asks for a validated network", r.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
    }

    @Test
    fun `held once however often it is asked, and let go`() {
        val hold = AdapterNetworkRequest({ cm }) { lines.add(it) }
        val before = shadowOf(cm).networkCallbacks.size
        hold.hold()
        hold.hold()
        assertTrue(hold.held)
        assertEquals(before + 1, shadowOf(cm).networkCallbacks.size)
        hold.release()
        assertFalse(hold.held)
        assertEquals(before, shadowOf(cm).networkCallbacks.size)
        hold.release()
        assertEquals("one line each way, none for the repeats", 2, lines.size)
    }

    /** A request held for [settings] with [ssid] readable or not, its delayed checks kept to run by hand. */
    private class Held(
        cm: ConnectivityManager,
        settings: WifiLinkSettings,
        ssid: String?,
    ) {
        val lines = ArrayList<String>()
        val later = ArrayList<Pair<Long, () -> Unit>>()
        val request = AdapterNetworkRequest({ cm }, { settings }, { ssid }, { ms, run -> later.add(ms to run) }) { lines.add(it) }
        val callback: ConnectivityManager.NetworkCallback

        init {
            val before = shadowOf(cm).networkCallbacks.toSet()
            request.hold()
            callback = (shadowOf(cm).networkCallbacks - before).single()
        }
    }

    private val ap = WifiLinkSettings(link = AdapterLink.WIFI, keyStored = true, mode = LinkMode.AP, apName = "CarLink-0000")

    private fun validated(): NetworkCapabilities =
        ShadowNetworkCapabilities.newInstance().also {
            shadowOf(it).addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            shadowOf(it).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }

    @Test
    fun `what Android hands the request is said to be the adapter's own only when its name says so`() {
        val own = Held(cm, ap, "CarLink-0000")
        own.callback.onAvailable(ShadowNetwork.newInstance(51))
        assertEquals("[WIFI] Android has a Wi-Fi network for Carlink's request: the adapter's own (its name matches)", own.lines.last())
        own.request.release()
        // 30 Nov 09:35: Android handed the request the hotspot, and the log took it for the adapter's.
        val other = Held(cm, ap, "Test Hotspot 0000")
        other.callback.onAvailable(ShadowNetwork.newInstance(52))
        assertEquals(
            "[WIFI] Android has a Wi-Fi network for Carlink's request: not the adapter's own (another name); Carlink doesn't look for the adapter there",
            other.lines.last(),
        )
        other.request.release()
        val unread = Held(cm, ap, null)
        unread.callback.onAvailable(ShadowNetwork.newInstance(53))
        assertEquals(
            "[WIFI] Android has a Wi-Fi network for Carlink's request: whether it is the adapter's own can't be told yet (its name can't be read here)",
            unread.lines.last(),
        )
        assertFalse((own.lines + other.lines + unread.lines).any { it.contains("CarLink-0000") || it.contains("Test Hotspot") })
    }

    @Test
    fun `no internet is said only after Android had time to validate, and internet said once it did`() {
        val h = Held(cm, ap, null)
        val net = ShadowNetwork.newInstance(54)
        h.callback.onAvailable(net)
        h.callback.onCapabilitiesChanged(net, ShadowNetworkCapabilities.newInstance())
        assertFalse("nothing said of its internet yet", h.lines.any { it.contains("internet") && !it.contains("not required") })
        assertEquals(AdapterNetworkRequest.NO_INTERNET_AFTER_MS, h.later.single().first)
        h.later.single().second()
        assertEquals("[WIFI] that Wi-Fi network has no internet after 15 s, as the adapter's own has none", h.lines.last())
        h.callback.onCapabilitiesChanged(net, validated())
        assertEquals("validated late: said, and it isn't the adapter's", AdapterNetworkRequest.INTERNET_LINE, h.lines.last())
        val said = h.lines.size
        h.callback.onCapabilitiesChanged(net, validated())
        assertEquals("once", said, h.lines.size)
        h.request.release()

        val hotspot = Held(cm, ap, null)
        val n2 = ShadowNetwork.newInstance(55)
        hotspot.callback.onAvailable(n2)
        hotspot.callback.onCapabilitiesChanged(n2, validated())
        hotspot.later.single().second()
        assertEquals("validated in time: no \"no internet\" after it", AdapterNetworkRequest.INTERNET_LINE, hotspot.lines.last())
    }

    @Test
    fun `with no ConnectivityManager nothing is held and nothing breaks`() {
        val hold = AdapterNetworkRequest({ null }) { lines.add(it) }
        hold.hold()
        assertFalse(hold.held)
        hold.release()
        assertTrue(lines.isEmpty())
        assertTrue(hold.networks().isEmpty())
    }
}
