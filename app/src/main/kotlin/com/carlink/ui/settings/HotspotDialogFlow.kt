package com.carlink.ui.settings

import com.carlink.link.HotspotNetworks
import com.carlink.ocbm.WifiLinkProvisioning

/**
 * The hotspot dialog's steps (the owner, 30 Nov: "instead of the password picker being in the panel, let's bring it into the
 * wifi picker popup. So it flows more naturally"): the networks the adapter hears; one network to send, picked from them or
 * typed; the send; the adapter's answer. Plain Kotlin, for its tests: [HotspotDialog] draws the [Step] and moves by these.
 * Nothing here holds the password: the field's own state does, and it goes to the send and is cleared there. No [toString]
 * here shows a name or a line that holds one.
 */
internal object HotspotDialogFlow {
    /**
     * Where the dialog opens: the list, or the typed name where the adapter can't list networks (firmware without the scan,
     * or the set-up over its set-up Wi-Fi, with no session to ask).
     */
    enum class Start { LIST, TYPED }

    sealed interface Step {
        /** The networks the adapter hears: Refresh is here, which scans anyway where the adapter is busy. */
        data object List : Step

        /**
         * One hotspot to send: [picked] from the list, its name sent exactly as that network has it; or typed ([picked]
         * null), the name the driver's. [fromList]: Back returns to the list, as it was.
         */
        data class Network(
            val picked: HotspotNetworks.Entry?,
            val fromList: Boolean,
        ) : Step

        /** Sent: the adapter's answer is awaited, and nothing can be tapped. */
        data class Sending(
            val network: Network,
        ) : Step

        /** The answer in words ([line]); [taken]: the adapter took the hotspot. OK closes; one not taken has Back to [network]. */
        class Answered(
            val line: String,
            val taken: Boolean,
            val network: Network,
        ) : Step {
            override fun toString(): String = "Answered(taken=$taken, $network)"
        }
    }

    /**
     * What a send came to: its [line] (what happens next, or why not), whether the adapter [taken] it, and [handedOver]: the
     * set-up over the adapter's set-up Wi-Fi goes on by itself, its own row saying how, and the dialog closes at once.
     */
    class Outcome(
        val line: String,
        val taken: Boolean,
        val handedOver: Boolean = false,
    ) {
        override fun toString(): String = "Outcome(taken=$taken, handedOver=$handedOver)"
    }

    fun opening(start: Start): Step = if (start == Start.LIST) Step.List else Step.Network(null, fromList = false)

    /** A network tapped in the list: its step, or null for one the hotspot link can't take (dimmed, no tap). */
    fun pick(entry: HotspotNetworks.Entry): Step? = if (entry.offered) Step.Network(entry, fromList = true) else null

    /** "Not listed? Type its name.": the typed step, Back to the list. */
    fun typeIt(): Step = Step.Network(null, fromList = true)

    /** Back from [step]: a network to the list it came from, an answer not taken to its network again; null when there is none. */
    fun back(step: Step): Step? =
        when (step) {
            is Step.Network -> Step.List.takeIf { step.fromList }
            is Step.Answered -> step.network.takeUnless { step.taken }
            Step.List, is Step.Sending -> null
        }

    /** Send pressed on [network], its name and password fit ([problem]): the answer is awaited. */
    fun sending(network: Step.Network): Step = Step.Sending(network)

    /** The send's [outcome]: its answer, or null when the dialog closes (a set-up handed over to its own row). */
    fun answered(
        sending: Step.Sending,
        outcome: Outcome,
    ): Step? = if (outcome.handedOver) null else Step.Answered(outcome.line, outcome.taken, sending.network)

    /** Back is offered there. */
    fun hasBack(step: Step): Boolean = back(step) != null

    /** Why Send waits, in Settings' words: the name's or the password's problem ([WifiLinkProvisioning.problem]); null when it may go. */
    fun problem(
        name: String,
        password: String,
    ): String? = WifiLinkProvisioning.problem(name, password)
}
