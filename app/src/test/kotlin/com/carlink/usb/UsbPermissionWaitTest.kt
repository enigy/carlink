package com.carlink.usb

import com.carlink.logging.LogTrail
import com.enigy.carlink2.bridge.BridgeContract
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/** The USB permission prompt from the first ask to its answer: one owner of the prompt flag, and a late OK picked up. */
@RunWith(RobolectricTestRunner::class)
class UsbPermissionWaitTest {
    /** The scope's own job: its children are the watches [wait] has started and that haven't ended yet. */
    private val watches = SupervisorJob()
    private val scope = CoroutineScope(watches + Dispatchers.IO)
    private val flag = CopyOnWriteArrayList<Boolean>()
    private val events = CopyOnWriteArrayList<UsbPermissionWait.Event>()
    private val wait =
        UsbPermissionWait(
            scope,
            UsbPermissionWait.Timing(
                gracePolls = 1,
                pollMs = 10,
                promptWaitMs = 100,
                watchMs = 100,
                watchPollMs = 20,
                slowPollMs = 50,
                now = System::currentTimeMillis,
            ),
            events = { e, _ -> events += e },
        ) { flag += it }

    @After
    fun tearDown() = scope.cancel()

    private class RestrictedPort(
        var failAt: Int,
    ) : UsbPermissionWait.Port {
        var checks = 0
        var requests = 0

        override fun hasPermission(): Boolean {
            if (++checks >= failAt && failAt != 0) throw SecurityException("caller not approved")
            return false
        }

        override fun requestPermission(): Int {
            requests++
            if (failAt == 0) throw SecurityException("request blocked")
            return BridgeContract.PERMISSION_PENDING
        }
    }

    @Test
    fun `unauthorized caller cannot start a prompt or an adapter session`() =
        runBlocking {
            for (check in 0..2) {
                val port = RestrictedPort(check)
                assertEquals(UsbPermissionWait.Outcome.BLOCKED, wait.await(port, "blocked"))
                assertEquals(if (check == 0) 1 else 0, port.requests)
                assertTrue(flag.isEmpty())
                assertTrue(events.isEmpty())
            }
        }

    @Test
    fun `authorization lost during prompt clears it`() =
        runBlocking {
            assertEquals(UsbPermissionWait.Outcome.BLOCKED, wait.await(RestrictedPort(3), "lost"))
            assertEquals(listOf(true, false), flag.toList())
        }

    @Test
    fun `authorization lost during watch never connects`() =
        runBlocking {
            val port = RestrictedPort(Int.MAX_VALUE)
            assertEquals(UsbPermissionWait.Outcome.PENDING, wait.await(port, "late"))
            port.failAt = 1
            var connected = false
            wait.watch(port, "late", stillWanted = { true }) { connected = true }
            withTimeout(2000) { watches.children.toList().joinAll() }
            assertFalse(connected)
            assertFalse(flag.last())
        }

    private class Port : UsbPermissionWait.Port {
        @Volatile var granted = false

        @Volatile var result = BridgeContract.PERMISSION_PENDING

        /** From this ask on (the first is the prompt's), [later] is the answer: the adapter leaving, or a refusal. */
        @Volatile var laterFromAsk = Int.MAX_VALUE

        @Volatile var later = BridgeContract.PERMISSION_PENDING
        val asks = AtomicInteger()

        override fun hasPermission(): Boolean = granted

        override fun requestPermission(): Int {
            val n = asks.incrementAndGet()
            return when {
                granted -> BridgeContract.PERMISSION_GRANTED
                n >= laterFromAsk -> later
                else -> result
            }
        }
    }

    @Test
    fun `a granted adapter is no prompt at all`() =
        runBlocking {
            val port = Port().apply { granted = true }
            assertEquals(UsbPermissionWait.Outcome.GRANTED, wait.await(port, "dev"))
            assertTrue(flag.isEmpty())
        }

    @Test
    fun `a denial clears the flag`() =
        runBlocking {
            val port = Port().apply { result = BridgeContract.PERMISSION_DENIED }
            assertEquals(UsbPermissionWait.Outcome.CLOSED, wait.await(port, "dev"))
            assertEquals(listOf(true, false), flag.toList())
        }

    @Test
    fun `an adapter gone before the ask is no prompt and no denial`() =
        runBlocking {
            // 29 Nov, 19:06:54: the bridge answered NO_DEVICE, and Carlink showed "Allow USB access" and then "denied".
            val port = Port().apply { result = BridgeContract.PERMISSION_NO_DEVICE }
            var prompted = false
            assertEquals(UsbPermissionWait.Outcome.GONE, wait.await(port, "dev") { prompted = true })
            assertTrue("no prompt flag for a prompt that never showed", flag.isEmpty())
            assertFalse("no \"allow\" line either", prompted)
            assertEquals(1, port.asks.get())
        }

    @Test
    fun `an adapter that leaves while its prompt is up is gone, not denied, and the flag goes`() =
        runBlocking {
            val port =
                Port().apply {
                    laterFromAsk = 2
                    later = BridgeContract.PERMISSION_NO_DEVICE
                }
            assertEquals(UsbPermissionWait.Outcome.GONE, wait.await(port, "dev"))
            assertEquals(listOf(true, false), flag.toList())
        }

    @Test
    fun `a refusal while the prompt is up still reads as a denial`() =
        runBlocking {
            val port =
                Port().apply {
                    laterFromAsk = 2
                    later = BridgeContract.PERMISSION_DENIED
                }
            assertEquals(UsbPermissionWait.Outcome.CLOSED, wait.await(port, "dev"))
            assertEquals(listOf(true, false), flag.toList())
        }

    @Test
    fun `a watched prompt whose adapter leaves ends with no late OK and lets the flag go`() =
        runBlocking {
            val port = Port()
            val grants = AtomicInteger()
            assertEquals(UsbPermissionWait.Outcome.PENDING, wait.await(port, "dev"))
            wait.watch(port, "dev", stillWanted = { true }) { grants.incrementAndGet() }
            port.result = BridgeContract.PERMISSION_NO_DEVICE
            watchesEnded()
            assertFalse(wait.watching)
            assertEquals(0, grants.get())
            assertEquals(false, flag.last())
        }

    /** This test's lines in the app's own trail, the level letter kept ("W" for WARN). */
    private fun trail(name: String): List<String> = LogTrail.snapshot().lines().filter { " $name " in it || it.endsWith(" $name") }

    @Test
    fun `a prompt's ask and its answer are WARN lines, the answer timed from the ask`() =
        runBlocking {
            val port =
                Port().apply {
                    laterFromAsk = 2
                    later = BridgeContract.PERMISSION_DENIED
                }
            assertEquals(UsbPermissionWait.Outcome.CLOSED, wait.await(port, "dev-b1"))
            val lines = trail("dev-b1")
            assertTrue(lines.toString(), lines.any { " W [USB] [BRIDGE] USB permission for dev-b1 asked (prompt result 1): waiting up to 0 s" in it })
            assertTrue(lines.toString(), lines.any { Regex(" W \\[USB] \\[BRIDGE] USB prompt for dev-b1 answered: refused after \\d+ ms$").containsMatchIn(it) })
        }

    @Test
    fun `no answer within the wait and a late OK are WARN lines too, and USB direct's say so`() =
        runBlocking {
            val port = Port()
            assertEquals(UsbPermissionWait.Outcome.PENDING, wait.await(port, "dev-b2", "[USB_DIRECT]"))
            val grants = AtomicInteger()
            wait.watch(port, "dev-b2", stillWanted = { true }, label = "[USB_DIRECT]") { grants.incrementAndGet() }
            port.granted = true
            waitUntil { grants.get() == 1 }
            val lines = trail("dev-b2")
            assertTrue(lines.toString(), lines.any { " W [USB] [USB_DIRECT] no answer to the USB prompt for dev-b2 within" in it })
            assertTrue(
                lines.toString(),
                lines.any { Regex(" W \\[USB] \\[USB_DIRECT] USB prompt for dev-b2 answered late: allowed after \\d+ ms, connecting$").containsMatchIn(it) },
            )
            assertFalse("Android's own prompt isn't the bridge's", lines.any { "[BRIDGE]" in it })
        }

    @Test
    fun `each prompt's ask and end go to the ledger as they come, and a device gone before the ask is no prompt`() =
        runBlocking {
            val refused =
                Port().apply {
                    laterFromAsk = 2
                    later = BridgeContract.PERMISSION_DENIED
                }
            wait.await(refused, "dev-e1")
            assertEquals(listOf(UsbPermissionWait.Event.ASKED, UsbPermissionWait.Event.REFUSED), events.toList())
            events.clear()
            wait.await(Port().apply { result = BridgeContract.PERMISSION_NO_DEVICE }, "dev-e2")
            assertTrue("no prompt showed", events.isEmpty())
            val late = Port()
            wait.await(late, "dev-e3")
            // The ledger as the late OK's own connect starts: the late event comes before onGrant, and `watching` goes false
            // before either, so waiting for !watching read the ledger in between (1 Dec: one CI run in three).
            val atGrant = CompletableDeferred<List<UsbPermissionWait.Event>>()
            wait.watch(late, "dev-e3", stillWanted = { true }) { atGrant.complete(events.toList()) }
            late.granted = true
            assertEquals(
                listOf(UsbPermissionWait.Event.ASKED, UsbPermissionWait.Event.NO_ANSWER, UsbPermissionWait.Event.LATE_ALLOWED),
                withTimeout(WAIT_MS) { atGrant.await() },
            )
        }

    @Test
    fun `a prompt handed to the watch keeps the flag set until the late OK, then connects once`() =
        runBlocking {
            val port = Port()
            val grants = AtomicInteger()
            assertEquals(UsbPermissionWait.Outcome.PENDING, wait.await(port, "dev"))
            assertEquals("never false between the wait and the watch", listOf(true), flag.toList())
            wait.watch(port, "dev", stillWanted = { true }) { grants.incrementAndGet() }
            assertTrue(wait.watching)
            // A retry while it watches is the same device: the running watch is kept, and its flag with it.
            wait.watch(port, "dev", stillWanted = { true }) { grants.incrementAndGet() }
            Thread.sleep(100)
            assertFalse("still true while the prompt is open", false in flag)
            port.granted = true
            waitUntil { grants.get() == 1 }
            waitUntil { !wait.watching }
            assertEquals(listOf(true, true, false), flag.toList())
            Thread.sleep(100)
            assertEquals("once", 1, grants.get())
        }

    @Test
    fun `the late OK's own start doesn't see its watch`() =
        runBlocking {
            // The Mac's probe: onGrant starts a session, whose openThroughBridge refused while watching was still true.
            val port = Port()
            val seen = CopyOnWriteArrayList<Boolean>()
            assertEquals(UsbPermissionWait.Outcome.PENDING, wait.await(port, "dev"))
            wait.watch(port, "dev", stillWanted = { true }) {
                seen += wait.watching
                seen += wait.watching("dev")
            }
            port.granted = true
            waitUntil { seen.size == 2 }
            assertEquals(listOf(false, false), seen.toList())
        }

    @Test
    fun `a watch is for its own device only`() =
        runBlocking {
            val port = Port()
            wait.watch(port, "dev-1", stillWanted = { true }) {}
            assertTrue(wait.watching("dev-1"))
            assertFalse("a replugged adapter's new name is not this watch's", wait.watching("dev-2"))
            port.result = BridgeContract.PERMISSION_NO_DEVICE
            waitUntil { !wait.watching }
        }

    @Test
    fun `a prompt still up past the fast polling keeps its flag and still connects on the OK`() =
        runBlocking {
            // A dismissed prompt reports as a denial, so a pending one is still on screen: no time limit drops the flag.
            val port = Port()
            val grants = AtomicInteger()
            wait.watch(port, "dev", stillWanted = { true }) { grants.incrementAndGet() }
            Thread.sleep(400) // watchMs 100, then the slow polls
            assertTrue(wait.watching)
            assertEquals("never let go while the prompt is up", listOf(true), flag.toList())
            port.granted = true
            waitUntil { grants.get() == 1 }
            assertEquals(false, flag.last())
        }

    @Test
    fun `a replaced watch can't clear the flag under its successor`() =
        runBlocking {
            val first = Port()
            val second = Port()
            wait.watch(first, "old", stillWanted = { true }) {}
            val firstWatch = watches.children.single()
            wait.watch(second, "new", stillWanted = { true }) {}
            // Cancelled by the second: once it has ended, its end has run.
            withTimeout(WAIT_MS) { firstWatch.join() }
            assertFalse("the flag stays up for the new watch", false in flag)
            second.result = BridgeContract.PERMISSION_NO_DEVICE
            watchesEnded()
            assertEquals(false, flag.last())
        }

    @Test
    fun `abandon lets the flag go`() =
        runBlocking {
            val port = Port()
            assertEquals(UsbPermissionWait.Outcome.PENDING, wait.await(port, "stick"))
            wait.abandon()
            assertEquals(listOf(true, false), flag.toList())
        }

    /**
     * Every watch [wait] started has run to its end, and with it all its end does: the flag let go, the ledger's event, a late
     * OK's onGrant. `!wait.watching` is no sign of that: it comes first, before any of them (UsbPermissionWait.ended).
     */
    private suspend fun watchesEnded() = withTimeout(WAIT_MS) { watches.children.toList().joinAll() }

    private fun waitUntil(
        timeoutMs: Long = WAIT_MS,
        done: () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!done()) {
            if (System.currentTimeMillis() > deadline) fail("timed out; flag $flag")
            Thread.sleep(10)
        }
    }
}

/** The longest any wait here takes before the test fails: what it waits for comes within tens of milliseconds. */
private const val WAIT_MS = 2_000L
