package com.carlink.link

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * The head unit's Wi-Fi as the Wi-Fi link sees it, watched while Wi-Fi is chosen and set up ([start], [stop]). On the owner's
 * 30 Nov wake the head unit was on no Wi-Fi network, and nothing in the log said so; now one line goes out each time it joins
 * or leaves a network, or the network turns out to be the link's or not ([LinkNetwork.line]: no network name). The search
 * waits on it for a network ([await]), and the fair chance's on-network clock follows it ([onChange], [LinkNetwork.counts]).
 */
class HeadUnitWifiWatch(
    private val connectivity: () -> ConnectivityManager?,
    private val settings: () -> WifiLinkSettings,
    /** The name of the network the head unit's Wi-Fi is on, when Android lets Carlink read it ([HeadUnitWifi.currentSsid]). */
    private val ssid: () -> String?,
    private val log: (String) -> Unit,
    /** Whether the on-network clock runs, at each change of it (the callback's thread). */
    private val onChange: (Boolean) -> Unit = {},
) {
    private val lock = ReentrantLock()
    private val joined = lock.newCondition()

    /** The Wi-Fi networks the head unit is on, each with whether Android found internet on it. Under [lock]. */
    private val networks = HashMap<Network, Boolean>()

    @Volatile private var callback: ConnectivityManager.NetworkCallback? = null

    /** The line said last and whether the clock ran then, so a line and a change go out only when something changed. */
    private var said: String? = null
    private var counted: Boolean? = null

    /** Off the link's network at the last change ([changed]): on no Wi-Fi network, or on another; false when on it or can't tell. */
    @Volatile private var off = false

    /** On at least one Wi-Fi network. */
    val onWifi: Boolean get() = lock.withLock { networks.isNotEmpty() }

    /**
     * While watching, the head unit is known to be off the link's network: on no Wi-Fi network, or on another one
     * ([LinkNetwork.Is.ANOTHER]). What Settings says gets Wi-Fi back then starts with joining it (bug 3 of the emulator's
     * 30 Nov session: after Send over USB nothing said so). As of the last change: no binder call.
     */
    val offLink: Boolean get() = callback != null && off

    /** Whether the network the head unit is on is the link's ([LinkNetwork.judge]); [LinkNetwork.Is.UNKNOWN] on none. */
    fun links(): LinkNetwork.Is = now().second

    /** Whether the fair chance's on-network clock runs now: on the link's network, or one that may be it. */
    fun counts(): Boolean {
        val (on, links) = now()
        return LinkNetwork.counts(on, links)
    }

    /** Where the head unit's Wi-Fi is, as the log says it ([LinkNetwork.words]). */
    fun words(): String {
        val (on, links) = now()
        return LinkNetwork.words(on, links, settings())
    }

    /**
     * Watch the head unit's Wi-Fi, once; a second call while watching does nothing. The networks it is on now are taken at
     * once, so the first line says where it is rather than "no network" a moment before Android's first callback.
     */
    @Synchronized
    fun start() {
        if (callback != null) return
        val cm = connectivity() ?: return
        lock.withLock {
            networks.clear()
            networks.putAll(current(cm))
        }
        val cb = Callback()
        if (runCatching { cm.registerNetworkCallback(request(), cb) }.isFailure) return
        callback = cb
        changed()
    }

    /** Stop watching; nothing when not watching. */
    @Synchronized
    fun stop() {
        val cb = callback ?: return
        callback = null
        runCatching { connectivity()?.unregisterNetworkCallback(cb) }
        lock.withLock {
            networks.clear()
            joined.signalAll()
        }
        said = null
        counted = null
        off = false
    }

    /** The link's settings changed (a mode, a set-up): whether the network is the link's may have changed with them. */
    fun refresh() {
        if (callback != null) changed()
    }

    /** Wait up to [waitMs] for the head unit to be on a Wi-Fi network; true once it is. Blocking. */
    fun await(waitMs: Long): Boolean =
        lock.withLock {
            if (networks.isEmpty() && waitMs > 0L) joined.await(waitMs, TimeUnit.MILLISECONDS)
            networks.isNotEmpty()
        }

    /** On Wi-Fi now, and whether that is the link's network; the name is read outside the lock (a binder call). */
    private fun now(): Pair<Boolean, LinkNetwork.Is> {
        val (on, validated) = lock.withLock { networks.isNotEmpty() to networks.values.any { it } }
        return on to if (on) LinkNetwork.judge(settings(), ssid(), validated) else LinkNetwork.Is.UNKNOWN
    }

    @Synchronized
    private fun changed() {
        val (on, links) = now()
        off = LinkNetwork.offLink(on, links)
        val line = LinkNetwork.line(on, links, settings())
        if (line != said) {
            said = line
            log(line)
        }
        val counts = LinkNetwork.counts(on, links)
        if (counts != counted) {
            counted = counts
            onChange(counts)
        }
    }

    private inner class Callback : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            val added =
                lock.withLock {
                    (networks.putIfAbsent(network, false) == null).also { joined.signalAll() }
                }
            if (added) changed()
        }

        override fun onCapabilitiesChanged(
            network: Network,
            caps: NetworkCapabilities,
        ) {
            // Said when its internet changes, not at every signal-strength update.
            val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            val was = lock.withLock { networks.put(network, validated).also { joined.signalAll() } }
            if (was != validated) changed()
        }

        override fun onLost(network: Network) {
            if (lock.withLock { networks.remove(network) } != null) changed()
        }
    }

    companion object {
        /** Every Wi-Fi network, internet or not: the adapter's own has none. A listen only: nothing is brought up for it. */
        fun request(): NetworkRequest =
            NetworkRequest
                .Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()

        /** The head unit is on a Wi-Fi network now, by Android's word (no location needed); false when it can't say. */
        fun onWifiNow(cm: ConnectivityManager?): Boolean = cm != null && current(cm).isNotEmpty()

        /**
         * The head unit is known to be off the link's network of [s] now ([LinkNetwork.offLink]: on no Wi-Fi network, or on
         * another), judged afresh rather than as of a watch's last change: right after a set-up the link's network may have
         * changed a moment ago ([LinkRestart]). [ssid] as for the watch. Blocking: binder calls.
         */
        fun offLinkNow(
            cm: ConnectivityManager?,
            s: WifiLinkSettings,
            ssid: () -> String?,
        ): Boolean {
            val networks = cm?.let(::current).orEmpty()
            val on = networks.isNotEmpty()
            return LinkNetwork.offLink(on, if (on) LinkNetwork.judge(s, ssid(), networks.values.any { it }) else LinkNetwork.Is.UNKNOWN)
        }

        /** The Wi-Fi networks the head unit is on now, each with whether Android found internet on it. */
        @Suppress("DEPRECATION") // allNetworks: on API 32 still the one call that lists every network at once
        private fun current(cm: ConnectivityManager): Map<Network, Boolean> =
            runCatching {
                cm.allNetworks
                    .mapNotNull { n -> cm.getNetworkCapabilities(n)?.let { n to it } }
                    .filter { (_, caps) -> caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) }
                    .associate { (n, caps) -> n to caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) }
            }.getOrDefault(emptyMap())
    }
}
