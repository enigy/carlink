package com.carlink.link

import com.carlink.link.LinkRestart.Action
import com.carlink.link.LinkRestart.Outcome
import com.carlink.link.LinkRestart.Status
import com.carlink.link.WifiLinkSetup.Followed
import com.carlink.link.WifiLinkSetup.Sent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The manager's side of [LinkRestart], as CarlinkManager has it: the session up, the head unit's network, a call, parked, and
 * Reset connection's single flight (CleanSlateReset's claim), shared by Settings' row ([tapReset]) and the automatic reset.
 * The join wait's looks wait in [looks] for the test to run them ([look]). Wi-Fi chosen and set up is [wifiActive], or the
 * store's own word where [wifiActiveOf] gives it.
 */
internal class FakeRestartHost(
    private val wifiActiveOf: (() -> Boolean)? = null,
) : LinkRestart.Host {
    var session: Int? = 1
    var overWifi = false
    var wifiActive = true
    var offLink = false
    var callOn = false
    var parked = true

    /** Reset connection is claimed: asked, by anyone, and not over yet. */
    var claimed = false

    /** The resets [LinkRestart] started, and those Settings' row did. */
    var automatic = 0
    var byHand = 0
    private var done: (() -> Unit)? = null

    val looks = ArrayDeque<() -> Unit>()
    val lines = mutableListOf<String>()

    override fun session() = session

    override fun overWifi() = overWifi

    override fun wifiActive() = wifiActiveOf?.invoke() ?: wifiActive

    override fun offLink() = offLink

    override fun callOn() = callOn

    override fun parked() = parked

    override fun reset(done: () -> Unit): Boolean {
        if (claimed) return false
        claimed = true
        automatic++
        this.done = done
        return true
    }

    override fun after(
        ms: Long,
        block: () -> Unit,
    ) {
        assertEquals(LinkRestart.JOIN_LOOK_MS, ms)
        looks += block
    }

    override fun log(line: String) {
        lines += line
    }

    /** Settings' Reset connection: refused while one is claimed (the row is greyed out then), as CleanSlateReset refuses it. */
    fun tapReset(): Boolean {
        if (claimed) return false
        claimed = true
        byHand++
        return true
    }

    /** The join wait's next look. */
    fun look() = looks.removeFirst().invoke()

    /**
     * The claimed reset runs as CleanSlateReset's sequence does: its stop ends the session (the manager's linkEnded), the next
     * one comes up, and it is over.
     */
    fun resetRuns(restart: LinkRestart) {
        check(claimed) { "no reset was asked" }
        restart.sessionEnded()
        session = (session ?: 0) + 1
        claimed = false
        done?.invoke()
        done = null
    }
}

/**
 * Reset connection by itself after a Wi-Fi set-up of the driver's (the owner, 2 Dec: tapping it by hand after the send was
 * "very confusing and unintuitive"): once per driver action whose set-up the adapter took over USB, in either mode and for
 * Wi-Fi chosen again (A3); off the link's network, once the head unit joins it, the driver's step before the tap. Never for a
 * set-up not taken, over the Wi-Fi link, or sent again by Carlink itself (a session's start, the reset's own session); not
 * during a call or with the vehicle not known to be parked, where the way by hand stays; and Reset connection by hand works
 * throughout. Against [FakeRestartHost].
 */
class LinkRestartTest {
    private var now = 0L
    private val host = FakeRestartHost()
    private val restart = LinkRestart(host) { now }

    @Test
    fun `the driver's hotspot set-up taken over USB restarts the session once, at the answer`() {
        assertEquals(Outcome.RESET, restart.setUp(Action.HOTSPOT, Sent.SENT))
        assertEquals(1, host.automatic)
        assertEquals(Status.RESTARTING, restart.status.value)
        assertEquals(
            listOf("[WIFI] automatic reset: started, after the driver's hotspot set-up, which the adapter took over USB (Reset connection, once)"),
            host.lines,
        )
        host.resetRuns(restart)
        assertNull("over: nothing more to say", restart.status.value)
        // The reset's own session: Carlink following the road there restarts nothing.
        assertNull(restart.followed(Followed.RESENT))
        assertNull(restart.followed(Followed.NOTHING))
        assertEquals(1, host.automatic)
        assertTrue(host.looks.isEmpty())
    }

    @Test
    fun `the driver's set-up of the adapter's Wi-Fi taken over USB restarts the session once, at the answer`() {
        assertEquals(Outcome.RESET, restart.setUp(Action.AP, Sent.SENT))
        assertEquals(1, host.automatic)
        assertEquals(Status.RESTARTING, restart.status.value)
        assertTrue(host.lines.single(), host.lines.single().startsWith("[WIFI] automatic reset: started, after the driver's set-up of the adapter's Wi-Fi"))
        host.resetRuns(restart)
        assertNull(restart.followed(Followed.RESENT))
        assertEquals(1, host.automatic)
        assertNull(restart.status.value)
    }

    @Test
    fun `a set-up the adapter didn't take, or that never reached it, restarts nothing`() {
        val notTaken = Sent.entries - Sent.SENT - Sent.SENT_RECONNECTING
        assertTrue(notTaken.containsAll(listOf(Sent.REFUSED, Sent.NO_ANSWER, Sent.NO_SESSION)))
        for (sent in notTaken) {
            assertEquals("$sent", Outcome.NOT_TAKEN, restart.setUp(Action.HOTSPOT, sent))
            assertEquals("$sent", Outcome.NOT_TAKEN, restart.setUp(Action.AP, sent))
        }
        assertEquals(0, host.automatic)
        assertNull(restart.status.value)
        assertTrue(host.looks.isEmpty())
        assertEquals(
            "[WIFI] automatic reset: skipped after the driver's hotspot set-up: the adapter didn't take it (REFUSED)",
            host.lines.first { it.contains("REFUSED") },
        )
        assertEquals(notTaken.size * 2, host.lines.count { it.contains(": skipped after ") && it.contains("the adapter didn't take it") })
    }

    @Test
    fun `over the Wi-Fi link nothing is added - the adapter restarts that link itself, and Carlink reconnects`() {
        host.overWifi = true
        assertEquals(Outcome.NOT_NEEDED, restart.setUp(Action.HOTSPOT, Sent.SENT_RECONNECTING))
        assertEquals(Outcome.NOT_NEEDED, restart.setUp(Action.AP, Sent.SENT_RECONNECTING))
        assertEquals(0, host.automatic)
        assertNull(restart.status.value)
        assertEquals(2, host.lines.count { it.contains("not needed") && it.contains("it came over the Wi-Fi link") })
    }

    @Test
    fun `during a phone call nothing restarts, nothing is kept for after it, and Reset connection by hand stays the way`() {
        host.callOn = true
        val outcome = restart.setUp(Action.HOTSPOT, Sent.SENT)
        assertEquals(Outcome.CALL, outcome)
        // Not automatic: Settings words the send as before, with Reset connection's hint (WifiLinkTextTest, ApLinkTextTest).
        assertFalse(outcome.automatic)
        assertNull("nothing said of a restart", restart.status.value)
        assertEquals(0, host.automatic)
        assertEquals(
            "[WIFI] automatic reset: skipped after the driver's hotspot set-up: a phone call is on; Reset connection by hand switches to Wi-Fi",
            host.lines.single(),
        )
        host.callOn = false
        assertTrue("nothing queued for after the call", host.looks.isEmpty())
        assertNull(restart.followed(Followed.RESENT))
        assertEquals(0, host.automatic)
        assertTrue(host.tapReset())
    }

    @Test
    fun `with the vehicle not known to be parked nothing restarts either`() {
        host.parked = false
        val outcome = restart.setUp(Action.AP, Sent.SENT)
        assertEquals(Outcome.NOT_PARKED, outcome)
        assertFalse(outcome.automatic)
        assertEquals(0, host.automatic)
        assertNull(restart.status.value)
        assertTrue(host.lines.single(), host.lines.single().endsWith("the vehicle isn't known to be parked; Reset connection by hand switches to Wi-Fi"))
    }

    @Test
    fun `off the link's network it waits for the head unit to join, the driver's step, then restarts once`() {
        host.offLink = true
        val outcome = restart.setUp(Action.AP, Sent.SENT)
        assertEquals(Outcome.AFTER_JOIN, outcome)
        assertTrue(outcome.automatic)
        assertEquals(Status.AFTER_JOIN, restart.status.value)
        assertEquals(0, host.automatic)
        assertTrue(host.lines.single(), host.lines.single().contains("it waits for the head unit to join the link's network (this session, up to 10 minutes)"))
        now += 60_000L
        host.look()
        assertEquals("not yet: another look", 1, host.looks.size)
        assertEquals(0, host.automatic)
        host.offLink = false
        host.look()
        assertEquals(1, host.automatic)
        assertEquals(Status.RESTARTING, restart.status.value)
        assertTrue(host.looks.isEmpty())
        assertTrue(
            host.lines.last(),
            host.lines.last().startsWith("[WIFI] automatic reset: started now that the head unit is on the link's network, after the driver's set-up"),
        )
        host.resetRuns(restart)
        assertNull(restart.status.value)
        assertNull(restart.followed(Followed.RESENT))
        assertEquals(1, host.automatic)
    }

    @Test
    fun `no join within the window ends the wait with no restart, and Settings says the way by hand again`() {
        host.offLink = true
        restart.setUp(Action.HOTSPOT, Sent.SENT)
        now = LinkRestart.JOIN_WINDOW_MS - 1
        host.look()
        assertEquals(Status.AFTER_JOIN, restart.status.value)
        now = LinkRestart.JOIN_WINDOW_MS
        host.offLink = false
        host.look()
        assertEquals("a join that late is no longer this set-up's", 0, host.automatic)
        assertEquals(Status.BY_HAND, restart.status.value)
        assertTrue(host.looks.isEmpty())
        assertTrue(
            host.lines.last(),
            host.lines.last().endsWith("the head unit didn't join the link's network within 10 minutes; Reset connection by hand switches to Wi-Fi"),
        )
        assertTrue(host.tapReset())
    }

    @Test
    fun `a call, or the vehicle not known to be parked, as the head unit joins keeps the restart from running, and says the way by hand`() {
        host.offLink = true
        restart.setUp(Action.HOTSPOT, Sent.SENT)
        host.offLink = false
        host.callOn = true
        host.look()
        assertEquals(0, host.automatic)
        assertEquals(Status.BY_HAND, restart.status.value)
        assertTrue(host.lines.last(), host.lines.last().contains("a phone call is on"))
        host.callOn = false
        assertTrue("nothing kept for after the call", host.looks.isEmpty())

        host.offLink = true
        assertEquals(Outcome.AFTER_JOIN, restart.setUp(Action.HOTSPOT, Sent.SENT))
        assertEquals("a new set-up's wait", Status.AFTER_JOIN, restart.status.value)
        host.offLink = false
        host.parked = false
        host.look()
        assertEquals(0, host.automatic)
        assertEquals(Status.BY_HAND, restart.status.value)
        assertTrue(host.lines.last(), host.lines.last().contains("the vehicle isn't known to be parked"))
        assertTrue(host.looks.isEmpty())
    }

    @Test
    fun `the session's end takes the wait with it, and a look after that does nothing`() {
        host.offLink = true
        restart.setUp(Action.HOTSPOT, Sent.SENT)
        restart.sessionEnded()
        assertNull(restart.status.value)
        assertTrue(host.lines.last(), host.lines.last().endsWith("no longer waits after the driver's hotspot set-up: the session ended"))
        host.session = 2
        host.offLink = false
        host.look()
        assertEquals(0, host.automatic)
        assertTrue(host.looks.isEmpty())
        assertNull(restart.status.value)
    }

    @Test
    fun `a look that finds another session up restarts nothing`() {
        host.offLink = true
        restart.setUp(Action.AP, Sent.SENT)
        host.session = 2
        host.offLink = false
        host.look()
        assertEquals(0, host.automatic)
        assertNull(restart.status.value)
        assertTrue(host.looks.isEmpty())
    }

    @Test
    fun `Reset connection by hand works while the automatic one waits, and no second reset follows it`() {
        host.offLink = true
        restart.setUp(Action.HOTSPOT, Sent.SENT)
        assertTrue("the wait holds no reset: the row works", host.tapReset())
        host.resetRuns(restart)
        assertNull(restart.status.value)
        host.offLink = false
        host.look()
        assertNull(restart.followed(Followed.RESENT))
        assertEquals(1, host.byHand)
        assertEquals(0, host.automatic)
    }

    @Test
    fun `the head unit joining while Reset connection by hand is asked starts no second reset`() {
        host.offLink = true
        restart.setUp(Action.AP, Sent.SENT)
        // Asked, still waiting for the session's lock: the join is seen meanwhile.
        assertTrue(host.tapReset())
        host.offLink = false
        host.look()
        assertEquals(0, host.automatic)
        assertTrue(host.lines.last(), host.lines.last().contains("a reset is already under way"))
        host.resetRuns(restart)
        assertNull("the reset by hand ended the session: nothing more to say", restart.status.value)
        assertEquals(1, host.byHand)
    }

    @Test
    fun `a set-up answered while a reset is asked or runs starts no second one`() {
        assertTrue(host.tapReset())
        val outcome = restart.setUp(Action.HOTSPOT, Sent.SENT)
        assertEquals(Outcome.ALREADY, outcome)
        assertFalse(outcome.automatic)
        assertNull(restart.status.value)
        host.resetRuns(restart)

        // A second driver action during the automatic one: one reset, which goes on.
        assertEquals(Outcome.RESET, restart.setUp(Action.HOTSPOT, Sent.SENT))
        assertEquals(Outcome.ALREADY, restart.setUp(Action.AP, Sent.SENT))
        assertEquals(1, host.automatic)
        assertEquals(Status.RESTARTING, restart.status.value)
        assertFalse("the row stays refused while it runs", host.tapReset())
        host.resetRuns(restart)
        assertNull(restart.status.value)
        assertTrue("and works again once it is over", host.tapReset())
    }

    @Test
    fun `Wi-Fi chosen again restarts once the adapter took its kept set-up back, in the session it was chosen in`() {
        restart.chosen()
        assertNull("not yet: no answer", restart.followed(Followed.WAITING))
        assertNull(restart.followed(Followed.NOTHING))
        assertEquals(0, host.automatic)
        assertEquals(Outcome.RESET, restart.followed(Followed.RESENT))
        assertEquals(1, host.automatic)
        assertTrue(host.lines.last(), host.lines.last().contains("after Wi-Fi chosen again by the driver, its kept set-up sent again, which the adapter took over USB"))
        host.resetRuns(restart)
        assertNull("the reset's own session", restart.followed(Followed.RESENT))
        assertEquals(1, host.automatic)
    }

    @Test
    fun `Wi-Fi chosen again off the link's network waits for the join too, which later answers don't end`() {
        restart.chosen()
        host.offLink = true
        assertEquals(Outcome.AFTER_JOIN, restart.followed(Followed.RESENT))
        assertEquals(Status.AFTER_JOIN, restart.status.value)
        // The session's next MGMT_INFO follows the road again: the wait is no longer one for an answer.
        assertNull(restart.followed(Followed.DROPPED))
        assertNull(restart.followed(Followed.RESENT))
        assertEquals(Status.AFTER_JOIN, restart.status.value)
        host.offLink = false
        host.look()
        assertEquals(1, host.automatic)
        assertTrue(host.looks.isEmpty())
    }

    @Test
    fun `a kept set-up Carlink sends again at a session's start restarts nothing`() {
        // Wi-Fi chosen with no session up: the next session sends it again at its start, and stays on its road.
        host.session = null
        restart.chosen()
        host.session = 1
        assertNull(restart.followed(Followed.RESENT))
        // Nor at any other session's start.
        restart.sessionEnded()
        host.session = 2
        assertNull(restart.followed(Followed.RESENT))
        // Chosen in one session and sent again only in the next: that session's start, too.
        restart.chosen()
        restart.sessionEnded()
        host.session = 3
        assertNull(restart.followed(Followed.RESENT))
        assertEquals(0, host.automatic)
        assertNull(restart.status.value)
        assertTrue(host.lines.toString(), host.lines.none { it.contains("started") })
    }

    @Test
    fun `no reset ever leads to another - the loop guard`() {
        // A set-up's reset at the answer, then sessions one after another, Carlink sending the set-up again in each.
        restart.setUp(Action.HOTSPOT, Sent.SENT)
        host.resetRuns(restart)
        repeat(3) {
            assertNull(restart.followed(Followed.RESENT))
            assertNull(restart.followed(Followed.DROPPED))
            restart.sessionEnded()
            host.session = host.session!! + 1
        }
        // A wait's reset at the join, a look left over from before it, and Wi-Fi chosen again's own.
        host.offLink = true
        restart.setUp(Action.AP, Sent.SENT)
        host.offLink = false
        host.look()
        host.resetRuns(restart)
        restart.chosen()
        assertEquals(Outcome.RESET, restart.followed(Followed.RESENT))
        host.resetRuns(restart)
        repeat(3) {
            assertNull(restart.followed(Followed.RESENT))
            restart.sessionEnded()
            host.session = host.session!! + 1
        }
        assertEquals("one per driver action", 3, host.automatic)
        assertTrue(host.looks.isEmpty())
        assertNull(restart.status.value)
    }

    @Test
    fun `a newer action of the driver's replaces what waited - another road, Remove, or another set-up`() {
        host.offLink = true
        restart.setUp(Action.HOTSPOT, Sent.SENT)
        restart.replaced("USB_BRIDGE chosen")
        assertNull(restart.status.value)
        assertTrue(host.lines.last(), host.lines.last().endsWith("no longer waits after the driver's hotspot set-up: USB_BRIDGE chosen"))
        host.offLink = false
        host.look()
        assertEquals(0, host.automatic)

        // Another set-up while one waits: its own reset, and none from the wait before it.
        host.offLink = true
        restart.setUp(Action.HOTSPOT, Sent.SENT)
        host.offLink = false
        assertEquals(Outcome.RESET, restart.setUp(Action.AP, Sent.SENT))
        host.look()
        assertEquals(1, host.automatic)
        assertTrue(host.looks.isEmpty())

        // Wi-Fi chosen again, then USB before the adapter answered: nothing.
        host.resetRuns(restart)
        restart.chosen()
        restart.replaced("USB_BRIDGE chosen")
        assertNull(restart.followed(Followed.RESENT))
        assertEquals(1, host.automatic)
    }

    @Test
    fun `Wi-Fi chosen again over the Wi-Fi link, or refused by the adapter, restarts nothing`() {
        restart.chosen()
        host.overWifi = true
        assertEquals(Outcome.NOT_NEEDED, restart.followed(Followed.RESENT))
        host.overWifi = false
        restart.chosen()
        assertEquals(Outcome.NOT_TAKEN, restart.followed(Followed.DROPPED))
        assertNull("the refusal ended it", restart.followed(Followed.RESENT))
        assertEquals(0, host.automatic)
        assertNull(restart.status.value)
    }

    @Test
    fun `a set-up taken once the session or Wi-Fi is gone restarts nothing - the next session looks on Wi-Fi first`() {
        host.session = null
        assertEquals(Outcome.NOT_NEEDED, restart.setUp(Action.HOTSPOT, Sent.SENT))
        host.session = 1
        host.wifiActive = false
        assertEquals(Outcome.NOT_NEEDED, restart.setUp(Action.AP, Sent.SENT))
        assertEquals(0, host.automatic)
        assertTrue(host.lines.toString(), host.lines.all { it.startsWith("[WIFI] automatic reset: not needed after ") })
    }

    @Test
    fun `Settings says the restart before the tap only for a session on USB, with no call, parked`() {
        assertTrue(LinkRestart.restartsAfterSetUp(sessionOnUsb = true, callOn = false, parked = true))
        assertFalse("over Wi-Fi, or no session", LinkRestart.restartsAfterSetUp(sessionOnUsb = false, callOn = false, parked = true))
        assertFalse(LinkRestart.restartsAfterSetUp(sessionOnUsb = true, callOn = true, parked = true))
        assertFalse(LinkRestart.restartsAfterSetUp(sessionOnUsb = true, callOn = false, parked = false))
    }
}
