package com.carlink.link

import com.carlink.ocbm.ApNetwork
import com.carlink.ocbm.WifiLinkInfo
import com.carlink.ocbm.WifiLinkProvisioning
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * The Wi-Fi link's set-up (Settings › Adapter Config › Adapter connection): sends this head unit's link key to the
 * adapter (MGMT_WIFI_LINK), and removes it. Two modes, the driver's pick (round 3):
 *
 * - the hotspot link ([send], v1): the phone hotspot's name and WPA key; the adapter joins the hotspot, the head unit is on
 *   it too and keeps its internet;
 * - the AP link ([sendAp], v2, the plan's ADDENDUM 24): the adapter keeps the key, runs its own Wi-Fi on the band the driver
 *   picked, and answers with that network's name and password, which Settings shows so the driver can join it in the car's
 *   Wi-Fi settings.
 *
 * Switching modes is the other mode's set-up, with the same key: the adapter's request replaces its link (hotspot -> ap,
 * ap -> hotspot; notes/ocbm.md, ROUND 3 CONTRACT), and only once it has taken it does [WifiLinkStore] replace the head
 * unit's (the old mode's network, address and request go with it). A refusal or no answer changes nothing on either side.
 *
 * It takes whatever session Carlink has with the adapter ([Session]), however that session reached it: USB (the bridge or
 * direct), the Wi-Fi link itself, or the adapter's set-up network ([SetupOverNetwork]). Nothing here knows USB. The key,
 * the network's password and the hotspot's WPA key are kept only sealed, and only once the adapter has taken the key
 * ([WifiLinkStore]).
 *
 * A USB road chosen doesn't cost the set-up ([followRoad], the owner, 1 Dec, A3): the link is removed from the adapter while
 * USB is chosen, so it goes back to its own CarPlay Wi-Fi rather than sit on a hotspot for nothing, and the set-up is kept
 * here; once Wi-Fi is chosen again it goes back to that adapter by itself, with no dialog.
 */
@Suppress("TooManyFunctions") // each mode's request and its keeping, Remove, and the kept set-up's road (A3): one step each
class WifiLinkSetup(
    private val store: WifiLinkStore,
    /** The live session with the adapter, or null with none. */
    private val session: () -> Session?,
    /**
     * Where [send] and [sendAp] run, their caller only awaiting them: the manager's scope in the app, as Remove's
     * ([com.carlink.CarlinkManager.removeWifiLink]), else one of this set-up's own. A pane left once MGMT_WIFI_LINK has gone
     * out then ends the wait, never the keeping of the adapter's answer: run on the pane's own scope, the adapter took the
     * link key, and answered with its own Wi-Fi's password, while this head unit kept nothing (the review of 2 Dec).
     */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val log: (String) -> Unit,
) {
    /** A link the adapter took (either mode, so a mode change too) or a removal: Wi-Fi's fair chance starts again ([WifiChance]). */
    @Volatile var onChanged: () -> Unit = {}

    /** One live session with the adapter, as the set-up needs it. */
    interface Session {
        /** The adapter takes MGMT_WIFI_LINK (CAP_WIFI_LINK in its HELLO_ACK). */
        val takesWifiLink: Boolean

        /** This session rides the Wi-Fi link: the adapter drops it to apply a change, and Carlink connects again. */
        val overWifi: Boolean

        /**
         * MGMT_WIFI_LINK with [body] (empty clears): the adapter's whole MGMT_ACK payload (`[MGMT_ACK][verb][status]` and
         * what follows), null with no answer. Blocking.
         */
        fun wifiLink(body: ByteArray): ByteArray?
    }

    enum class Sent {
        /** The adapter took them; the session it came over stays. */
        SENT,

        /** The adapter took them over the Wi-Fi link, which drops and comes back if the adapter had to change anything. */
        SENT_RECONNECTING,
        NO_SESSION,
        NOT_SUPPORTED,
        REFUSED,
        NO_ANSWER,
        BUSY,

        /** This head unit's KeyStore failed reading or keeping the link key: nothing changed here. */
        KEY_STORE,

        /** The adapter says its radio can't join a hotspot (MGMT_INFO "unsupported"): nothing is sent (the hotspot link). */
        NO_STATION,

        /**
         * The adapter's firmware doesn't take this mode at all (status 2: round 2's firmware, which retired the hotspot
         * mode). Nothing changed on the adapter or here; only a firmware update helps, not a retry.
         */
        MODE_NOT_SUPPORTED,
    }

    enum class Removed {
        /** Removed on the adapter and here. */
        REMOVED,

        /** Forgotten here only: no session with the adapter. */
        HERE_ONLY,

        /** Forgotten here, but the adapter refused, or didn't answer, to remove its own. */
        ADAPTER_KEPT,
    }

    private val sendingState = MutableStateFlow(false)

    /** A send or remove is in flight. */
    val busy: StateFlow<Boolean> = sendingState.asStateFlow()

    private val infoState = MutableStateFlow<WifiLinkInfo?>(null)

    /**
     * The adapter's last `wifi_link` from MGMT_INFO, for this session; null when none is known, and from an AP set-up the
     * adapter took until its next MGMT_INFO (the one before says nothing of the band, mode or link it just took).
     */
    val info: StateFlow<WifiLinkInfo?> = infoState.asStateFlow()

    /** This session's adapter, by MGMT_INFO's identifiers ([AdapterUnit]); null until one says, and with no session. */
    @Volatile private var sessionUnit: AdapterUnit? = null

    /** The road the kept set-up was last followed for in this session ([followRoad]: one try per session and choice). */
    private var triedFor: AdapterLink? = null

    private val restoredState = MutableStateFlow(false)

    /**
     * In this session Carlink sent the kept set-up to the adapter again by itself and the adapter took it ([followRoad]):
     * Settings says so in one line. False again at the session's end, and after a set-up or Remove of the driver's.
     */
    val restored: StateFlow<Boolean> = restoredState.asStateFlow()

    /**
     * Every MGMT_INFO the session hears ([com.carlink.CarlinkManager]): its `wifi_link`, or null without one, and the adapter
     * it came from ([unit], null when it gave no identifier). A session over the Wi-Fi link, which only an adapter holding this
     * head unit's key can open, names the adapter the set-up is for.
     */
    fun onAdapterInfo(
        info: WifiLinkInfo?,
        unit: AdapterUnit? = null,
    ) {
        infoState.value = info
        if (unit == null) return
        sessionUnit = unit
        val s = store.current
        if (s.setUp && s.unit != unit && session()?.overWifi == true) store.noteUnit(unit)
    }

    /** The session ended: what the adapter said is no longer known, and the next session's adapter may be another. */
    fun sessionEnded() {
        infoState.value = null
        sessionUnit = null
        restoredState.value = false
        synchronized(this) { triedFor = null }
    }

    /**
     * The AP link (ADDENDUM 24): the link key and [band] (MGMT_WIFI_LINK v2). The adapter's answer names its own Wi-Fi,
     * kept with the key ([WifiLinkStore.setUpAp]). The same key again with the same band changes nothing on the adapter:
     * it is how Settings asks for the network's name and password again. Sent while the hotspot link is set up, it moves
     * the adapter to its own Wi-Fi (not on a band trial: the head unit joins that network by hand first). On [scope].
     */
    suspend fun sendAp(band: ApBand): Sent = owned("the AP link's set-up") { exchangeAp(band) }

    private suspend fun exchangeAp(band: ApBand): Sent {
        val s = session() ?: return Sent.NO_SESSION
        if (!s.takesWifiLink) return Sent.NOT_SUPPORTED
        if (!sendingState.compareAndSet(false, true)) return Sent.BUSY
        try {
            val overWifi = s.overWifi
            val key = withContext(Dispatchers.IO) { store.keyForSending() }
            if (key == null) {
                log("[WIFI] the link key can't be read now (the KeyStore failed): nothing sent")
                return Sent.KEY_STORE
            }
            val reply = withContext(Dispatchers.IO) { s.wifiLink(WifiLinkProvisioning.apBody(key, band.wire)) }
            val answer = reply?.let(WifiLinkProvisioning::answer)
            val named = if (answer?.status == WifiLinkProvisioning.STATUS_OK && answer.network == null) " (its network not named)" else ""
            log("[WIFI] the adapter's answer to its own Wi-Fi on ${band.label} and the link key: ${answerWords(answer?.status, overWifi)}$named")
            return when (answer?.status) {
                null -> Sent.NO_ANSWER
                WifiLinkProvisioning.STATUS_OK -> keepAp(key, band, answer.network, overWifi)
                WifiLinkProvisioning.STATUS_MODE_UNSUPPORTED -> Sent.MODE_NOT_SUPPORTED
                else -> Sent.REFUSED
            }
        } finally {
            sendingState.value = false
        }
    }

    /** The adapter took the AP link: keep the key and its network (sealed), or say the KeyStore couldn't. */
    private suspend fun keepAp(
        key: ByteArray,
        band: ApBand,
        network: ApNetwork?,
        overWifi: Boolean,
    ): Sent {
        val before = store.current.linkedMode
        if (withContext(Dispatchers.IO) { store.setUpAp(key, band, network, sessionUnit) }) {
            // Settings shows the band the adapter took ([WifiLinkSettings.band]) until it says so itself, not the one before.
            infoState.value = null
            restoredState.value = false
            modeChangeLine(before, LinkMode.AP)?.let(log)
            onChanged()
            return if (overWifi) Sent.SENT_RECONNECTING else Sent.SENT
        }
        log("[WIFI] the adapter took the link but its key couldn't be kept here: ${store.lastSealFailure}")
        return Sent.KEY_STORE
    }

    /**
     * The hotspot link: send [ssid] and [password] (checked by the caller with [WifiLinkProvisioning.problem]), MGMT_WIFI_LINK
     * v1 as round 1 sent it. Sent while the AP link is set up, it moves the adapter to the hotspot. On [scope].
     */
    suspend fun send(
        ssid: String,
        password: String,
    ): Sent = owned("the hotspot link's set-up") { exchangeHotspot(ssid, password) }

    private suspend fun exchangeHotspot(
        ssid: String,
        password: String,
    ): Sent {
        val s = session() ?: return Sent.NO_SESSION
        refusal(s)?.let { return it }
        if (!sendingState.compareAndSet(false, true)) return Sent.BUSY
        try {
            val overWifi = s.overWifi
            val key = withContext(Dispatchers.IO) { store.keyForSending() }
            if (key == null) {
                log("[WIFI] the link key can't be read now (the KeyStore failed): nothing sent")
                return Sent.KEY_STORE
            }
            // The WPA key once, for the request and for what is kept to send it again (A3); the password itself goes nowhere.
            WifiLinkProvisioning.problem(ssid, password)?.let { throw IllegalArgumentException(it) }
            val psk = withContext(Dispatchers.IO) { WifiLinkProvisioning.wpaPsk(password, ssid) }
            val status = withContext(Dispatchers.IO) { s.wifiLink(WifiLinkProvisioning.keptBody(key, ssid, psk)) }?.let(::statusOf)
            log("[WIFI] the adapter's answer to the hotspot and link key: ${answerWords(status, overWifi)}")
            return when (status) {
                null -> Sent.NO_ANSWER
                WifiLinkProvisioning.STATUS_OK -> keep(key, ssid, psk, overWifi)
                WifiLinkProvisioning.STATUS_MODE_UNSUPPORTED -> Sent.MODE_NOT_SUPPORTED
                else -> Sent.REFUSED
            }
        } finally {
            sendingState.value = false
        }
    }

    /** The adapter took them: keep the key and the WPA key (sealed) and the hotspot's name, or say the KeyStore couldn't. */
    private suspend fun keep(
        key: ByteArray,
        ssid: String,
        psk: String,
        overWifi: Boolean,
    ): Sent {
        val before = store.current.linkedMode
        if (withContext(Dispatchers.IO) { store.setUp(key, ssid, psk, sessionUnit) }) {
            if (!store.current.pskKept) log("[WIFI] the hotspot's WPA key couldn't be kept here (${store.lastSealFailure}): a USB road chosen later costs this set-up")
            restoredState.value = false
            modeChangeLine(before, LinkMode.HOTSPOT)?.let(log)
            onChanged()
            return if (overWifi) Sent.SENT_RECONNECTING else Sent.SENT
        }
        log("[WIFI] the adapter took the link but the key couldn't be kept here: ${store.lastSealFailure}")
        return Sent.KEY_STORE
    }

    /** [block] on [scope], the caller only awaiting it; a failure is logged here too, since the caller may be gone by then. */
    @Suppress("TooGenericExceptionCaught") // logged and thrown on, as the manager's own detached runs do
    private suspend fun <T> owned(
        what: String,
        block: suspend () -> T,
    ): T =
        scope
            .async {
                try {
                    block()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    log("[WIFI] $what failed: ${e.javaClass.simpleName}")
                    throw e
                }
            }.await()

    /** What this adapter can't take: the verb, or (MGMT_INFO "unsupported") a hotspot at all; null when it can. */
    private fun refusal(s: Session): Sent? =
        when {
            !s.takesWifiLink -> Sent.NOT_SUPPORTED
            infoState.value?.state == WifiLinkInfo.State.UNSUPPORTED -> Sent.NO_STATION
            else -> null
        }

    /**
     * Remove the link: on the adapter when a session is up (over either road), and here in any case. A set-up kept while USB
     * is chosen goes too; its adapter has no link from this head unit already, so with no session that is all of it.
     */
    suspend fun remove(): Removed {
        if (!sendingState.compareAndSet(false, true)) return Removed.ADAPTER_KEPT
        try {
            val kept = store.current.remembered
            val s = session()?.takeIf { it.takesWifiLink }
            val status = s?.let { withContext(Dispatchers.IO) { it.wifiLink(ByteArray(0)) } }?.let(::statusOf)
            withContext(Dispatchers.IO) { store.forget() }
            restoredState.value = false
            val what = if (kept) "the set-up kept while USB was chosen" else "the Wi-Fi link"
            log("[WIFI] $what removed here; the adapter's answer: ${status ?: if (s == null) "no session" else "none"}")
            // What the adapter said of its link before is no longer so, until its next MGMT_INFO says what it has now.
            if (status == WifiLinkProvisioning.STATUS_OK) infoState.value = null
            onChanged()
            return when {
                s == null -> if (kept) Removed.REMOVED else Removed.HERE_ONLY
                status == WifiLinkProvisioning.STATUS_OK -> Removed.REMOVED
                else -> Removed.ADAPTER_KEPT
            }
        } finally {
            sendingState.value = false
        }
    }

    /** What [followRoad] did. */
    enum class Followed {
        /** Nothing to do for the road chosen, or not over this session (tried already for this choice, or it can't). */
        NOTHING,

        /** Not yet: no session that can carry it, the adapter not named yet, or no answer or no key just now; tried again later. */
        WAITING,

        /** USB chosen: the adapter took the removal of its link, and the set-up is kept here. */
        REMOVED,

        /** Wi-Fi chosen again: the adapter took the kept set-up, and the link is set up as it was. */
        RESENT,

        /** The kept set-up can't go to this adapter (refused, no Wi-Fi link in its firmware, another adapter): forgotten. */
        DROPPED,
    }

    /**
     * The adapter's link follows the road chosen (the owner, 1 Dec, A3), at most once per session and choice. With a USB road
     * chosen, a set-up kept whole here ([WifiLinkSettings.resendable]) is removed from the adapter it is for, over a session on
     * USB: one over the Wi-Fi link stays on its road, and the next connection carries it. With Wi-Fi chosen again, the kept
     * set-up goes back to that adapter by itself, with no dialog, over the session there is: the adapter has no link, so it is
     * one on USB. Another adapter is neither sent the set-up nor has its link removed; one that refuses the set-up or has no
     * Wi-Fi link drops it, and Settings asks for a set-up as before. [com.carlink.CarlinkManager] calls it at each MGMT_INFO,
     * which names the adapter, and at each change of the road. Blocking calls run on the IO dispatcher.
     */
    suspend fun followRoad(): Followed {
        val s = store.current
        val due = due(s) ?: return Followed.NOTHING
        // The removal waits for USB: over the Wi-Fi link it would cut the very session, which stays on its road.
        val session = session()?.takeUnless { due == Due.REMOVAL && it.overWifi }
        val unit = sessionUnit
        if (session == null || unit == null) return Followed.WAITING
        if (!claim(s.link)) return Followed.NOTHING
        try {
            return if (due == Due.REMOVAL) removeForUsb(s, session, unit) else sendAgain(s, session, unit)
        } finally {
            sendingState.value = false
        }
    }

    /** What the road chosen asks of the adapter's link ([followRoad]). */
    private enum class Due { REMOVAL, SET_UP_AGAIN }

    /** With USB chosen, the removal of a set-up kept whole here; with Wi-Fi chosen, a kept set-up sent again; null for nothing. */
    private fun due(s: WifiLinkSettings): Due? =
        when {
            !s.wifiChosen && s.setUp && s.resendable -> Due.REMOVAL
            s.wifiChosen && s.remembered -> Due.SET_UP_AGAIN
            else -> null
        }

    /** One try for the road [link] in this session, and no other send at once; false when either is taken already. */
    @Synchronized
    private fun claim(link: AdapterLink): Boolean {
        if (triedFor == link || !sendingState.compareAndSet(false, true)) return false
        triedFor = link
        return true
    }

    /** USB chosen: the adapter it is for takes the removal of its link, and the set-up stays kept here. */
    private suspend fun removeForUsb(
        s: WifiLinkSettings,
        session: Session,
        unit: AdapterUnit,
    ): Followed {
        if (!session.takesWifiLink) return Followed.NOTHING
        if (s.unit?.sameAs(unit) != true) {
            log("[WIFI] USB chosen: this adapter isn't known to be the one the Wi-Fi link was set up on, so its own is left as it is")
            return Followed.NOTHING
        }
        // The AP link's band to send again: the one the adapter runs and has kept, read before its word goes with the link.
        val band = s.band?.let { keptBand(it, infoState.value) }
        val status = withContext(Dispatchers.IO) { session.wifiLink(ByteArray(0)) }?.let(::statusOf)
        if (status != WifiLinkProvisioning.STATUS_OK) {
            log("[WIFI] USB chosen: the adapter's answer to removing its Wi-Fi link: ${status ?: "none"}; it keeps the link until the next connection")
            return Followed.WAITING
        }
        withContext(Dispatchers.IO) { store.rememberForUsb(band) }
        infoState.value = null
        log("[WIFI] USB chosen: the adapter's Wi-Fi link removed (its answer 0), its ${s.mode?.code} set-up kept here to send again when Wi-Fi is chosen")
        return Followed.REMOVED
    }

    /** Wi-Fi chosen again: the kept set-up goes back to the adapter it was removed from, or is dropped when it can't. */
    private suspend fun sendAgain(
        s: WifiLinkSettings,
        session: Session,
        unit: AdapterUnit,
    ): Followed {
        cannotSendAgain(s, session, unit)?.let { return drop(it) }
        val body =
            when (val r = withContext(Dispatchers.IO) { keptRequest(s) }) {
                is Request.Body -> r.bytes
                is Request.Drop -> return drop(r.why)
                Request.NotNow -> return notNow()
            }
        val answer = withContext(Dispatchers.IO) { session.wifiLink(body) }?.let(WifiLinkProvisioning::answer)
        log("[WIFI] Wi-Fi chosen: the adapter's answer to its ${s.mode?.code} set-up sent again: ${answerWords(answer?.status, session.overWifi)}")
        return when (answer?.status) {
            null -> Followed.WAITING
            WifiLinkProvisioning.STATUS_OK -> {
                withContext(Dispatchers.IO) { store.restored(answer.network) }
                infoState.value = null
                restoredState.value = true
                onChanged()
                Followed.RESENT
            }
            else -> drop("the adapter refused it")
        }
    }

    /** Why the kept set-up can't go to the adapter of [session] ([unit]) at all; null when it can. */
    private fun cannotSendAgain(
        s: WifiLinkSettings,
        session: Session,
        unit: AdapterUnit,
    ): String? =
        when {
            !session.takesWifiLink -> "this adapter's firmware has no Wi-Fi link"
            s.unit?.sameAs(unit) != true -> "this isn't the adapter its link was removed from"
            s.mode == LinkMode.HOTSPOT && infoState.value?.state == WifiLinkInfo.State.UNSUPPORTED -> "this adapter's radio can't join a hotspot"
            else -> null
        }

    /** The request that sends a kept set-up again ([keptRequest]), or why there is none: for good, or not now. */
    private sealed interface Request {
        class Body(
            val bytes: ByteArray,
        ) : Request

        class Drop(
            val why: String,
        ) : Request

        data object NotNow : Request
    }

    /** The kept set-up's request, from the key and the hotspot's name and WPA key, or the AP link's band. Blocking: the KeyStore. */
    private fun keptRequest(s: WifiLinkSettings): Request {
        val key =
            when (val o = store.openKey()) {
                is LinkKeySealer.Opened.Key -> o.bytes
                LinkKeySealer.Opened.Gone -> return Request.Drop("this head unit can no longer read its key")
                LinkKeySealer.Opened.Unavailable -> return Request.NotNow
            }
        return when (s.mode) {
            LinkMode.HOTSPOT ->
                when (val p = store.psk()) {
                    is LinkKeySealer.Opened.Key -> Request.Body(WifiLinkProvisioning.keptBody(key, s.ssid, p.bytes.toString(Charsets.US_ASCII)))
                    LinkKeySealer.Opened.Gone -> Request.Drop("this head unit can no longer read the hotspot's key")
                    LinkKeySealer.Opened.Unavailable -> Request.NotNow
                }
            LinkMode.AP -> s.band?.let { Request.Body(WifiLinkProvisioning.apBody(key, it.wire)) } ?: Request.Drop("no band is kept")
            null -> Request.Drop("no mode is kept")
        }
    }

    /** The kept set-up can't go to this adapter: forgotten, the road kept, and Settings asks for a set-up as before. */
    private suspend fun drop(why: String): Followed {
        withContext(Dispatchers.IO) { store.dropRemembered() }
        log("[WIFI] Wi-Fi chosen: the set-up kept here isn't sent again ($why); it is forgotten, and Settings asks for a set-up")
        return Followed.DROPPED
    }

    /** The KeyStore can't open what is kept just now: kept as it is, for the next connection. */
    private fun notNow(): Followed {
        log("[WIFI] Wi-Fi chosen: the set-up kept here can't be read now (the KeyStore failed): nothing sent, tried again at the next connection")
        return Followed.WAITING
    }

    /** An MGMT_ACK's status byte; null for a reply that isn't MGMT_WIFI_LINK's answer. */
    private fun statusOf(reply: ByteArray): Int? = WifiLinkProvisioning.answer(reply)?.status

    internal companion object {
        /**
         * The AP link's band to send again ([followRoad]): the one the adapter runs by its MGMT_INFO ([info]), else the one it
         * took at the set-up ([taken]). A band still on its trial isn't proven, so the one before it is kept: sent again with
         * no link to try it against, a band no Wi-Fi host reaches would stay.
         */
        fun keptBand(
            taken: ApBand,
            info: WifiLinkInfo?,
        ): ApBand {
            if (info?.mode != WifiLinkInfo.Mode.AP) return taken
            val running = ApBand.ofCode(info.apBand) ?: return taken
            return if (info.bandPending) running.other else running
        }

        /** An answer's status for the log line: the byte, what a non-zero one means, and the road it came over. */
        fun answerWords(
            status: Int?,
            overWifi: Boolean,
        ): String {
            val meaning =
                when (status) {
                    null, WifiLinkProvisioning.STATUS_OK -> ""
                    WifiLinkProvisioning.STATUS_MODE_UNSUPPORTED -> " (its firmware doesn't take this mode)"
                    else -> " (refused)"
                }
            return "${status ?: "none"}$meaning${if (overWifi) " (over Wi-Fi)" else ""}"
        }

        /** The line when a set-up replaced the other mode's link (the bench reads the switch from it); null otherwise. */
        fun modeChangeLine(
            before: LinkMode?,
            now: LinkMode,
        ): String? =
            if (before != null && before != now) {
                "[WIFI] the Wi-Fi link moved from ${before.code} to ${now.code}: the adapter took the new mode in place of the old"
            } else {
                null
            }
    }
}
