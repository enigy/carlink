package com.carlink.ui.settings

import com.carlink.link.HotspotNetworks.Band
import com.carlink.link.HotspotNetworks.Entry
import com.carlink.link.HotspotNetworks.Name
import com.carlink.link.HotspotNetworks.Security
import com.carlink.ui.settings.HotspotDialogFlow.Outcome
import com.carlink.ui.settings.HotspotDialogFlow.Start
import com.carlink.ui.settings.HotspotDialogFlow.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The hotspot dialog's steps as plain logic (the owner, 30 Nov: the password in the picker's popup, not the panel): the list,
 * a network picked or typed, the send, its answer; Back, Cancel's close, the typed route and start, and the checks Send waits
 * for. Made-up names only.
 */
class HotspotDialogFlowTest {
    private val hotspot = Entry(Name.Text(HOTSPOT), setOf(Band.GHZ_2_4), -50, current = false)

    @Test
    fun `list, a network picked, its send and the answer - OK closes once the adapter took it`() {
        var step = HotspotDialogFlow.opening(Start.LIST)
        assertEquals(Step.List, step)
        step = HotspotDialogFlow.pick(hotspot)!!
        assertEquals(Step.Network(hotspot, fromList = true), step)
        val sending = HotspotDialogFlow.sending(step as Step.Network) as Step.Sending
        assertNull("nothing to go back to while it sends", HotspotDialogFlow.back(sending))
        val answered = HotspotDialogFlow.answered(sending, Outcome("Sent.", taken = true)) as Step.Answered
        assertTrue(answered.taken)
        assertEquals("Sent.", answered.line)
        assertNull("taken: OK alone, and it closes", HotspotDialogFlow.back(answered))
        assertFalse(HotspotDialogFlow.hasBack(answered))
    }

    @Test
    fun `an answer not taken goes back to its network, the network back to the list as it came, the list nowhere`() {
        val network = HotspotDialogFlow.pick(hotspot) as Step.Network
        val refused = HotspotDialogFlow.answered(Step.Sending(network), Outcome("The adapter refused these settings.", taken = false)) as Step.Answered
        assertEquals(network, HotspotDialogFlow.back(refused))
        assertEquals(Step.List, HotspotDialogFlow.back(network))
        assertNull("the list's way out is Cancel or OK", HotspotDialogFlow.back(Step.List))
    }

    @Test
    fun `a network the hotspot link can't take is no step - its security, no password, a name that isn't text`() {
        assertNull(HotspotDialogFlow.pick(hotspot.copy(security = Security.NOT_JOINABLE)))
        assertNull(HotspotDialogFlow.pick(hotspot.copy(security = Security.OPEN)))
        assertNull(HotspotDialogFlow.pick(hotspot.copy(name = Name.NotText("Test Caf�", "54657374204361669e"))))
        assertEquals("the adapter's own hotspot is a step like any", Step.Network(hotspot.copy(stored = true), true), HotspotDialogFlow.pick(hotspot.copy(stored = true)))
    }

    @Test
    fun `not listed - the name to type with Back to the list, and where there is no list the dialog opens there with no Back`() {
        val typed = HotspotDialogFlow.typeIt() as Step.Network
        assertNull(typed.picked)
        assertEquals(Step.List, HotspotDialogFlow.back(typed))
        val noList = HotspotDialogFlow.opening(Start.TYPED) as Step.Network
        assertNull(noList.picked)
        assertNull("nothing behind it: Cancel closes", HotspotDialogFlow.back(noList))
        assertFalse(HotspotDialogFlow.hasBack(noList))
    }

    @Test
    fun `a set-up over the adapter's set-up Wi-Fi hands over to its own row, and the dialog closes`() {
        val network = HotspotDialogFlow.opening(Start.TYPED) as Step.Network
        assertNull(HotspotDialogFlow.answered(Step.Sending(network), Outcome("", taken = false, handedOver = true)))
    }

    @Test
    fun `Send waits for a name and a password the hotspot link can take, in the panel's words`() {
        assertEquals("Enter the hotspot's name.", HotspotDialogFlow.problem("", PASSWORD))
        assertEquals("Hotspot passwords are 8 to 63 characters.", HotspotDialogFlow.problem(HOTSPOT, "short"))
        assertEquals("Hotspot passwords are 8 to 63 characters.", HotspotDialogFlow.problem(HOTSPOT, "x".repeat(64)))
        assertTrue(HotspotDialogFlow.problem(HOTSPOT, "pass–word")!!.startsWith("The password has a character"))
        assertEquals("That name is too long for a Wi-Fi network.", HotspotDialogFlow.problem("x".repeat(33), PASSWORD))
        assertNull(HotspotDialogFlow.problem(HOTSPOT, PASSWORD))
        assertNull("8 is enough", HotspotDialogFlow.problem(HOTSPOT, "12345678"))
    }

    @Test
    fun `no step or outcome says a name or the answer's line in its toString`() {
        val network = HotspotDialogFlow.pick(hotspot) as Step.Network
        val shown =
            listOf(
                network.toString(),
                Step.Sending(network).toString(),
                Step.Answered("Sent. The adapter joins \"$HOTSPOT\".", taken = true, network).toString(),
                Outcome("Sent. The adapter joins \"$HOTSPOT\".", taken = true).toString(),
            )
        for (s in shown) assertFalse(s, s.contains(HOTSPOT) || s.contains("joins"))
    }

    private companion object {
        const val HOTSPOT = "Test Hotspot"
        const val PASSWORD = "example-pass"
    }
}
