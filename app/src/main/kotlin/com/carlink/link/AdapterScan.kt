package com.carlink.link

import com.carlink.link.HotspotNetworks.Reply

/**
 * The hotspot picker's networks as the adapter's own station hears them (the owner, 30 Nov: "why not scan using the Adapter
 * itself? We don't need to ask for any additional permissions and we have more control over it"), asked over whatever
 * session Carlink has with the adapter, USB or Wi-Fi, as [WifiLinkSetup] sends the link. [last] is what the adapter can
 * give at once; [scan] is a full scan, which takes its one radio off CarPlay's channel for a few seconds, so only the
 * driver's Refresh asks for one. With no session there is nothing to ask ([Reply.NoSession]); firmware older than the
 * message never hears it ([Reply.NotSupported], from the session's word, before anything is sent); no answer is a failure.
 * The log says counts and outcomes, never a name ([HotspotNetworks.replyLine]).
 */
class AdapterScan(
    /** The live session with the adapter, or null with none. */
    private val session: () -> Session?,
    private val log: (String) -> Unit,
) : HotspotNetworks.Source {
    /** One live session with the adapter, as the scan needs it: the message itself, its bytes and its answer. */
    interface Session {
        /** The adapter's firmware lists the networks its station hears (its capability, from the session's handshake). */
        val takesScan: Boolean

        /** The adapter's answer ([full]: a full scan now, else its last look), or null with none. Blocking. */
        fun networks(full: Boolean): Reply?
    }

    override fun last(): Reply = ask(full = false)

    override fun scan(): Reply = ask(full = true)

    private fun ask(full: Boolean): Reply {
        val s = session() ?: return Reply.NoSession
        val reply = if (s.takesScan) s.networks(full) ?: Reply.Failed else Reply.NotSupported
        log(HotspotNetworks.replyLine(full, reply))
        return reply
    }
}
