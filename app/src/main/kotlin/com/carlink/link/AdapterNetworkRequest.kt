package com.carlink.link

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper
import java.util.concurrent.ConcurrentHashMap

/**
 * The AP link's own network, asked of Android explicitly (the plan's ADDENDUM 24 item 8). The adapter's Wi-Fi has no
 * internet, and the head unit may have another default network (its own modem), so Android leaves that Wi-Fi unvalidated
 * and never the default, and may let it go as unneeded. While Carlink holds this request (any Wi-Fi network, internet not
 * required) the network is needed, whatever its validation; the search binds its sockets to it ([WifiBoxFinder]) and never
 * relies on the default network. Held only while the AP link is chosen and set up: no other driver sees any of it.
 *
 * Why not a WifiNetworkSpecifier naming the adapter's network and its password (Carlink holds both: the name plain, the
 * password sealed): Android shows its own "connect to device" dialog for each such request unless the request names one
 * access point exactly (SSID and BSSID) and the driver approved that one before; Carlink doesn't know the adapter's BSSID,
 * so the dialog would come at every start, and whether GM's 12L shows it at all is still unknown ([SetupNetworkPort]). A
 * network got that way is also the app's alone and goes when the request does. So the request stays any Wi-Fi network, and
 * what Android hands it is checked instead (the owner's 30 Nov drive: it handed the hotspot, and the log called it the
 * adapter's): whether it is the adapter's own by its name, when Android lets Carlink read it ([LinkNetwork.judge]), and
 * whether it has internet, said only once Android has validated it or had [NO_INTERNET_AFTER_MS] to. The search passes over
 * a network that can't be the adapter's ([WifiBoxFinder.gateways]).
 *
 * UNKNOWN until a head unit shows it: how GM's Android 12L treats a joined Wi-Fi with no internet (a "no internet"
 * notice, an auto-join that avoids it), and whether this request alone keeps it joined. Needs CHANGE_NETWORK_STATE.
 */
class AdapterNetworkRequest(
    private val connectivity: () -> ConnectivityManager?,
    /** The link's settings, for the adapter's network name; the default never matches a network, so nothing is claimed. */
    private val settings: () -> WifiLinkSettings = { WifiLinkSettings() },
    /** The name of the network the head unit's Wi-Fi is on, when Android lets Carlink read it ([HeadUnitWifi.currentSsid]). */
    private val ssid: () -> String? = { null },
    /** Runs a check [NO_INTERNET_AFTER_MS] on; the main looper's on the head unit. */
    private val later: (Long, () -> Unit) -> Unit = { ms, run -> Handler(Looper.getMainLooper()).postDelayed(run, ms) },
    private val log: (String) -> Unit,
) {
    @Volatile private var callback: ConnectivityManager.NetworkCallback? = null

    /** The networks Android has given this request, each with what was last said of its internet ([NOT_SAID] first). */
    private val given = ConcurrentHashMap<Network, Int>()

    /** The request is held. */
    val held: Boolean get() = callback != null

    /** The networks Android gives the request now; empty when none is up, or not held. */
    fun networks(): Set<Network> = given.keys.toSet()

    /** Ask Android for the network, once; a second call while held does nothing. */
    @Synchronized
    fun hold() {
        if (callback != null) return
        val cm = connectivity() ?: return
        val cb = Callback()
        val asked =
            runCatching { cm.requestNetwork(request(), cb) }
                .onFailure { log("[WIFI] Android refused Carlink's request for the adapter's Wi-Fi network: ${it.message}") }
                .isSuccess
        if (!asked) return
        callback = cb
        log("[WIFI] asking Android for a Wi-Fi network, internet not required (the adapter's own Wi-Fi)")
    }

    /** Let the network go; nothing when not held. */
    @Synchronized
    fun release() {
        val cb = callback ?: return
        callback = null
        given.clear()
        runCatching { connectivity()?.unregisterNetworkCallback(cb) }
        log("[WIFI] Carlink no longer asks Android for a Wi-Fi network")
    }

    private inner class Callback : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (given.putIfAbsent(network, NOT_SAID) != null) return
            log(handedLine(LinkNetwork.judge(settings(), ssid(), validated = false)))
            // "No internet" only once Android has had the time to validate it: before that, nothing is known.
            later(NO_INTERNET_AFTER_MS) {
                if (callback === this && given.replace(network, NOT_SAID, NO_INTERNET)) log(noInternetLine(NO_INTERNET_AFTER_MS))
            }
        }

        override fun onCapabilitiesChanged(
            network: Network,
            caps: NetworkCapabilities,
        ) {
            // Said once Android validated it, not at every signal-strength update; a network said to have none keeps that.
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return
            if (given.put(network, INTERNET) != INTERNET) log(INTERNET_LINE)
        }

        override fun onLost(network: Network) {
            if (given.remove(network) != null) log("[WIFI] the Wi-Fi network Carlink asked for is gone")
        }
    }

    companion object {
        private const val NOT_SAID = 0
        private const val NO_INTERNET = 1
        private const val INTERNET = 2
        private const val MS_PER_S = 1000L

        /**
         * How long Android gets to find internet on a network before Carlink says it has none: its first validation runs as
         * the network comes up and gives up on a network with none within about 10 s.
         */
        const val NO_INTERNET_AFTER_MS = 15_000L

        /** A network Android validated has internet: the adapter's own never does. */
        const val INTERNET_LINE = "[WIFI] that Wi-Fi network has internet, so it isn't the adapter's own"

        /** The line as Android hands the request a network, by whether it is the adapter's own ([LinkNetwork.judge]); no name. */
        fun handedLine(links: LinkNetwork.Is): String =
            "[WIFI] Android has a Wi-Fi network for Carlink's request: " +
                when (links) {
                    LinkNetwork.Is.THE_LINKS -> "the adapter's own (its name matches)"
                    LinkNetwork.Is.ANOTHER -> "not the adapter's own (another name); Carlink doesn't look for the adapter there"
                    LinkNetwork.Is.UNKNOWN -> "whether it is the adapter's own can't be told yet (its name can't be read here)"
                }

        /** No validation in [afterMs]: no internet, as the adapter's own Wi-Fi has none. */
        fun noInternetLine(afterMs: Long): String = "[WIFI] that Wi-Fi network has no internet after ${afterMs / MS_PER_S} s, as the adapter's own has none"

        /**
         * Whether Carlink asks Android for the network: on the AP link, chosen and set up, only. On the hotspot link the head
         * unit's Wi-Fi is the hotspot, which has internet and is Android's to keep; a switch from the AP link to the hotspot
         * lets the request go, so nothing of Carlink's keeps the head unit on the adapter's network.
         */
        fun wanted(s: WifiLinkSettings): Boolean = s.wifiActive && s.apLink

        /** Any Wi-Fi network, internet not required: the adapter's own network has none. */
        fun request(): NetworkRequest =
            NetworkRequest
                .Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
    }
}
