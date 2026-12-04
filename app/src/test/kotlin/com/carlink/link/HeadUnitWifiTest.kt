package com.carlink.link

import android.Manifest
import android.app.Application
import android.content.Context
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import androidx.test.core.app.ApplicationProvider
import com.carlink.ocbm.WifiLinkProvisioning
import com.carlink.ui.settings.ApBandText
import com.carlink.ui.settings.HotspotPickerText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowWifiInfo

/**
 * Whether this head unit's Wi-Fi has 5 GHz, as Android says it: since 28 Nov a hint only (the owner: "let's not presume it
 * has to be 2.4ghz for all makes and models"). A 5 GHz pick stays 5 GHz either way; Android's answer changes only the
 * hint under the band choice and the hotspot dialog's under a network heard on 5 GHz alone. And the names of the networks
 * it is on and sees, which give a hotspot name's apostrophe its form (the owner, 30 Nov: try both forms). Made-up names only.
 */
@RunWith(RobolectricTestRunner::class)
class HeadUnitWifiTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val wifi = context.getSystemService(WifiManager::class.java)
    private val picked5 = WifiLinkSettings(link = AdapterLink.WIFI, pickedMode = LinkMode.AP, pickedBand = ApBand.GHZ_5)

    /** A hotspot network the adapter heard on 5 GHz only, picked in the hotspot dialog. */
    private val fiveOnly = HotspotNetworks.Entry(HotspotNetworks.Name.Text("Test Hotspot"), setOf(HotspotNetworks.Band.GHZ_5), -50, current = false)

    @Test
    fun `Android's 5 GHz answer is read as it is, and changes the hints only, never the band chosen or sent`() {
        shadowOf(wifi).setIs5GHzBandSupported(false)
        assertFalse(HeadUnitWifi.fiveGhz(context))
        assertEquals("a 5 GHz pick is kept, and is what Set up sends", ApBand.GHZ_5, ApBandText.selected(picked5, null))
        assertTrue(ApBandText.bandLine(picked5, null, HeadUnitWifi.fiveGhz(context)).endsWith(ApBandText.NO_5GHZ))
        assertTrue(HotspotPickerText.entryHints(fiveOnly, HeadUnitWifi.fiveGhz(context)).single().startsWith(HotspotPickerText.NO_5GHZ))

        shadowOf(wifi).setIs5GHzBandSupported(true)
        assertTrue(HeadUnitWifi.fiveGhz(context))
        assertEquals(ApBand.GHZ_5, ApBandText.selected(picked5, null))
        assertFalse(ApBandText.bandLine(picked5, null, HeadUnitWifi.fiveGhz(context)).contains(ApBandText.NO_5GHZ))
        assertTrue(HotspotPickerText.entryHints(fiveOnly, HeadUnitWifi.fiveGhz(context)).isEmpty())
    }

    @Test
    @Config(sdk = [32]) // the head unit's Android
    fun `the networks it is on and saw are read as Android gives them, hidden ones left out, and no name in a line`() {
        // Fine location, which Android names networks only with (Car GPS asks for it).
        shadowOf(context as Application).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        val info = ShadowWifiInfo.newInstance()
        // As Android holds an SSID: its bytes (the curly apostrophe is 3 of them).
        shadowOf(info).setSSID("0x" + CURLY.toByteArray(Charsets.UTF_8).joinToString("") { "%02x".format(it) })
        shadowOf(wifi).setConnectionInfo(info)
        shadowOf(wifi).setScanResults(listOf(scan(STRAIGHT), scan(STRAIGHT), scan(""), scan("Other Network")))
        val names = HeadUnitWifi.names(context)
        assertEquals(CURLY, names.on)
        assertEquals(listOf(STRAIGHT, "Other Network"), names.scanned)
        assertFalse(names.toString(), names.toString().contains("Hotspot") || names.toString().contains("Other"))
        // A typed straight apostrophe goes in the form of the network the head unit is on, before its scan's.
        assertEquals(CURLY, WifiLinkProvisioning.hotspotName(STRAIGHT, names.on, names.scanned))
        assertEquals(STRAIGHT, WifiLinkProvisioning.hotspotName(CURLY, null, names.scanned))
    }

    @Test
    @Config(sdk = [32])
    fun `with no name readable, none is claimed and an iPhone's form is sent`() {
        // Without fine location the last scan isn't asked for at all, whatever it holds.
        shadowOf(wifi).setScanResults(listOf(scan(STRAIGHT)))
        val names = HeadUnitWifi.names(context)
        assertNull(names.on)
        assertTrue(names.scanned.isEmpty())
        assertEquals(CURLY, WifiLinkProvisioning.hotspotName(STRAIGHT, names.on, names.scanned))
    }

    @Suppress("DEPRECATION") // ScanResult.SSID, as the head unit's API 32 reads it
    private fun scan(name: String): ScanResult = ScanResult().apply { SSID = name }

    private companion object {
        const val STRAIGHT = "Test's Hotspot"
        const val CURLY = "Test’s Hotspot"
    }
}
