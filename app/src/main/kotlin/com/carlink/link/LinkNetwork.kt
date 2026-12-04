package com.carlink.link

import com.carlink.ocbm.WifiLinkProvisioning

/**
 * Whether the head unit's Wi-Fi is the Wi-Fi link's network: the hotspot on the hotspot link, the adapter's own Wi-Fi on the
 * AP link. The fair chance's on-network clock runs on it ([WifiChance]), the logs say it (the owner's 30 Nov drive: nothing
 * said whether the head unit was on any network at all), and on the AP link a network that can't be the adapter's is not
 * searched as if it were ([AdapterNetworkRequest], [WifiBoxFinder]). Nothing here names a network in a log line.
 */
object LinkNetwork {
    enum class Is {
        /** Its name is the link's, an apostrophe in either form ([WifiLinkProvisioning.sameName]). */
        THE_LINKS,

        /** Its name is another's, or (the AP link) it has internet, which the adapter's own Wi-Fi never has. */
        ANOTHER,

        /** Can't be told: Android won't let Carlink read its name (no location permission, or location off). */
        UNKNOWN,
    }

    /** The link's network name: the hotspot's on the hotspot link, the adapter's own on the AP link; empty when not known. */
    fun name(s: WifiLinkSettings): String =
        when {
            s.apLink -> s.apName
            s.hotspotLink -> s.ssid
            else -> ""
        }

    /** [ssid]: the network's name as Android lets Carlink read it, null when it won't; [validated]: Android found internet on it. */
    fun judge(
        s: WifiLinkSettings,
        ssid: String?,
        validated: Boolean,
    ): Is {
        val name = name(s)
        return when {
            ssid != null && name.isNotEmpty() -> if (WifiLinkProvisioning.sameName(ssid, name)) Is.THE_LINKS else Is.ANOTHER
            s.apLink && validated -> Is.ANOTHER
            else -> Is.UNKNOWN
        }
    }

    /**
     * On the hotspot link, the network the head unit is on ([ssid]) is the hotspot ([judge]: the link's) but for the form of
     * an apostrophe: the adapter, which joins a name byte for byte, was sent the other form and can't join it. The hotspot
     * sent again from here goes in the form of the network the head unit is on ([WifiLinkProvisioning.hotspotName]).
     */
    fun apostropheOnly(
        s: WifiLinkSettings,
        ssid: String?,
    ): Boolean = s.hotspotLink && ssid != null && ssid != s.ssid && WifiLinkProvisioning.sameName(ssid, s.ssid)

    /**
     * On the AP link, whether a Wi-Fi network's gateway is tried as the adapter ([WifiBoxFinder.gateways]): not on a network
     * that can't be the adapter's own (30 Nov: Android had handed Carlink's request the hotspot).
     */
    fun searched(links: Is): Boolean = links != Is.ANOTHER

    /**
     * Whether a gateway at [host] is the adapter's own address, so its refusal means the adapter's Wi-Fi door is shut: its
     * network's name is the adapter's, or it is where the adapter answered last ([lastHost]).
     */
    fun ownGateway(
        links: Is,
        host: String,
        lastHost: String?,
    ): Boolean = links == Is.THE_LINKS || host == lastHost

    /**
     * The head unit is off the link's network: on no Wi-Fi network ([onWifi] false), or on another ([Is.ANOTHER]); not when on
     * it, nor when that can't be told. What gets Wi-Fi back for a session on USB then starts with joining it.
     */
    fun offLink(
        onWifi: Boolean,
        links: Is,
    ): Boolean = !onWifi || links == Is.ANOTHER

    /**
     * [offLink] for the hotspot [ssid] just sent, by the name of the network the head unit is on ([on], null when Android won't
     * let Carlink read it), an apostrophe in either form being the same name.
     */
    fun offHotspot(
        onWifi: Boolean,
        on: String?,
        ssid: String,
    ): Boolean =
        offLink(
            onWifi,
            when {
                on == null -> Is.UNKNOWN
                WifiLinkProvisioning.sameName(on, ssid) -> Is.THE_LINKS
                else -> Is.ANOTHER
            },
        )

    /** Whether the fair chance's on-network clock runs ([WifiChance.network]): on the link's network, or one that may be it. */
    fun counts(
        onWifi: Boolean,
        links: Is,
    ): Boolean = onWifi && links != Is.ANOTHER

    /** Where the head unit's Wi-Fi is, as the log lines say it ([line], [WifiChance.startLine]). */
    fun words(
        onWifi: Boolean,
        links: Is,
        s: WifiLinkSettings,
    ): String =
        when {
            !onWifi -> "on no Wi-Fi network"
            links == Is.THE_LINKS -> "on a Wi-Fi network, the link's (${if (s.apLink) "the adapter's own Wi-Fi" else "the hotspot"})"
            links == Is.ANOTHER -> "on a Wi-Fi network, not the link's"
            else -> "on a Wi-Fi network, maybe the link's (its name can't be read here)"
        }

    /** The one line each time the head unit's Wi-Fi joins or leaves a network, or is found to be the link's or not. */
    fun line(
        onWifi: Boolean,
        links: Is,
        s: WifiLinkSettings,
    ): String = "[WIFI] the head unit is ${words(onWifi, links, s)}"
}
