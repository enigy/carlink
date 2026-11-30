package com.carlink.link

import android.content.Context
import android.net.wifi.WifiManager
import androidx.test.core.app.ApplicationProvider
import com.carlink.ui.settings.ApBandText
import com.carlink.ui.settings.LinkModeText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * Whether this head unit's Wi-Fi has 5 GHz, as Android says it: since 28 Nov a hint only (the owner: "let's not presume it
 * has to be 2.4ghz for all makes and models"). A 5 GHz pick stays 5 GHz either way; Android's answer changes only the
 * hint under the band choice and the hotspot band's words.
 */
@RunWith(RobolectricTestRunner::class)
class HeadUnitWifiTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val wifi = context.getSystemService(WifiManager::class.java)
    private val picked5 = WifiLinkSettings(link = AdapterLink.WIFI, pickedMode = LinkMode.AP, pickedBand = ApBand.GHZ_5)

    @Test
    fun `Android's 5 GHz answer is read as it is, and changes the hints only, never the band chosen or sent`() {
        shadowOf(wifi).setIs5GHzBandSupported(false)
        assertFalse(HeadUnitWifi.fiveGhz(context))
        assertEquals("a 5 GHz pick is kept, and is what Set up sends", ApBand.GHZ_5, ApBandText.selected(picked5, null))
        assertTrue(ApBandText.bandLine(picked5, null, HeadUnitWifi.fiveGhz(context)).endsWith(ApBandText.NO_5GHZ))
        assertTrue(LinkModeText.hotspotBandLine(HeadUnitWifi.fiveGhz(context)).endsWith("the hotspot likely needs to be on 2.4 GHz."))

        shadowOf(wifi).setIs5GHzBandSupported(true)
        assertTrue(HeadUnitWifi.fiveGhz(context))
        assertEquals(ApBand.GHZ_5, ApBandText.selected(picked5, null))
        assertFalse(ApBandText.bandLine(picked5, null, HeadUnitWifi.fiveGhz(context)).contains(ApBandText.NO_5GHZ))
        assertFalse(LinkModeText.hotspotBandLine(HeadUnitWifi.fiveGhz(context)).contains("likely"))
    }
}
