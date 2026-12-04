package com.carlink.link

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.wifi.WifiManager

/**
 * What this head unit's own Wi-Fi can do, as Android says it: a hint, never a gate (the owner, 28 Nov: "let's not presume
 * it has to be 2.4ghz for all makes and models"). Both bands are offered on every head unit ([ApBand]); where Android
 * reports no 5 GHz, Settings says so under the band choice, and in the hotspot dialog, under a network heard on 5 GHz only,
 * that the hotspot likely needs to be on 2.4 GHz ([com.carlink.ui.settings.ApBandText],
 * [com.carlink.ui.settings.HotspotPickerText]). The adapter's own safety net is for a band change only: one it can't be
 * reached on goes back after 3 minutes (notes/ocbm.md, ROUND 2), while a first set-up keeps its band. And the names of the
 * networks it is on and sees, when Android lets Carlink read them: the hotspot's name is sent in the form they show
 * ([com.carlink.ocbm.WifiLinkProvisioning.hotspotName]).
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

    /**
     * The names of the Wi-Fi networks the head unit's last scan saw, each once, when Android lets Carlink read them (as
     * [currentSsid]: fine location granted and location on); empty otherwise. A hidden network, with no name, is left out.
     * Nothing is scanned for it: Android's own scans fill the list. Never logged.
     */
    @Suppress("DEPRECATION") // ScanResult.SSID: getWifiSsid() is API 33, the head unit API 32
    fun scannedSsids(context: Context): List<String> {
        val app = context.applicationContext
        // getScanResults wants fine location (WifiManager's @RequiresPermission): without it there are no names, so none is asked.
        if (app.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return emptyList()
        val wifi = app.getSystemService(WifiManager::class.java) ?: return emptyList()
        val results = runCatching { wifi.scanResults }.getOrNull().orEmpty()
        return results.mapNotNull { r -> r.SSID?.takeIf { it.isNotEmpty() } }.distinct()
    }

    /** The network the head unit is on and those its last scan saw ([Names]). Blocking: binder calls. */
    fun names(context: Context): Names = Names(currentSsid(context), scannedSsids(context))

    /** The head unit is on a Wi-Fi network now, named or not ([HeadUnitWifiWatch.onWifiNow]). Blocking: binder calls. */
    fun onWifi(context: Context): Boolean = HeadUnitWifiWatch.onWifiNow(context.applicationContext.getSystemService(ConnectivityManager::class.java))

    /**
     * The names of the Wi-Fi networks the head unit is on ([on], null when none or not readable) and saw in its last scan
     * ([scanned]). [toString] shows no name, so none reaches a log by accident.
     */
    data class Names(
        val on: String? = null,
        val scanned: List<String> = emptyList(),
    ) {
        override fun toString(): String = "HeadUnitWifi.Names(${if (on == null) "on none read" else "on one"}, ${scanned.size} scanned; not shown)"
    }
}
