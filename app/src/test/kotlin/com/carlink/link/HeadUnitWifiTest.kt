package com.carlink.link

import android.content.Context
import android.net.wifi.WifiManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Whether this head unit's Wi-Fi has 5 GHz, as Android says it (round 2's contract: 5 GHz offered only then). */
@RunWith(RobolectricTestRunner::class)
class HeadUnitWifiTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val wifi = context.getSystemService(WifiManager::class.java)

    @Test
    fun `5 GHz only where Android reports it, and the band choice follows`() {
        shadowOf(wifi).setIs5GHzBandSupported(false)
        assertFalse(HeadUnitWifi.fiveGhz(context))
        assertEquals(listOf(ApBand.GHZ_2_4), ApBand.offered(HeadUnitWifi.fiveGhz(context)))
        shadowOf(wifi).setIs5GHzBandSupported(true)
        assertTrue(HeadUnitWifi.fiveGhz(context))
        assertEquals(ApBand.entries, ApBand.offered(HeadUnitWifi.fiveGhz(context)))
    }
}
