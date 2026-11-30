package com.carlink.link

import android.content.Context
import android.net.wifi.WifiManager

/**
 * What this head unit's own Wi-Fi can do, as Android says it: a hint, never a gate (the owner, 28 Nov: "let's not presume
 * it has to be 2.4ghz for all makes and models"). Both bands are offered on every head unit ([ApBand]); where Android
 * reports no 5 GHz, Settings says so under the band choice, and for the hotspot that this head unit likely needs it on
 * 2.4 GHz ([com.carlink.ui.settings.ApBandText], [com.carlink.ui.settings.LinkModeText]). The adapter's
 * own safety net is for a band change only: one it can't be reached on goes back after 3 minutes (notes/ocbm.md, ROUND 2),
 * while a first set-up keeps its band.
 */
object HeadUnitWifi {
    /** Android reports 5 GHz on this head unit's Wi-Fi; false where it says not, or can't say (no Wi-Fi service, an error). */
    fun fiveGhz(context: Context): Boolean = runCatching { context.applicationContext.getSystemService(WifiManager::class.java)?.is5GHzBandSupported }.getOrNull() == true

    /**
     * The name of the Wi-Fi network the head unit is on, when Android lets Carlink read it: API 32 gives it through
     * WifiManager with ACCESS_WIFI_STATE, and only with fine location granted and location on; otherwise "<unknown ssid>"
     * (null here). Never logged.
     */
    @Suppress("DEPRECATION") // connectionInfo: on API 32 the one way to the SSID without a location callback
    fun currentSsid(context: Context): String? {
        val wifi = context.applicationContext.getSystemService(WifiManager::class.java) ?: return null
        val raw = runCatching { wifi.connectionInfo?.ssid }.getOrNull() ?: return null
        return SetupNetworkNames.ssidOf(raw)
    }
}
