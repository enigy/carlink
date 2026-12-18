package com.carlink.convert

import com.carlink.ocbm.FakeTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import me.jahnen.libaums.core.fs.FileSystem
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

internal abstract class ConversionHarness(
    real: ImageSupplier? = null,
) {
    protected val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    protected val images = FakeImages(Random(11).nextBytes(120_000))
    protected val usb = FakeUsb()
    protected val timing =
        StockConversion.Timing(
            readMs =
                if (real ==
                    null
                ) {
                    400
                } else {
                    3000
                },
            heartbeatMs = 50,
            deadlineMs = if (real == null) 700 else 25000,
            searchMs = 200,
            pollMs = 20,
            openDelayMs = 30,
            stockMs = 300,
        )
    protected val conversion = StockConversion(real ?: images, conversionOn = true, scope = scope, usb = usb, timing = timing, benchStick = false)
    protected val adapter = FakeTransport()

    // The sticks on USB by device name, and the bridge sessions the manager opened for them.
    protected val sticks = ConcurrentHashMap<String, MemoryStick>()
    protected val bridges = ConcurrentHashMap<String, FakeStickTransport>()

    init {
        usb.onOpen = ::openForTest
    }

    @After
    fun tearDown() {
        conversion.reset()
        scope.cancel()
    }

    protected fun attach() {
        assertTrue(conversion.claim("1314:1520"))
        conversion.attach(adapter, "1314:1520")
        assertEquals(ConversionPhase.Reading("1314:1520"), conversion.phase.value)
    }

    protected fun attachAndAnswer(version: String = "2025.10.15.1127CAY") {
        attach()
        adapter.feed(frame(0xCC, version + "\u0000"))
        adapter.feed(frame(0x19, """{"uuid":"651e","productType":"A15W"}"""))
    }

    protected fun toWaitingForStick() {
        attachAndAnswer()
        awaitPhase<ConversionPhase.Offered>()
        conversion.convert()
        awaitPhase<ConversionPhase.WaitingForStick>()
    }

    /** Through the write and the replug: the adapter is away installing. Returns the stick it took. */
    protected fun toInstalling(): MemoryStick {
        toWaitingForStick()
        adapter.killLink()
        val stick = MemoryStick.superfloppy(64)
        plugStick(stick, STICK)
        awaitPhase<ConversionPhase.ReplugAdapter>(timeoutMs = 10_000)
        usb.devices.remove(STICK)
        awaitPhase<ConversionPhase.AdapterUnplugged>()
        seenGone()
        usb.devices[ADAPTER] = 0x1314 to 0x1520 // plugged back in
        awaitPhase<ConversionPhase.InstallingFromStick>()
        usb.devices.remove(ADAPTER)
        return stick
    }

    /** The stick shows up on USB as [name], with its attach broadcast: the conversion takes it and the manager opens it. */
    protected fun plugStick(
        stick: MemoryStick,
        name: String,
    ) {
        sticks[name] = stick
        // Asked before the stick is on USB: once it is, the conversion's own look-out (every pollMs) may take it
        // ahead of the broadcast, and the question would race it. Either way it is taken once.
        assertTrue("wanted: $name in ${conversion.phase.value}", conversion.wantsStick(0x1d6b, 0xa4a5, name))
        usb.devices[name] = ADAPTER_STICK
        conversion.stickAttached(0x1d6b, 0xa4a5, name)
    }

    /** The manager's side of [ConversionUsb.openStick]: the stick's bridge session, handed back. */
    protected fun openForTest(name: String) {
        val bridge = sticks[name]?.let(::FakeStickTransport)
        bridge?.let { bridges[name] = it }
        conversion.stickOpened(bridge)
    }

    /** True once nothing more is written to [t]: its heartbeat stopped, so the link was let go. */
    protected fun quietAfter(t: FakeTransport): Boolean {
        Thread.sleep(150) // the close runs on another thread
        t.written.clear()
        Thread.sleep(250) // five heartbeats' time
        return t.written.isEmpty()
    }

    /** Off USB until the look-out has looked twice more: the second look began after now, so it saw the adapter gone. */
    protected fun seenGone() {
        val looks = usb.adapterLooks.get()
        waitUntil(PHASE_WAIT_MS) { usb.adapterLooks.get() >= looks + 2 }
    }

    protected inline fun <reified T : ConversionPhase> awaitPhase(
        timeoutMs: Long = PHASE_WAIT_MS,
        crossinline where: (T) -> Boolean = { true },
    ): T {
        waitUntil(timeoutMs) { (conversion.phase.value as? T)?.let(where) == true }
        return conversion.phase.value as T
    }

    protected fun waitUntil(
        timeoutMs: Long,
        done: () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!done()) {
            if (System.currentTimeMillis() > deadline) fail("timed out; phase ${conversion.phase.value}")
            Thread.sleep(10)
        }
    }

    /** Everything written so far (after [waitMs] more), parsed back into frames as the adapter would. */
    protected fun writtenFrames(waitMs: Long): List<Pair<Int, ByteArray>> {
        Thread.sleep(waitMs)
        val out = mutableListOf<Pair<Int, ByteArray>>()
        val parser = StockFrames({ type, payload -> out += type to payload }, maxPayload = Int.MAX_VALUE)
        while (true) parser.push(adapter.written.poll() ?: break)
        return out
    }

    protected fun frame(
        type: Int,
        payload: String,
    ): ByteArray {
        val body = payload.toByteArray(Charsets.US_ASCII)
        val head =
            ByteBuffer
                .allocate(16)
                .order(ByteOrder.LITTLE_ENDIAN)
                .putInt(0x55AA55AA)
                .putInt(body.size)
                .putInt(type)
                .putInt(type.inv())
                .array()
        return head + body
    }

    protected fun fat32(stick: MemoryStick): FileSystem = (StickVolume.open(stick) as StickVolume.Fat32).fs

    protected fun names(fs: FileSystem): List<String> = fs.rootDirectory.listFiles().map { it.name }

    protected fun read(
        fs: FileSystem,
        name: String,
    ): ByteArray {
        val file = fs.rootDirectory.search(name)
        assertNotNull("$name is on the stick", file)
        val out = ByteArray(file!!.length.toInt())
        file.read(0, ByteBuffer.wrap(out))
        return out
    }

    protected fun put(
        fs: FileSystem,
        name: String,
        bytes: ByteArray,
    ) {
        val file = fs.rootDirectory.createFile(name)
        file.write(0, ByteBuffer.wrap(bytes))
        file.close()
    }

    protected class FakeImages(
        @Volatile var image: ByteArray?,
    ) : ImageSupplier {
        @Volatile var broken = false

        override val benchFolder: String = "/bench/ocbm"

        override fun available(): Boolean = image != null

        override fun obtain(progress: (done: Long, total: Long) -> Unit): Result<ByteArray> {
            val bytes = image
            if (broken || bytes == null) return Result.failure(IOException("The installer's SHA-256 does not match. Nothing was written."))
            progress(bytes.size.toLong(), bytes.size.toLong())
            return Result.success(bytes)
        }
    }

    /** USB as the manager sees it: device names and their ids, and the searches asked of it. */
    protected class FakeUsb : ConversionUsb {
        val devices = ConcurrentHashMap<String, Pair<Int, Int>>()
        val searches = AtomicInteger()
        val opened = CopyOnWriteArrayList<String>()

        // Looks that would see a stock adapter: only the replug look-out's, as the stick look-out takes sticks.
        val adapterLooks = AtomicInteger()

        @Volatile var onOpen: ((String) -> Unit)? = null

        override fun attached(accepts: (vendorId: Int, productId: Int) -> Boolean): Set<String> {
            val seen = devices.filterValues { (vendor, product) -> accepts(vendor, product) }.keys.toSet()
            if (accepts(0x1314, 0x1520)) adapterLooks.incrementAndGet()
            return seen
        }

        override fun searchAgain() {
            searches.incrementAndGet()
        }

        override fun openStick(deviceName: String) {
            opened += deviceName
            onOpen?.invoke(deviceName)
        }
    }

    protected companion object {
        // How long a wait for a phase (or a condition) gives it before failing: margin only, as it returns as soon
        // as the phase arrives. The 6 Nov builder failure was a race, not slowness ([seenGone]).
        const val PHASE_WAIT_MS = 5_000L

        const val EARLIER = "/dev/bus/usb/001/004"
        const val STICK = "/dev/bus/usb/001/007"
        const val AGAIN = "/dev/bus/usb/001/009"
        const val ADAPTER = "/dev/bus/usb/001/011"
        val ADAPTER_STICK = 0x1d6b to 0xa4a5
    }
}
