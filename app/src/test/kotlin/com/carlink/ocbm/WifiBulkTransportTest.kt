package com.carlink.ocbm

import com.carlink.logging.ProbeLog
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/** The Wi-Fi link's transport against a fake box on loopback: the stream both ways, the keepalive, and the dead-link rule. */
class WifiBulkTransportTest {
    private val key = ByteArray(32) { 0x42 }
    private val server = ServerSocket(0)
    private val fast = WifiBulkTransport.Timing(connectMs = 2_000, handshakeMs = 2_000, keepaliveMs = 100, deadMs = 400, writeStallMs = 400, tickMs = 20)
    private val open = ArrayList<WifiBulkTransport>()

    @After
    fun tearDown() {
        open.forEach { it.stop() }
        server.close()
    }

    @Test
    fun `the dead-link rule is a keepalive each second and six seconds of silence, past the head unit's own Wi-Fi scan`() {
        val t = WifiBulkTransport.Timing()
        assertEquals(1_000L, t.keepaliveMs)
        assertEquals(6_000, t.deadMs)
        assertEquals(3_000L, t.writeStallMs)
        assertEquals(7020, OcbwLink.PORT)
        // The longest silence a head unit's scan made on the benches, and a keepalive's worse timing on top.
        assertTrue(t.deadMs > LONGEST_SCAN_SILENCE_MS + t.keepaliveMs)
    }

    // ---- the head unit's own Wi-Fi scan (benches of 30 Nov and 1 Dec: an idle link closed by Carlink each 160 s) ----

    @Test
    fun `a box held back as long as the head unit's own Wi-Fi scan stays linked, and one gone for good still ends it`() {
        // The default rule at a fifth of its time, the bench's longest silence with it.
        val rule = WifiBulkTransport.Timing()
        val scaled = fast.copy(keepaliveMs = rule.keepaliveMs / SCALE, deadMs = rule.deadMs / SCALE.toInt())
        val resumed = CountDownLatch(1)
        fakeBox { s, session ->
            val out = s.getOutputStream()
            repeat(3) {
                out.write(session.tx.keepalive())
                Thread.sleep(scaled.keepaliveMs)
            }
            out.write(session.tx.keepalive())
            Thread.sleep(LONGEST_SCAN_SILENCE_MS / SCALE) // the head unit's radio off the link's channel: nothing comes through
            repeat(3) {
                out.write(session.tx.keepalive())
                Thread.sleep(scaled.keepaliveMs)
            }
            resumed.countDown()
            Thread.sleep(5_000) // then nothing, for good
        }
        val dead = CountDownLatch(1)
        val t = link(scaled)
        t.setDeadHandler { dead.countDown() }
        t.start()
        assertTrue("the box's keepalives came back", resumed.await(5, TimeUnit.SECONDS))
        assertEquals("linked through the scan's silence", 1L, dead.count)
        assertTrue("a box gone for good still ends the link", dead.await(5, TimeUnit.SECONDS))
        assertEquals(7L, t.keepalivesReceived)
        assertTrue(t.howItEnded ?: "no end", t.howItEnded?.startsWith("closed by Carlink: no bytes from the adapter for ${scaled.deadMs} ms") == true)
    }

    @Test
    fun `a stall is a silence past the box's keepalive and short of the dead-link rule`() {
        val t = WifiBulkTransport.Timing()
        assertEquals(1_500L, t.stallMs)
        assertTrue(t.stallMs > t.keepaliveMs && t.stallMs < t.deadMs)
    }

    @Test
    fun `a silence the link survives is told to the stall handler once, before the bytes after it`() {
        val timing = fast.copy(keepaliveMs = 100, deadMs = 3_000, stallMs = 300)
        fakeBox { s, session ->
            val out = s.getOutputStream()
            out.write(session.tx.seal("one".toByteArray()))
            repeat(5) {
                Thread.sleep(100) // the box's keepalive cadence: no stall
                out.write(session.tx.keepalive())
            }
            Thread.sleep(700) // held back, as by the head unit's own Wi-Fi scan
            out.write(session.tx.seal("two".toByteArray()) + session.tx.seal("three".toByteArray()))
            Thread.sleep(5_000)
        }
        val events = LinkedBlockingQueue<String>()
        val t = link(timing)
        t.setReadHandler { b, n -> events.add(String(b, 0, n)) }
        t.stallHandler = { ms -> events.add("stall $ms") }
        t.start()
        assertEquals("one", events.poll(5, TimeUnit.SECONDS))
        val stall = events.poll(5, TimeUnit.SECONDS) ?: "none"
        assertTrue(stall, stall.startsWith("stall "))
        assertTrue(stall, stall.removePrefix("stall ").toLong() in 600L..2_000L)
        assertEquals("two", events.poll(5, TimeUnit.SECONDS))
        assertEquals("three", events.poll(5, TimeUnit.SECONDS))
        assertEquals(1L, t.stalls)
        assertTrue(t.diagnostics(), "1 stalls held" in t.diagnostics())
    }

    @Test
    fun `a session carries the OCBM stream both ways, keepalives dropped`() {
        val fromHost = LinkedBlockingQueue<String>()
        fakeBox { s, session ->
            val din = DataInputStream(s.getInputStream())
            while (true) {
                val p = session.rx.read(din) ?: break
                if (p.isNotEmpty()) {
                    fromHost.add(String(p))
                    s.getOutputStream().write(session.tx.keepalive() + session.tx.seal("hello host".toByteArray()))
                }
            }
        }
        val got = LinkedBlockingQueue<String>()
        val t = link()
        t.setReadHandler { b, n -> got.add(String(b, 0, n)) }
        t.start()
        assertTrue(t.writeBulk("hello box".toByteArray()))
        assertEquals("hello box", fromHost.poll(5, TimeUnit.SECONDS))
        assertEquals("hello host", got.poll(5, TimeUnit.SECONDS))
        assertTrue(t.keepalivesReceived >= 1)
    }

    @Test
    fun `a write over one record's size goes out as several and arrives whole`() {
        val total = AtomicInteger()
        val done = CountDownLatch(1)
        val big = ByteArray(WifiBulkTransport.WRITE_CHUNK * 3 + 5) { (it % 251).toByte() }
        fakeBox { s, session ->
            val din = DataInputStream(s.getInputStream())
            while (total.get() < big.size) {
                val p = session.rx.read(din) ?: break
                assertTrue(p.size <= WifiBulkTransport.WRITE_CHUNK)
                total.addAndGet(p.size)
            }
            done.countDown()
        }
        val t = link()
        t.start()
        assertTrue(t.writeBulk(big))
        assertTrue(done.await(5, TimeUnit.SECONDS))
        assertEquals(big.size, total.get())
    }

    @Test
    fun `an idle host sends a keepalive every keepalive period`() {
        val keepalives = AtomicInteger()
        fakeBox { s, session ->
            val din = DataInputStream(s.getInputStream())
            while (true) {
                val p = session.rx.read(din) ?: break
                if (p.isEmpty()) keepalives.incrementAndGet()
                s.getOutputStream().write(session.tx.keepalive()) // keeps the host's read side alive
            }
        }
        val t = link()
        t.start()
        waitUntil(3_000) { keepalives.get() >= 3 }
        assertTrue(t.keepalivesSent >= 3)
    }

    @Test
    fun `a box that goes silent is dead within the dead time, and only once`() {
        fakeBox { _, _ -> Thread.sleep(5_000) } // linked, then nothing at all
        val deaths = AtomicInteger()
        val dead = CountDownLatch(1)
        val t = link()
        t.setDeadHandler {
            deaths.incrementAndGet()
            dead.countDown()
        }
        val started = System.nanoTime()
        t.start()
        assertTrue(dead.await(3, TimeUnit.SECONDS))
        val ms = (System.nanoTime() - started) / 1_000_000
        assertTrue("dead after $ms ms, the rule is ${fast.deadMs}", ms in (fast.deadMs - 50L)..(fast.deadMs + 600L))
        Thread.sleep(200)
        assertEquals(1, deaths.get())
        assertFalse(t.writeBulk(byteArrayOf(1)))
    }

    @Test
    fun `a box that sends only keepalives stays linked`() {
        fakeBox { s, session ->
            repeat(15) {
                s.getOutputStream().write(session.tx.keepalive())
                Thread.sleep(fast.keepaliveMs)
            }
        }
        val dead = CountDownLatch(1)
        val t = link()
        t.setDeadHandler { dead.countDown() }
        t.start()
        assertFalse("keepalives keep the link", dead.await(fast.deadMs * 3L, TimeUnit.MILLISECONDS))
    }

    @Test
    fun `a box that stops reading ends the link within the write-stall time, though it keeps sending`() {
        fakeBox { s, session ->
            // Never reads; its keepalives keep the host's read side alive, so only the stuck write can end the link.
            repeat(200) {
                s.getOutputStream().write(session.tx.keepalive())
                Thread.sleep(25)
            }
        }
        val dead = CountDownLatch(1)
        val t = link()
        t.setDeadHandler { dead.countDown() }
        t.start()
        val failed = CountDownLatch(1)
        val stuckAt = AtomicLong()
        thread(isDaemon = true) {
            val chunk = ByteArray(1 shl 20)
            stuckAt.set(System.nanoTime())
            while (t.writeBulk(chunk)) stuckAt.set(System.nanoTime())
            failed.countDown()
        }
        assertTrue("the stuck write ends the link", dead.await(5, TimeUnit.SECONDS))
        val ms = (System.nanoTime() - stuckAt.get()) / 1_000_000
        assertTrue("dead $ms ms after the last write that drained; the rule is ${fast.writeStallMs}", ms <= fast.writeStallMs * 3)
        assertTrue("the stuck write returns false", failed.await(3, TimeUnit.SECONDS))
    }

    @Test
    fun `the box closing the link fires the dead handler`() {
        fakeBox { s, _ -> s.close() }
        val dead = CountDownLatch(1)
        val t = link()
        t.setDeadHandler { dead.countDown() }
        t.start()
        assertTrue(dead.await(3, TimeUnit.SECONDS))
    }

    @Test
    fun `a box with another key, or one that closes at once, never links`() {
        thread(isDaemon = true) {
            server.accept().use { s -> runCatching { OcbwLink.boxHandshake(s.getInputStream(), s.getOutputStream(), ByteArray(32) { 9 }) } }
        }
        try {
            link()
            fail("a host with another key must not link")
        } catch (e: OcbwLink.LinkException) {
            assertTrue(e.keyRefused)
        }
        thread(isDaemon = true) { server.accept().close() }
        try {
            link()
            fail("a box that closes at once refuses the host")
        } catch (e: IOException) {
            assertFalse(e is OcbwLink.LinkException && e.keyRefused)
        }
    }

    // ---- how the link ended, and which side ended it (bench 24 Nov, 12:22: "link dead: read loop died", nothing more) ----

    @Test
    fun `the session's dead link says which side ended it, not only that the read loop died`() {
        fakeBox { s, session ->
            s.getOutputStream().write(session.tx.keepalive())
            Thread.sleep(150)
            s.shutdownOutput() // the far end closes its side: a TCP end of stream
            Thread.sleep(2_000)
        }
        val c = OcbmClient(link(), ProbeLog.silent())
        val reason = LinkedBlockingQueue<String>()
        c.onLinkDead = { reason.add(it) }
        c.start()
        val why = reason.poll(3, TimeUnit.SECONDS) ?: "no link death"
        c.stop(sendStop = false)
        assertTrue(why, why.startsWith("closed by the adapter's side: the TCP connection ended between records"))
        assertTrue(why, why.contains("in 1 records (1 keepalives)"))
    }

    @Test
    fun `a box that goes silent is closed by Carlink, under the dead-link rule`() {
        fakeBox { _, _ -> Thread.sleep(5_000) }
        val why = endOf(link())
        assertTrue(why, why.startsWith("closed by Carlink: no bytes from the adapter for ${fast.deadMs} ms (the dead-link rule); linked "))
        assertTrue(why, why.contains("; nothing in; "))
    }

    @Test
    fun `a box that stops reading is closed by Carlink, for the write that didn't drain`() {
        fakeBox { s, session ->
            repeat(200) {
                s.getOutputStream().write(session.tx.keepalive())
                Thread.sleep(25)
            }
        }
        val t = link()
        val written = AtomicInteger()
        val why =
            endOf(t) {
                thread(isDaemon = true) {
                    val chunk = ByteArray(1 shl 20)
                    while (t.writeBulk(chunk)) written.incrementAndGet()
                }
            }
        assertTrue(why, why.startsWith("closed by Carlink: a write to the adapter didn't drain in ${fast.writeStallMs} ms"))
    }

    @Test
    fun `a record that fails its check is refused by Carlink`() {
        fakeBox { s, session ->
            val r = session.tx.seal("hello host".toByteArray())
            r[r.size - 1] = (r[r.size - 1].toInt() xor 1).toByte()
            s.getOutputStream().write(r)
            Thread.sleep(2_000)
        }
        val why = endOf(link())
        assertTrue(why, why.startsWith("closed by Carlink: a record from the adapter was refused (a record failed authentication)"))
    }

    @Test
    fun `a box that resets the connection is the adapter's side`() {
        fakeBox { s, session ->
            s.getOutputStream().write(session.tx.keepalive())
            Thread.sleep(150)
            s.setSoLinger(true, 0)
            s.close() // a TCP reset, not an end of stream
        }
        val why = endOf(link())
        assertTrue(why, why.startsWith("closed by the adapter's side: ") && why.contains("found the connection reset or closed"))
    }

    @Test
    fun `Carlink's own handling of the data failing is Carlink's, not the adapter's end of stream`() {
        fakeBox { s, session ->
            s.getOutputStream().write(session.tx.seal("hello host".toByteArray()))
            Thread.sleep(2_000)
        }
        val t = link()
        t.setReadHandler { _, _ -> throw EOFException("a parser ran short") }
        val why = endOf(t)
        assertTrue(why, why.startsWith("closed by Carlink: its own handling of the adapter's data failed (EOFException: a parser ran short)"))
    }

    // ---- Carlink's own code failing on the link's threads (the review of 2 Dec: a thread that dies of it ends the app) ----

    @Test
    fun `Carlink's own handling failing in any other way ends the link, not the app, naming only the failure's class`() {
        fakeBox { s, session ->
            s.getOutputStream().write(session.tx.seal("hello host".toByteArray()))
            Thread.sleep(2_000)
        }
        val t = link()
        t.setReadHandler { _, _ -> throw IllegalStateException("a dispatch's own words, the adapter's data in them") }
        var why = ""
        val died =
            diedUncaught {
                why = endOf(t)
                t.stop() // joins the read thread: one that died of the exception has been seen by then
            }
        assertEquals("no thread may die of it: on Android that ends the app", emptyList<String>(), died)
        assertTrue(why, why.startsWith("closed by Carlink: its own handling of the adapter's data failed (IllegalStateException); linked "))
        assertFalse("the message may carry the adapter's data", why.contains("own words"))
    }

    @Test
    fun `the read path's own failure, an AEAD refusing its key, ends the link, not the app`() {
        fakeBox { s, session ->
            s.getOutputStream().write(session.tx.seal("hello host".toByteArray()))
            Thread.sleep(2_000)
        }
        val t = linkWith { real -> OcbwLink.Session(real.tx, OcbwLink.Opener(ByteArray(BROKEN_KEY_LEN))) }
        var why = ""
        val died =
            diedUncaught {
                why = endOf(t)
                t.stop()
            }
        assertEquals(emptyList<String>(), died)
        assertTrue(why, why.startsWith("closed by Carlink: its read loop failed (InvalidKeyException); linked "))
    }

    @Test
    fun `a keepalive whose sealing fails ends the link, not the app`() {
        fakeBox { s, session ->
            repeat(40) {
                s.getOutputStream().write(session.tx.keepalive())
                Thread.sleep(fast.keepaliveMs)
            }
        }
        val t = linkWith { real -> OcbwLink.Session(OcbwLink.Sealer(ByteArray(BROKEN_KEY_LEN)), real.rx) }
        var why = ""
        val died =
            diedUncaught {
                why = endOf(t)
                t.stop() // joins the keepalive's thread too
            }
        assertEquals(emptyList<String>(), died)
        assertTrue(why, why.startsWith("closed by Carlink: a keepalive failed (InvalidKeyException); linked "))
    }

    @Test
    fun `a write whose sealing fails answers false and ends the link, where it ended the writing thread with the app`() {
        fakeBox { s, session ->
            repeat(40) {
                s.getOutputStream().write(session.tx.keepalive())
                Thread.sleep(fast.keepaliveMs)
            }
        }
        // No keepalive of its own in the test's time: the write meets the sealer first.
        val t = linkWith(fast.copy(keepaliveMs = 60_000)) { real -> OcbwLink.Session(OcbwLink.Sealer(ByteArray(BROKEN_KEY_LEN)), real.rx) }
        val dead = CountDownLatch(1)
        t.setDeadHandler { dead.countDown() }
        t.start()
        assertFalse(t.writeBulk("hello box".toByteArray()))
        assertTrue("the link ends", dead.await(3, TimeUnit.SECONDS))
        val why = t.howItEnded ?: "no end reason"
        assertTrue(why, why.startsWith("closed by Carlink: a write failed (InvalidKeyException); linked "))
        assertFalse("and nothing goes out on it after", t.writeBulk(byteArrayOf(1)))
    }

    // ---- a writing thread being stopped (the review of 2 Dec: OcbmClient.stop interrupts its heartbeat and tx threads first) ----

    @Test
    fun `a write on a thread already told to stop answers false and keeps the interrupt, and the link stays up`() {
        fakeBox { s, session ->
            repeat(40) {
                s.getOutputStream().write(session.tx.keepalive())
                Thread.sleep(fast.keepaliveMs)
            }
        }
        val t = link()
        t.start()
        var outcome: Any? = null
        val heartbeat =
            thread {
                // OcbmClient.stop's interrupt, come just after the heartbeat passed its running check: the lock is free.
                Thread.currentThread().interrupt()
                outcome = writeOnce(t, "hello box".toByteArray())
            }
        heartbeat.join(3_000)
        assertEquals("false, the interrupt kept for the caller's own wait", false to true, outcome)
        assertTrue("that write ended, not the link", t.writeBulk("hello box".toByteArray()))
        assertNull(t.howItEnded)
    }

    @Test
    fun `a write waiting behind another, its thread stopped meanwhile, answers false and keeps the interrupt`() {
        val firstRecord = CountDownLatch(1)
        fakeBox { s, session ->
            session.rx.read(DataInputStream(s.getInputStream())) // the long write's first record, then nothing more is read
            firstRecord.countDown()
            repeat(200) {
                s.getOutputStream().write(session.tx.keepalive()) // keeps the host's read side alive
                Thread.sleep(25)
            }
        }
        // A stuck write the watchdog leaves be for the test's length: it holds the line meanwhile. No keepalive of the host's
        // in that time either, so the box's first record is the long write's, whose writer holds the line by then.
        val t = link(fast.copy(writeStallMs = 30_000, keepaliveMs = 60_000))
        t.start()
        thread(isDaemon = true) { t.writeBulk(ByteArray(LONG_WRITE)) }
        assertTrue(firstRecord.await(5, TimeUnit.SECONDS))
        var outcome: Any? = null
        val heartbeat = thread(isDaemon = true) { outcome = writeOnce(t, byteArrayOf(1)) }
        waitUntil(3_000) { heartbeat.state == Thread.State.TIMED_WAITING } // waiting for the line
        heartbeat.interrupt() // OcbmClient.stop
        heartbeat.join(3_000)
        assertEquals(false to true, outcome)
    }

    @Test
    fun `a link Carlink stops in order names no end`() {
        fakeBox { s, session ->
            repeat(40) {
                s.getOutputStream().write(session.tx.keepalive())
                Thread.sleep(fast.keepaliveMs)
            }
        }
        val t = link()
        t.start()
        waitUntil(2_000) { t.keepalivesReceived >= 1 }
        t.stop()
        assertNull(t.howItEnded)
    }

    /** Start [t], then [started], and wait for the link to die by itself: its end line. */
    private fun endOf(
        t: WifiBulkTransport,
        started: () -> Unit = {},
    ): String {
        val dead = CountDownLatch(1)
        t.setDeadHandler { dead.countDown() }
        t.start()
        started()
        assertTrue("the link ends by itself", dead.await(5, TimeUnit.SECONDS))
        return t.howItEnded ?: "no end reason"
    }

    private fun link(timing: WifiBulkTransport.Timing = fast): WifiBulkTransport =
        WifiBulkTransport.connect(InetSocketAddress("127.0.0.1", server.localPort), key, ProbeLog.silent(), timing = timing).also { open.add(it) }

    /** A link whose session [swap] changes once the real handshake is done: a sealer or an opener whose AEAD refuses its key. */
    private fun linkWith(
        timing: WifiBulkTransport.Timing = fast,
        swap: (OcbwLink.Session) -> OcbwLink.Session,
    ): WifiBulkTransport =
        WifiBulkTransport
            .open(InetSocketAddress("127.0.0.1", server.localPort), ProbeLog.silent(), timing = timing) { i, o ->
                swap(OcbwLink.hostHandshake(i, o, key))
            }.also { open.add(it) }

    /** One write on this thread: what it answered and whether the thread's interrupt is still set, or what it threw. */
    private fun writeOnce(
        t: WifiBulkTransport,
        data: ByteArray,
    ): Any =
        try {
            t.writeBulk(data) to Thread.currentThread().isInterrupted
        } catch (e: InterruptedException) {
            "threw ${e.javaClass.simpleName}"
        }

    /** The threads that died of an exception nobody caught while [body] ran: on Android each one ends the whole app. */
    private fun diedUncaught(body: () -> Unit): List<String> {
        val died = ConcurrentLinkedQueue<String>()
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { th, e -> died.add("${th.name}: ${e.javaClass.simpleName}") }
        try {
            body()
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before)
        }
        return died.toList()
    }

    /** One fake box: accepts, runs the box's handshake, then [body]. */
    private fun fakeBox(body: (Socket, OcbwLink.Session) -> Unit) {
        thread(isDaemon = true) {
            runCatching {
                server.accept().use { s ->
                    val session = OcbwLink.boxHandshake(s.getInputStream(), s.getOutputStream(), key)
                    body(s, session)
                }
            }
        }
    }

    private fun waitUntil(
        ms: Long,
        cond: () -> Boolean,
    ) {
        val end = System.nanoTime() + ms * 1_000_000
        while (!cond()) {
            if (System.nanoTime() > end) fail("not within $ms ms")
            Thread.sleep(10)
        }
    }

    private companion object {
        /**
         * The longest silence a head unit's own Wi-Fi scan made on the benches: 30 Nov, 21:45, the box's last record at
         * 14.225 and the AAOS emulator's scan results at 18.828 (Carlink had closed the link at 3 s, at 17.227).
         */
        const val LONGEST_SCAN_SILENCE_MS = 4_603L

        /** The scaled test's time: a fifth of the rule's. */
        const val SCALE = 5L

        /** A key ChaCha20-Poly1305 refuses (it takes 32 bytes): its init throws InvalidKeyException, which no socket throws. */
        const val BROKEN_KEY_LEN = 5

        /** One write far past what loopback's socket buffers take, so it holds the line while the box doesn't read. */
        const val LONG_WRITE = 32 shl 20
    }
}
