package com.carlink.ui.settings

import com.carlink.link.ApBand
import com.carlink.link.ConnectOrder
import com.carlink.link.LinkMode
import com.carlink.link.LinkRestart
import com.carlink.link.SessionRoute
import com.carlink.link.SetupOverNetwork
import com.carlink.link.WifiLinkSettings
import com.carlink.link.WifiLinkSetup
import com.carlink.ocbm.WifiLinkInfo

/**
 * The AP link's words in Settings › Adapter Config › Adapter connection ([WifiLinkGroup]): the head unit joins the
 * adapter's own Wi-Fi (the plan's ADDENDUM 24). Its band's are [ApBandText]'s; the words shared with the other choices and
 * the hotspot link's are [WifiLinkText]'s, the mode choice's [LinkModeText]'s.
 */
internal object ApLinkText {
    /** Said plainly (ADDENDUM 24): the head unit's internet doesn't come over this network. */
    const val NO_INTERNET = "The head unit has no internet over this network."
    const val SET_UP_TITLE = "Set up the adapter's Wi-Fi"
    const val SET_UP_AGAIN_TITLE = "Set up again"
    const val SET_UP_ACTION = "Set up"
    const val SETTING_UP = "Setting up..."
    const val JOIN_TITLE = "Join the adapter's Wi-Fi"
    const val NETWORK_LABEL = "Network"
    const val PASSWORD_LABEL = "Password"

    /** The steps to join it, short and in order: the manual way, which always works (ADDENDUM 24 item 7). */
    val JOIN_STEPS =
        listOf(
            "1. Open the car's Wi-Fi settings.",
            "2. Join this network with this password.",
            "3. Come back to Carlink: it finds the adapter there by itself.",
        )
    const val OPEN_WIFI_SETTINGS = "Open Wi-Fi settings"
    const val NO_WIFI_SETTINGS = "Carlink can't open the Wi-Fi settings here. Open them from the car's own Settings."
    const val PASSWORD_WHILE_PARKED = "Shown while parked."
    const val PASSWORD_NOT_KEPT = "Not kept on this head unit. Tap Set up again to see it."
    const val PASSWORD_NONE = "None: the network is open."
    const val NOT_NAMED = "The adapter didn't name its Wi-Fi. Update its firmware, then tap Set up again."
    const val KEY_UNREADABLE = "This head unit can no longer read its Wi-Fi key. Tap Set up again."
    const val REMOVE_SUBTITLE = "The adapter's Wi-Fi goes back to how it was, and Carlink uses USB."

    /** Why Set up waits: no band is picked for a new set-up (the owner, 28 Nov), and the band row is above it. */
    const val PICK_BAND = "Pick a band above first."
    private const val UNKNOWN_STATE = "The adapter's Wi-Fi state is new to this Carlink."

    /** What stands in the set-up's way on the session's side: none, no session, or an adapter without the link. */
    fun blocked(wifiLinkSupported: Boolean?): WifiLinkSetup.Sent? =
        when (wifiLinkSupported) {
            null -> WifiLinkSetup.Sent.NO_SESSION
            false -> WifiLinkSetup.Sent.NOT_SUPPORTED
            true -> null
        }

    /**
     * The set-up row's line before a set-up: what stands in the way (the session, parked, or no band chosen yet:
     * [bandChosen] false), or what it does, and where Carlink then restarts CarPlay on the link by itself ([restarts]: a
     * session on USB, no phone call, parked; [LinkRestart.restartsAfterSetUp]) that it does.
     */
    fun readyLine(
        blocked: WifiLinkSetup.Sent?,
        parked: Boolean,
        bandChosen: Boolean = true,
        restarts: Boolean = false,
    ): String =
        when {
            blocked != null -> sentLine(blocked, null)
            !parked -> "While parked."
            !bandChosen -> PICK_BAND
            restarts -> "Sends this head unit's key, and shows the adapter's Wi-Fi name and password. ${RouteText.RESTARTS_AFTER}"
            else -> "Sends this head unit's key, and shows the adapter's Wi-Fi name and password."
        }

    /**
     * What a set-up is about to change, worked out before it is sent: [fromHotspot], the hotspot link it replaces (the head
     * unit may stay on the hotspot, which keeps its internet: the car's Wi-Fi settings should forget it); [movesTo], the
     * band the adapter's Wi-Fi leaves the one it runs for (a change within the AP link, on the adapter's 3-minute trial;
     * a move from the hotspot is not on trial: notes/ocbm.md, ROUND 3 CONTRACT, "Mode changes").
     */
    data class Change(
        val fromHotspot: Boolean = false,
        val movesTo: ApBand? = null,
    )

    /**
     * The set-up row's line after a set-up. [info]: what the adapter says of its Wi-Fi; one that names no mode is from
     * before ADDENDUM 24, and refuses this set-up. Otherwise a refusal may pass: the adapter refuses while it can't yet
     * say its Wi-Fi's name and password (notes/ocbm.md, ADDENDUM 24), so a try a moment later can work.
     */
    fun sentLine(
        sent: WifiLinkSetup.Sent,
        info: WifiLinkInfo?,
        change: Change = Change(),
    ): String =
        when (sent) {
            WifiLinkSetup.Sent.SENT, WifiLinkSetup.Sent.SENT_RECONNECTING -> setUpLine(sent == WifiLinkSetup.Sent.SENT_RECONNECTING, change)
            WifiLinkSetup.Sent.REFUSED ->
                if (info != null && info.mode == null) {
                    "The adapter refused: its firmware predates its own Wi-Fi link. Update it first."
                } else {
                    "The adapter refused. Try again in a moment."
                }
            WifiLinkSetup.Sent.BUSY -> "Already setting up."
            WifiLinkSetup.Sent.MODE_NOT_SUPPORTED -> "This adapter's firmware doesn't support its own Wi-Fi link. Update it, or use a hotspot."
            else -> WifiLinkText.sentLine(sent, "")
        }

    /**
     * A set-up the adapter took, over the Wi-Fi link ([overWifi]) or another road, and what it changed. Over a session on USB,
     * that the session stays there and what gets Wi-Fi back ([RouteText.STAYS_ON_USB_JOIN_ADAPTER_WIFI]; the emulator, 30 Nov).
     */
    private fun setUpLine(
        overWifi: Boolean,
        change: Change,
    ): String {
        val to = change.movesTo
        return when {
            to != null && overWifi -> "Set up. The adapter restarts its Wi-Fi on ${to.label}, and Carlink reconnects by itself. ${ApBandText.trialLine(to)}"
            to != null ->
                "Set up. To keep ${to.label}, Carlink has to reach the adapter over Wi-Fi within ${ApBandText.TRIAL_MINUTES} minutes: tap " +
                    "Reset connection in Troubleshoot. Otherwise its Wi-Fi goes back to ${to.other.label} by itself."
            change.fromHotspot ->
                "Set up. Now join the adapter's Wi-Fi in the car's Wi-Fi settings, and forget the hotspot there, or the head unit " +
                    "may stay on it." + if (overWifi) "" else " This session stays on USB; Reset connection then gets Wi-Fi back."
            overWifi -> "Set up. If the adapter restarts its Wi-Fi, Carlink reconnects by itself."
            else -> "Set up. ${RouteText.STAYS_ON_USB_JOIN_ADAPTER_WIFI}"
        }
    }

    /**
     * A set-up's outcome ([answer]: the adapter's answer and what Carlink did about the session), for the line under the row.
     * Taken over USB with Carlink restarting CarPlay by itself, now or once the head unit joins the adapter's Wi-Fi
     * ([LinkRestart.Outcome.automatic]): where that stands ([restartingLine]), with the words by hand once a wait ended with
     * no restart. Otherwise [sentLine]'s one line, as before.
     */
    fun sentOutcome(
        answer: LinkRestart.Answer,
        info: WifiLinkInfo?,
        change: Change = Change(),
    ): SetUpOutcome {
        val byHand = sentLine(answer.sent, info, change)
        if (answer.sent != WifiLinkSetup.Sent.SENT || !answer.restart.automatic) return SetUpOutcome.of(byHand)
        return SetUpOutcome { status, _ -> if (status == LinkRestart.Status.BY_HAND) byHand else restartingLine(change, status) }
    }

    /**
     * A set-up taken over USB after which Carlink restarts CarPlay by itself, by where that stands ([status]: the wait for
     * the head unit to join the adapter's Wi-Fi, the restart, or null once it is over) and what the set-up changed: a band
     * moved keeps its trial's words, a move from the hotspot the hotspot to forget.
     */
    private fun restartingLine(
        change: Change,
        status: LinkRestart.Status?,
    ): String {
        val to = change.movesTo
        val restart = RouteText.restartLine(status, LinkMode.AP)
        return when {
            to != null -> listOfNotNull("Set up.", restart, ApBandText.trialLine(to)).joinToString(" ")
            change.fromHotspot && status == LinkRestart.Status.AFTER_JOIN ->
                "Set up. Now join the adapter's Wi-Fi in the car's Wi-Fi settings, and forget the hotspot there, or the head unit " +
                    "may stay on it. ${RouteText.RESTARTS_BY_ITSELF}"
            change.fromHotspot -> listOfNotNull("Set up. Forget the hotspot in the car's Wi-Fi settings, or the head unit may stay on it.", restart).joinToString(" ")
            else -> listOfNotNull("Set up.", restart).joinToString(" ")
        }
    }

    /**
     * The lines under the set-up: what the adapter says of its Wi-Fi ([info], null with no session) and a band change it has
     * on trial, a key this head unit can't read, why the last look found nothing ([miss], cause by cause), and the turn icons
     * a missing bridge costs. A USB-only start the adapter reports is said with the road, above ([RouteText.USB_IN_USE]).
     */
    fun stateLines(
        s: WifiLinkSettings,
        info: WifiLinkInfo?,
        miss: SessionRoute.WifiSkip?,
        linkedOver: ConnectOrder.Route?,
        bridgeInstalled: Boolean,
    ): List<String> =
        buildList {
            info?.let { add(infoLine(it, s.apLink)) }
            info?.let(ApBandText::pendingLine)?.let(::add)
            if (s.keyUnreadable) add(KEY_UNREADABLE)
            if (s.apLink && linkedOver != ConnectOrder.Route.WIFI) miss?.let(::missLine)?.let(::add)
            if (!bridgeInstalled) add(WifiLinkText.BRIDGE_MISSING)
        }

    /**
     * What the adapter says of its Wi-Fi link (MGMT_INFO), in the AP link's words. One with no link while this head unit is
     * set up for the adapter's Wi-Fi ([setUp]) asks for a set-up again.
     */
    fun infoLine(
        info: WifiLinkInfo,
        setUp: Boolean = false,
    ): String =
        when {
            info.mode == null -> "This adapter's firmware predates its own Wi-Fi link. Update it first."
            info.mode == WifiLinkInfo.Mode.OFF && setUp -> "The adapter has no Wi-Fi link. Tap Set up again."
            info.mode == WifiLinkInfo.Mode.OFF -> "The adapter has no Wi-Fi link yet."
            info.mode == WifiLinkInfo.Mode.HOTSPOT -> "The adapter is set up for a hotspot. Tap Set up to move it to its own Wi-Fi."
            info.mode != WifiLinkInfo.Mode.AP -> UNKNOWN_STATE
            info.state == WifiLinkInfo.State.UP -> "The adapter's Wi-Fi is up${radioOf(info)}."
            info.state == WifiLinkInfo.State.LINKED -> "Carlink is connected over the adapter's Wi-Fi${radioOf(info)}."
            info.state == WifiLinkInfo.State.OFF -> "The adapter's Wi-Fi isn't up yet."
            else -> UNKNOWN_STATE
        }

    /** ": 2.4 GHz, channel 6", as much of it as the adapter said. */
    private fun radioOf(info: WifiLinkInfo): String {
        val parts = listOfNotNull(ApBand.ofCode(info.apBand)?.label, info.apChannel.takeIf { it > 0 }?.let { "channel $it" })
        return if (parts.isEmpty()) "" else ": ${parts.joinToString(", ")}"
    }

    /**
     * Why the last look on Wi-Fi found nothing, cause by cause ([SessionRoute.missOf]); null for a cause that isn't a look's.
     * The head unit has to be on the adapter's own Wi-Fi: on a hotspot, which Android may prefer for its internet, it finds
     * nothing.
     */
    fun missLine(cause: SessionRoute.WifiSkip): String? =
        when (cause) {
            SessionRoute.WifiSkip.NO_WIFI -> "Last look: this head unit was on no Wi-Fi network. Join the adapter's Wi-Fi in the car's Wi-Fi settings."
            SessionRoute.WifiSkip.NOT_ON_LINK_NETWORK ->
                "Last look: this head unit was on another Wi-Fi network, not the adapter's. Join the adapter's Wi-Fi in the car's Wi-Fi settings."
            SessionRoute.WifiSkip.NOT_FOUND -> "Last look: the adapter didn't answer. Check that the head unit is on the adapter's Wi-Fi, not a hotspot."
            SessionRoute.WifiSkip.DOOR_CLOSED -> "Last look: ${WifiLinkText.DOOR_CLOSED_LOOK}"
            SessionRoute.WifiSkip.KEY_REFUSED -> "Last look: the adapter refused this head unit's key. Tap Set up again."
            else -> null
        }

    /**
     * The set-up over the adapter's set-up network (M3): where the last run stands, and between runs, while no band is
     * chosen ([bandChosen] false), that its Set up waits for one.
     */
    fun setupNetworkLine(
        phase: SetupOverNetwork.Phase,
        result: SetupOverNetwork.Result?,
        bandChosen: Boolean = true,
    ): String {
        val line =
            when {
                phase == SetupOverNetwork.Phase.EXCHANGING -> "Setting up the adapter..."
                // A run starts by clearing its result, so this is the last run's.
                result == SetupOverNetwork.Result.SENT -> "Set up. Now join the adapter's Wi-Fi below."
                result == SetupOverNetwork.Result.MODE_NOT_SUPPORTED -> sentLine(WifiLinkSetup.Sent.MODE_NOT_SUPPORTED, null)
                else -> WifiLinkText.setupNetworkLine(phase, result, "")
            }
        val between = phase == SetupOverNetwork.Phase.IDLE || phase == SetupOverNetwork.Phase.DONE
        return if (between && !bandChosen) "$line $PICK_BAND" else line
    }

    /** Remove's question; without the bridge, as the hotspot link's says it ([WifiLinkText.removeDialogText]). */
    fun removeDialogText(
        s: WifiLinkSettings,
        bridgeInstalled: Boolean,
    ): String =
        "Carlink forgets the adapter's Wi-Fi and connects over USB, and the adapter's Wi-Fi goes back to how it was." +
            (if (bridgeInstalled) "" else " This head unit has no USB bridge, so Carlink opens the adapter itself: allow USB access if Android asks.") +
            if (s.apName.isEmpty()) "" else " You can also forget \"${s.apName}\" in the car's Wi-Fi settings."
}
