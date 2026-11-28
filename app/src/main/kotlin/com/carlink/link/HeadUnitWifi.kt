package com.carlink.link

import android.content.Context
import android.net.wifi.WifiManager

/**
 * What this head unit's own Wi-Fi can do, as Android says it. Some head units, the owner's included, see 2.4 GHz networks
 * only (ADDENDUM 24 item 4): the adapter's own Wi-Fi moved to 5 GHz would be out of their sight until its band trial puts
 * it back 3 minutes later (notes/ocbm.md, ROUND 2), so Settings offers 5 GHz only where Android reports it ([ApBand.offered]).
 */
object HeadUnitWifi {
    /** Android reports 5 GHz on this head unit's Wi-Fi; false where it says not, or can't say (no Wi-Fi service, an error). */
    fun fiveGhz(context: Context): Boolean = runCatching { context.applicationContext.getSystemService(WifiManager::class.java)?.is5GHzBandSupported }.getOrNull() == true
}
