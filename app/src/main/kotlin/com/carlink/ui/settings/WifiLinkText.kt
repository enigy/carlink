package com.carlink.ui.settings

import com.carlink.link.AdapterLink
import com.carlink.link.ConnectOrder
import com.carlink.link.LinkMode
import com.carlink.link.LinkNetwork
import com.carlink.link.LinkRestart
import com.carlink.link.SessionRoute
import com.carlink.link.SetupOverNetwork
import com.carlink.link.WifiLinkSettings
import com.carlink.link.WifiLinkSetup
import com.carlink.ocbm.OcbsSetup
import com.carlink.ocbm.WifiLinkInfo

/**
 * The words of Settings › Adapter Config › Adapter connection ([WifiLinkGroup]): the choice's line, and the hotspot link's
 * words ([HotspotSetUp]). The Wi-Fi link's two modes are [LinkModeText]'s, the AP link's [ApLinkText]'s. The hotspot is
 * whatever device serves it, a phone, the vehicle's own or another (the owner, 30 Nov: "Hotspot" instead of "iPhone
 * hotspot", so the user can decide what device serves it); an iPhone's place for it is an example, not the instruction.
 */
@Suppress("TooManyFunctions") // one function per line Settings words, kept together for the owner to read
internal object WifiLinkText {
    const val TITLE = "Adapter connection"
    const val HOTSPOT_BODY =
        "The hotspot's name and Wi-Fi password, as the device serving it shows them: a phone, the vehicle's own hotspot, or " +
            "another device. Only a hash of the password is sent."

    /** The iPhone's place for them: an example under [HOTSPOT_BODY], not the instruction. */
    const val HOTSPOT_EXAMPLE = "For example, an iPhone shows them in Settings › Personal Hotspot."
    const val BRIDGE_MISSING = "Without the USB bridge, the cluster and HUD show no turn icons."
    const val KEY_UNREADABLE = "This head unit can no longer read its Wi-Fi key. Send the hotspot again."
    const val REMOVE_TITLE = "Remove the Wi-Fi link"
    const val REMOVE_ACTION = "Remove"
    const val REMOVE_SUBTITLE = "The adapter stops joining the hotspot, and Carlink uses USB."
    const val REMOVE_DIALOG_TITLE = "Remove the Wi-Fi link?"

    /**
     * Under Remove, and Remove's question, while the adapter has no link and the set-up is kept here for Wi-Fi chosen again
     * (the owner, 1 Dec, A3): what Remove then forgets.
     */
    const val REMEMBERED_REMOVE = "Carlink forgets the Wi-Fi set-up it keeps for when Wi-Fi is chosen again."

    /**
     * After Carlink sent the kept set-up to the adapter again by itself, with Wi-Fi chosen again (A3), and the adapter took it:
     * the one line that says so, then what moves the session, which stays on USB, to Wi-Fi. Where Wi-Fi chosen again restarts
     * CarPlay on it by itself ([LinkRestart.chosen]), where that stands in place of the second sentence ([restoredLine]).
     */
    const val RESTORED_BASE = "Wi-Fi set up again as it was."
    const val RESTORED = "$RESTORED_BASE ${RouteText.STAYS_ON_USB}"

    /**
     * The line under the mode's set-up: the outcome of the driver's last set-up or Remove ([outcome]), else, once Carlink
     * sent the kept set-up again by itself in this session ([restored]) and it stands, [restoredLine] by where Carlink's own
     * restart stands ([restart]).
     */
    fun setUpOutcome(
        outcome: String?,
        restored: Boolean,
        s: WifiLinkSettings,
        restart: LinkRestart.Status? = null,
    ): String? = outcome ?: restoredLine(restart, s.linkedMode).takeIf { restored && s.setUp }

    /** [RESTORED], or, while Carlink restarts CarPlay on the link by itself or waits to ([restart]), where that stands. */
    fun restoredLine(
        restart: LinkRestart.Status?,
        mode: LinkMode?,
    ): String = RouteText.restartLine(restart, mode)?.let { "$RESTORED_BASE $it" } ?: RESTORED

    /**
     * Under the choice: with a session up, the road it uses and why that isn't the one chosen ([RouteText.rowLine], the
     * session's own road, not the setting's; [usbOnly]: the adapter's own word that its Wi-Fi link is off while USB is in
     * use; [offLink]: the head unit is off the link's network); with none, how Carlink will reach the adapter, and with Wi-Fi
     * chosen but not set up on this head unit, that it uses USB meanwhile and the step to take below, or, its set-up kept here
     * while the adapter has none (A3), that Carlink sets it up again by itself.
     */
    @Suppress("LongParameterList") // the settings, the session, then what Settings polls of the adapter, the head unit and the restart
    fun connectionLine(
        s: WifiLinkSettings,
        session: SessionRoute?,
        bridgeInstalled: Boolean = true,
        usbOnly: Boolean? = null,
        offLink: Boolean = false,
        restart: LinkRestart.Status? = null,
        restartsOnWifi: Boolean = false,
    ): String {
        if (session != null) return RouteText.rowLine(s, session, bridgeInstalled, usbOnly, offLink, restart, restartsOnWifi)
        return when {
            // Not "Android asks once": Android keeps the OK for that plug-in of the adapter only, and may ask again after a
            // replug or an adapter restart (docs/ANDROID_AND_AAOS.md).
            s.link == AdapterLink.USB_DIRECT -> "Carlink opens the adapter itself. Allow USB access when Android asks."
            s.link == AdapterLink.USB_BRIDGE && bridgeInstalled -> "Through the Carlink USB bridge app."
            s.link == AdapterLink.USB_BRIDGE -> "The bridge app isn't installed: Carlink asks Android for the adapter itself."
            s.remembered -> RouteText.rememberedLine()
            !s.setUp -> RouteText.notSetUpLine(s, unreadable = s.keyUnreadable)
            s.hotspotLink -> "Over the hotspot \"${s.ssid}\"."
            s.apName.isNotEmpty() -> "This head unit joins the adapter's Wi-Fi, \"${s.apName}\"."
            else -> "This head unit joins the adapter's Wi-Fi."
        }
    }

    /**
     * What stands in a send's way on the session's side: none, no session, an adapter without the link, or one whose radio
     * can't join a hotspot ([info] "unsupported").
     */
    fun blocked(
        wifiLinkSupported: Boolean?,
        info: WifiLinkInfo? = null,
    ): WifiLinkSetup.Sent? =
        when {
            wifiLinkSupported == null -> WifiLinkSetup.Sent.NO_SESSION
            !wifiLinkSupported -> WifiLinkSetup.Sent.NOT_SUPPORTED
            info?.state == WifiLinkInfo.State.UNSUPPORTED -> WifiLinkSetup.Sent.NO_STATION
            else -> null
        }

    /**
     * The lines under Send: what the adapter says of its Wi-Fi ([info], null with no session), a channel mismatch, a key
     * this head unit can't read, a hotspot the head unit is on ([onNetwork], its name when Android lets Carlink read it) that
     * the adapter was sent with the other apostrophe ([LinkNetwork.apostropheOnly]), why the hotspot link's last look found
     * nothing ([miss], cause by cause), and the turn icons a missing bridge costs. A USB-only start the adapter reports is
     * said with the road, above ([RouteText.USB_IN_USE]).
     */
    @Suppress("LongParameterList") // one source per line
    fun stateLines(
        s: WifiLinkSettings,
        info: WifiLinkInfo?,
        miss: SessionRoute.WifiSkip?,
        linkedOver: ConnectOrder.Route?,
        bridgeInstalled: Boolean,
        onNetwork: String? = null,
    ): List<String> =
        buildList {
            info?.let { add(infoLine(it, s.hotspotLink)) }
            info?.let(::channelLine)?.let(::add)
            if (s.keyUnreadable) add(KEY_UNREADABLE)
            if (linkedOver != ConnectOrder.Route.WIFI && LinkNetwork.apostropheOnly(s, onNetwork)) {
                add("This head unit is on \"$onNetwork\", but the adapter was sent \"${s.ssid}\": the apostrophes differ, so it can't join. Send the hotspot again.")
            }
            if (s.hotspotLink && linkedOver != ConnectOrder.Route.WIFI) miss?.let(::missLine)?.let(::add)
            if (!bridgeInstalled) add(BRIDGE_MISSING)
        }

    /**
     * Under the name when it has an apostrophe: the field writes it in the form sent
     * ([com.carlink.ocbm.WifiLinkProvisioning.hotspotName]), the hotspot's own when this head unit is on it or sees it, else
     * the iPhone's.
     */
    const val APOSTROPHE_NOTE =
        "An apostrophe is written the way the hotspot's name has it (\u2019 or ') when this head unit is on the hotspot or " +
            "sees it, otherwise the way an iPhone's name has it (\u2019)."

    /**
     * The line after a send: the hotspot dialog's answer, and under the panel's row while it stands; for what stands in a
     * send's way, the row's line ([HotspotPickerText.summaryLine]). [leftAp]: the adapter's own Wi-Fi the head unit joined for the AP link this send
     * replaced (its name, or empty when the adapter never named it), null for no such switch; the car's Wi-Fi settings
     * should forget it, or the head unit may join it rather than the hotspot, where the adapter no longer listens. Taken
     * over a session on USB, that the session stays there and what gets Wi-Fi back: Reset connection, after joining the
     * hotspot when the head unit is off it ([offHotspot]: on no Wi-Fi network or another; [LinkNetwork.offHotspot]).
     */
    fun sentLine(
        sent: WifiLinkSetup.Sent,
        ssid: String,
        leftAp: String? = null,
        offHotspot: Boolean = true,
    ): String =
        when (sent) {
            WifiLinkSetup.Sent.SENT ->
                "Sent. The adapter joins \"$ssid\".${LinkModeText.forgetAp(leftAp)} " +
                    if (offHotspot) RouteText.STAYS_ON_USB_JOIN_HOTSPOT else RouteText.STAYS_ON_USB
            WifiLinkSetup.Sent.SENT_RECONNECTING -> "Sent. The adapter joins \"$ssid\", and Carlink reconnects there.${LinkModeText.forgetAp(leftAp)}"
            WifiLinkSetup.Sent.NO_SESSION -> "Connect to the adapter first."
            WifiLinkSetup.Sent.NOT_SUPPORTED -> "This adapter's firmware has no Wi-Fi link. Update it first."
            WifiLinkSetup.Sent.REFUSED -> "The adapter refused these settings."
            WifiLinkSetup.Sent.NO_ANSWER -> "The adapter didn't answer. Try again."
            WifiLinkSetup.Sent.BUSY -> "Already sending."
            WifiLinkSetup.Sent.KEY_STORE -> "This head unit couldn't read or keep its Wi-Fi key just now. Try again."
            WifiLinkSetup.Sent.NO_STATION -> "This adapter's radio can't join a hotspot beside its own Wi-Fi, so it has no Wi-Fi link. Use USB."
            WifiLinkSetup.Sent.MODE_NOT_SUPPORTED -> "This adapter's firmware doesn't support the hotspot link. Update it, or use the adapter's Wi-Fi."
        }

    /**
     * A send's outcome ([answer]: the adapter's answer and what Carlink did about the session), for the dialog's answer and
     * the line under the row. Taken over USB with Carlink restarting CarPlay by itself, now or once the head unit joins the
     * hotspot ([LinkRestart.Outcome.automatic]): where that stands, in place of what sent the driver to Reset connection
     * ([RouteText.restartLine]); the words by hand once a wait ended with no restart; and once it is over, the send alone.
     * Otherwise [sentLine]'s one line, as before.
     */
    fun sentOutcome(
        answer: LinkRestart.Answer,
        ssid: String,
        leftAp: String? = null,
        offHotspot: Boolean = true,
    ): SetUpOutcome {
        if (answer.sent != WifiLinkSetup.Sent.SENT || !answer.restart.automatic) return SetUpOutcome.of(sentLine(answer.sent, ssid, leftAp, offHotspot))
        val sent = "Sent. The adapter joins \"$ssid\".${LinkModeText.forgetAp(leftAp)}"
        return SetUpOutcome { status, offLink ->
            when (status) {
                null -> sent
                LinkRestart.Status.BY_HAND -> sentLine(answer.sent, ssid, leftAp, offLink)
                else -> "$sent ${RouteText.restartLine(status, LinkMode.HOTSPOT)}"
            }
        }
    }

    const val SETUP_NETWORK_TITLE = "Set up over the adapter's Wi-Fi"

    /** Which adapters offer the set-up network (the adapter side, 24 Nov night): a never-used one, or one reset by a stick. */
    const val USED_ADAPTER =
        "An adapter that has been used before doesn't offer it; to set one up again, power it up with a USB stick in it " +
            "that holds an empty file named OCBM_WIFI_RESET."

    /**
     * The set-up over the adapter's own set-up network (M3): for a head unit with no other way to the adapter. [phase]
     * and [result]: where the last run stands.
     */
    fun setupNetworkLine(
        phase: SetupOverNetwork.Phase,
        result: SetupOverNetwork.Result?,
        ssid: String,
    ): String =
        when {
            phase == SetupOverNetwork.Phase.JOINING -> "Joining the adapter's set-up Wi-Fi. Pick ${OcbsSetup.SSID_PREFIX}... if Android asks."
            phase == SetupOverNetwork.Phase.EXCHANGING -> "Sending the hotspot to the adapter..."
            phase == SetupOverNetwork.Phase.CONFIRMING -> "Compare the code with the adapter's Bluetooth name."
            result == null -> "No other way to the adapter? A new adapter, never used, offers its own Wi-Fi, ${OcbsSetup.SSID_PREFIX}..., for 10 minutes after power-up."
            else -> setupNetworkResult(result, ssid)
        }

    fun setupNetworkResult(
        r: SetupOverNetwork.Result,
        ssid: String,
    ): String =
        when (r) {
            SetupOverNetwork.Result.SENT -> "Sent. The adapter joins \"$ssid\", and Carlink finds it there."
            SetupOverNetwork.Result.NOT_JOINED ->
                "No set-up Wi-Fi was joined. If the adapter offers ${OcbsSetup.SSID_PREFIX}..., join it in the car's Wi-Fi settings " +
                    "(password ${OcbsSetup.PASSPHRASE}), then tap Set up again. $USED_ADAPTER"
            SetupOverNetwork.Result.NO_ADAPTER -> "No adapter answered on a set-up Wi-Fi. $USED_ADAPTER"
            SetupOverNetwork.Result.NOT_SUPPORTED -> sentLine(WifiLinkSetup.Sent.NOT_SUPPORTED, ssid)
            SetupOverNetwork.Result.REFUSED -> sentLine(WifiLinkSetup.Sent.REFUSED, ssid)
            SetupOverNetwork.Result.NO_ANSWER -> sentLine(WifiLinkSetup.Sent.NO_ANSWER, ssid)
            SetupOverNetwork.Result.BUSY -> sentLine(WifiLinkSetup.Sent.BUSY, ssid)
            SetupOverNetwork.Result.KEY_STORE -> sentLine(WifiLinkSetup.Sent.KEY_STORE, ssid)
            SetupOverNetwork.Result.NOT_CONFIRMED -> "No answer in time, so nothing was sent. $SET_UP_AGAIN"
            SetupOverNetwork.Result.NO_MATCH -> "Nothing was sent: another adapter or network answered. Try again closer to your adapter."
            SetupOverNetwork.Result.LINK_LOST -> "The link to the adapter dropped, so nothing was sent. $SET_UP_AGAIN"
            SetupOverNetwork.Result.MODE_NOT_SUPPORTED -> sentLine(WifiLinkSetup.Sent.MODE_NOT_SUPPORTED, ssid)
        }

    private const val SET_UP_AGAIN = "Tap Set up again within 10 minutes of the adapter's power-up."

    /** The set-up's one question (the plan's ADDENDUM 5): the code, shown large under [codeText], and its two answers. */
    const val CODE_TITLE = "Is this your adapter?"
    const val CODE_MATCH = "They match"
    const val CODE_NO_MATCH = "They don't match"

    /**
     * Where the driver checks the code, that a phone's list can lag, and, when Android won't name the network Carlink joined
     * ([networkName] null), the car's Wi-Fi settings too: one question, never a second.
     */
    fun codeText(
        code: String,
        networkName: String?,
    ): String =
        "The adapter's Bluetooth name now reads \"${OcbsSetup.CODE_NAME_PREFIX}$code\" in your iPhone's Bluetooth list, or the car's. " +
            "Your iPhone's list can take a moment to show the new name." +
            if (networkName != null) {
                ""
            } else {
                " Android won't let Carlink read the Wi-Fi network's name here, so check too that the car's Wi-Fi settings show " +
                    "${OcbsSetup.SSID_PREFIX}... as connected."
            }

    /**
     * What the adapter says of its Wi-Fi link (MGMT_INFO), in the hotspot link's words. An adapter on the AP link says so
     * (Send moves it to the hotspot); one with no link while this head unit is set up for the hotspot ([setUp]) asks for
     * the hotspot again: round 2's firmware removed a hotspot link at its start (notes/ocbm.md, ROUND 3 CONTRACT).
     */
    fun infoLine(
        info: WifiLinkInfo,
        setUp: Boolean = false,
    ): String =
        when {
            info.mode == WifiLinkInfo.Mode.AP -> "The adapter is set up for its own Wi-Fi. Send moves it to the hotspot."
            info.mode == WifiLinkInfo.Mode.UNKNOWN -> UNKNOWN_STATE
            info.state == WifiLinkInfo.State.OFF && setUp -> "The adapter has no Wi-Fi link. Send the hotspot again."
            else ->
                when (info.state) {
                    WifiLinkInfo.State.OFF -> "The adapter has no Wi-Fi link."
                    WifiLinkInfo.State.JOINING -> "The adapter is looking for the hotspot."
                    WifiLinkInfo.State.JOINED -> "The adapter is on the hotspot."
                    WifiLinkInfo.State.UP -> "The adapter's Wi-Fi is up."
                    WifiLinkInfo.State.LINKED -> "The adapter is connected to Carlink over the hotspot."
                    WifiLinkInfo.State.UNSUPPORTED -> "No Wi-Fi link on this adapter's radio: it can't join a hotspot beside its own Wi-Fi."
                    WifiLinkInfo.State.UNKNOWN -> UNKNOWN_STATE
                }
        }

    private const val UNKNOWN_STATE = "The adapter's Wi-Fi state is new to this Carlink."

    /** One line when the hotspot and the adapter's own Wi-Fi are on different channels; null when they aren't. */
    fun channelLine(info: WifiLinkInfo): String? =
        if (!info.channelsDiffer) {
            null
        } else {
            "The hotspot is on channel ${info.channel}, the adapter's own Wi-Fi on ${info.apChannel}. One radio serves both, so CarPlay may slow down."
        }

    /**
     * Why the hotspot link's last look found nothing, cause by cause ([SessionRoute.missOf]); null for a cause that isn't a
     * look's. The head unit has to be on the hotspot itself: on the adapter's own Wi-Fi (a network it joined for the AP link)
     * it finds nothing, since the adapter listens on the hotspot only.
     */
    fun missLine(cause: SessionRoute.WifiSkip): String? =
        when (cause) {
            SessionRoute.WifiSkip.NO_WIFI -> "Last look: this head unit was on no Wi-Fi network. Join the hotspot in the car's Wi-Fi settings."
            SessionRoute.WifiSkip.NOT_ON_LINK_NETWORK ->
                "Last look: this head unit was on another Wi-Fi network, not the hotspot. Join the hotspot in the car's Wi-Fi settings."
            SessionRoute.WifiSkip.NOT_FOUND ->
                "Last look: the adapter didn't answer on Wi-Fi. Check that the head unit is on the hotspot, not on the adapter's own Wi-Fi."
            SessionRoute.WifiSkip.DOOR_CLOSED -> "Last look: $DOOR_CLOSED_LOOK"
            SessionRoute.WifiSkip.KEY_REFUSED -> "Last look: the adapter refused this head unit's key. Send the hotspot again."
            else -> null
        }

    /** The adapter answered with its Wi-Fi door shut (ECONNREFUSED): both modes' last look says it so. */
    const val DOOR_CLOSED_LOOK = "the adapter is there, but its Wi-Fi link is off: USB was used in this adapter start. ${RouteText.WIFI_BACK}"

    /**
     * Under Remove while the adapter still holds a Wi-Fi link this head unit has no key for ([strayLink]): a Remove made with
     * no session reached only this head unit ([WifiLinkSetup.Removed.HERE_ONLY], whose line says the adapter keeps its link
     * until it is removed while connected), or another head unit set the adapter up. Remove now reaches the adapter.
     */
    const val STRAY_LINK =
        "The adapter still has a Wi-Fi link from an earlier set-up, which this head unit doesn't hold: Remove takes it off the " +
            "adapter, and a new set-up replaces it."

    /** Remove's question for that link ([STRAY_LINK]): the session that reaches the adapter is on USB, as there is no key here. */
    const val STRAY_REMOVE_DIALOG = "The adapter forgets the Wi-Fi link it still has, and Carlink keeps using USB."

    /** A session is up, its adapter's word on its Wi-Fi is [info] (null with none), and it holds a link with no key here. */
    fun strayLink(
        s: WifiLinkSettings,
        info: WifiLinkInfo?,
    ): Boolean = !s.keyStored && info?.holdsLink == true

    /**
     * There is something for Remove to remove (the owner, 1 Dec, A4): a link this head unit holds, set up or kept for USB
     * (a key here, readable or not), or ([stray]) one the adapter still has with no key here. Without, Remove is greyed out.
     */
    fun removable(
        s: WifiLinkSettings,
        stray: Boolean,
    ): Boolean = s.keyStored || stray

    /**
     * Under Remove: the link set up here, of its mode, the set-up kept here while the adapter has none (A3), or ([stray]) the
     * one the adapter still has with no key here; with nothing to remove, what Remove does in the mode chosen.
     */
    fun removeSubtitle(
        s: WifiLinkSettings,
        stray: Boolean,
    ): String =
        when {
            stray -> STRAY_LINK
            s.remembered -> REMEMBERED_REMOVE
            (s.mode ?: s.modeChoice) == LinkMode.AP -> ApLinkText.REMOVE_SUBTITLE
            else -> REMOVE_SUBTITLE
        }

    fun removedLine(r: WifiLinkSetup.Removed): String =
        when (r) {
            WifiLinkSetup.Removed.REMOVED -> "Removed. Carlink uses USB."
            WifiLinkSetup.Removed.HERE_ONLY -> "Removed here. The adapter keeps its Wi-Fi link until it is removed while connected."
            WifiLinkSetup.Removed.ADAPTER_KEPT -> "Removed here, but the adapter kept its own."
        }

    /**
     * Remove's question. Without the bridge the USB after it is Carlink's own, Android's to allow: USB bridge with none
     * installed asks Android for the adapter, as USB direct does ([ConnectOrder.routes]).
     */
    fun removeDialogText(
        ssid: String,
        bridgeInstalled: Boolean,
    ): String =
        "The adapter stops joining \"$ssid\", and Carlink connects over USB." +
            if (bridgeInstalled) "" else " This head unit has no USB bridge, so Carlink opens the adapter itself: allow USB access if Android asks."
}

/**
 * The driver's last set-up or Remove as the line under the mode's set-up says it ([line]). A set-up after which Carlink
 * restarts CarPlay by itself ([LinkRestart]) words where that stands: by its status ([LinkRestart.status]), and once a wait
 * ended with no restart, by whether the head unit is off the link's network now ([line]'s offLink). Any other has one line
 * ([of]). Nothing of a network's name in [toString].
 */
internal class SetUpOutcome(
    private val words: (status: LinkRestart.Status?, offLink: Boolean) -> String,
) {
    fun line(
        status: LinkRestart.Status?,
        offLink: Boolean = false,
    ): String = words(status, offLink)

    override fun toString(): String = "SetUpOutcome(not shown)"

    companion object {
        fun of(line: String): SetUpOutcome = SetUpOutcome { _, _ -> line }
    }
}
