package com.carlink.ocbm

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/** Updating the adapter in use: from the tap to each outcome the adapter can report, over a fake adapter. */
@RunWith(RobolectricTestRunner::class)
class AdapterUpdateSessionTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val install = MutableStateFlow<OneFileInstall?>(OneFileInstall(InstallMode.TRIAL, "1.0.0"))
    private val pkg = UpdatePackage(version = "1.1.0", fromMin = "1.0.0", needKb = 387)

    @Volatile private var box: FakeBox? = FakeBox()

    @Volatile private var notNow: String? = null
    private val updated = AtomicInteger()

    @Volatile private var carriedCarPlay = true

    @Volatile private var confirmAck: Int? = 0
    private val confirms = AtomicInteger()
    private lateinit var session: AdapterUpdateSession

    @After
    fun tearDown() {
        scope.cancel()
    }

    /** MGMT_INFO as ocbmd writes the fields the update reads (enigy/ocbm f8f18c8). */
    private fun info(
        update: String = "none",
        result: String = "",
        freeKb: Int = 1252,
    ) = """{"rootfs_free_kb":$freeKb,"install":"trial","update":"$update","update_result":"$result"}"""

    private class FakeBox : UpdateBox {
        @Volatile override var takesUpdates = true

        @Volatile var infoJson: String? = null
        val pushed = CopyOnWriteArrayList<Pair<String, ByteArray>>()
        val started = CopyOnWriteArrayList<String>()

        @Volatile var pushResult: Result<Unit> = Result.success(Unit)

        @Volatile var ack: Int? = 0

        @Volatile var selfTestLine: String? = "PASSED in 4 s"

        override fun info(): String? = infoJson

        override fun push(
            path: String,
            bytes: ByteArray,
            progress: (done: Long, total: Long) -> Unit,
        ): Result<Unit> {
            pushed.add(path to bytes)
            progress(bytes.size.toLong(), bytes.size.toLong())
            return pushResult
        }

        override fun update(
            sha256: String,
            timeoutMs: Long,
        ): Int? {
            started.add(sha256)
            return ack
        }

        override fun selfTest(): String? = selfTestLine
    }

    private class FakeSupplier(
        @Volatile var pkgs: List<UpdatePackage>,
        @Volatile var bytes: Result<ByteArray> = Result.success(UpdateFixtures.PACKAGE_1_1_0),
        /** Each package's bytes by version, where they aren't [bytes]. */
        private val byVersion: Map<String, ByteArray> = emptyMap(),
    ) : UpdateSupplier {
        /** The versions asked for, in order. */
        val asked = CopyOnWriteArrayList<String>()

        override fun known(): List<UpdatePackage> = pkgs

        override fun obtain(
            version: String,
            progress: (done: Long, total: Long) -> Unit,
        ): Result<ByteArray> {
            asked.add(version)
            return byVersion[version]?.let { Result.success(it) } ?: bytes
        }
    }

    private fun start(
        supplier: UpdateSupplier = FakeSupplier(listOf(pkg)),
        enabled: Boolean = true,
        timing: AdapterUpdateSession.Timing = AdapterUpdateSession.Timing(pollMs = 20, deadlineMs = 20_000, startMs = 100),
    ): AdapterUpdateSession {
        box?.infoJson = box?.infoJson ?: info()
        session =
            AdapterUpdateSession(
                host =
                    object : UpdateHost {
                        override fun box(): UpdateBox? = box

                        override fun notNow(): String? = notNow

                        override fun updated() {
                            updated.incrementAndGet()
                        }

                        override fun carriedCarPlay(): Boolean = carriedCarPlay

                        override fun confirmInstall(): Int? {
                            confirms.incrementAndGet()
                            return confirmAck
                        }
                    },
                packages = supplier,
                install = install,
                scope = scope,
                switches = AdapterUpdateSession.Switches(enabled = enabled, canFinish = true),
                timing = timing,
            )
        session.onSubscribed()
        return session
    }

    /** Start an update to [pkg] and wait until the adapter has it and is installing it. */
    private fun sendIt(): FakeBox {
        waitUntil(2000) { session.offer.value is UpdateOffer.InPlace }
        session.update()
        waitUntil(2000) { session.phase.value is UpdatePhase.Installing }
        return box!!
    }

    /** The adapter restarts into the update: its link ends, and a new one comes up saying [infoJson]. */
    private fun restart(infoJson: String) {
        box = null
        session.reset()
        assertEquals(UpdatePhase.Restarting("1.1.0"), session.phase.value)
        box = FakeBox().also { it.infoJson = infoJson }
        session.onSubscribed()
    }

    @Test
    fun `an update that passes its self-test goes from the tap to updated`() {
        start()
        val b = sendIt()
        assertEquals(AdapterUpdates.BOX_PATH, b.pushed.single().first)
        assertArrayEquals(UpdateFixtures.PACKAGE_1_1_0, b.pushed.single().second)
        assertEquals(UpdateFixtures.PACKAGE_1_1_0_SHA256, b.started.single())

        b.infoJson = info(update = "installing")
        Thread.sleep(100) // shows that "installing" changes nothing
        assertEquals(UpdatePhase.Installing("1.1.0"), session.phase.value)

        restart(info(update = "trial"))
        waitUntil(2000) { session.phase.value == UpdatePhase.Checking("1.1.0") }
        box?.infoJson = info(update = "committed", result = "committed 1.1.0 ocbm eec9db5 (from 1.0.0 ocbm f8f18c8)")
        waitUntil(2000) { session.phase.value == UpdatePhase.Updated("1.1.0") }
        // Updated is published just before host.updated() runs, on the session's thread: wait for the read.
        waitUntil(2000) { updated.get() >= 1 }
        assertEquals("the install is read again, for its new version", 1, updated.get())

        session.dismiss()
        assertEquals(UpdatePhase.Idle, session.phase.value)
    }

    @Test
    fun `an update that fails its self-test ends on the version the adapter kept, with its reason`() {
        start()
        sendIt()
        restart(info(update = "trial"))
        waitUntil(2000) { session.phase.value is UpdatePhase.Checking }
        // The self-test failed: the adapter puts 1.0.0 back and restarts again.
        restart(info(update = "rolled_back", result = "rolled_back 1.1.0 ocbm eec9db5: its start-up self-test failed (kept 1.0.0 ocbm f8f18c8)"))
        waitUntil(2000) { session.phase.value is UpdatePhase.Kept }
        assertEquals(UpdatePhase.Kept("1.0.0", "its start-up self-test failed", "1.1.0"), session.phase.value)
        assertEquals(0, updated.get())
    }

    @Test
    fun `a refused package ends the update with the adapter's reason`() {
        start()
        val b = sendIt()
        b.infoJson = info(update = "refused", result = "refused 1.1.0 ocbm eec9db5: An update is already in its trial on this adapter.")
        waitUntil(2000) { session.phase.value is UpdatePhase.Refused }
        assertEquals(UpdatePhase.Refused("An update is already in its trial on this adapter."), session.phase.value)
    }

    @Test
    fun `nothing is sent while the car is moving or a call is on`() {
        start()
        waitUntil(2000) { session.offer.value is UpdateOffer.InPlace }
        notNow = "The car is moving. Park, then update the adapter."
        assertEquals(notNow, session.notNowReason())
        session.update()
        assertEquals(UpdatePhase.Failed("The update didn't start", "The car is moving. Park, then update the adapter."), session.phase.value)
        Thread.sleep(100) // shows that nothing goes out
        assertTrue(box!!.pushed.isEmpty())
    }

    @Test
    fun `a package that can't be had, sent or started fails, and the adapter is left as it was`() {
        val supplier = FakeSupplier(listOf(pkg), Result.failure(IOException("HTTP 404 from the release")))
        start(supplier)
        waitUntil(2000) { session.offer.value is UpdateOffer.InPlace }
        session.update()
        waitUntil(2000) { session.phase.value is UpdatePhase.Failed }
        assertEquals("Couldn't get the update", (session.phase.value as UpdatePhase.Failed).title)
        assertTrue(box!!.pushed.isEmpty())

        session.dismiss()
        supplier.bytes = Result.success(UpdateFixtures.PACKAGE_1_1_0)
        box!!.pushResult = Result.failure(IllegalStateException("push /tmp/ocbm-update.tgz: no answer to FILE_CLOSE"))
        session.update()
        waitUntil(2000) { session.phase.value is UpdatePhase.Failed }
        assertEquals("Couldn't send the update", (session.phase.value as UpdatePhase.Failed).title)
        assertTrue("nothing is started after a failed push", box!!.started.isEmpty())

        session.dismiss()
        box!!.pushResult = Result.success(Unit)
        box!!.ack = 1
        session.update()
        waitUntil(2000) { session.phase.value is UpdatePhase.Failed }
        assertEquals("The adapter didn't start the update", (session.phase.value as UpdatePhase.Failed).title)
    }

    @Test
    fun `a package that isn't the version offered is not sent`() {
        start(FakeSupplier(listOf(pkg.copy(version = "1.2.0"))))
        waitUntil(2000) { session.offer.value is UpdateOffer.InPlace }
        session.update()
        waitUntil(2000) { session.phase.value is UpdatePhase.Failed }
        assertTrue((session.phase.value as UpdatePhase.Failed).body.startsWith("The package isn't OCBM 1.2.0 (it says 1.1.0)."))
        assertTrue(box!!.pushed.isEmpty())
    }

    @Test
    fun `an adapter not back with an outcome by the deadline did not update`() {
        start(timing = AdapterUpdateSession.Timing(pollMs = 20, deadlineMs = 500, startMs = 100))
        sendIt()
        box = null
        session.reset()
        waitUntil(3000) { session.phase.value is UpdatePhase.Failed }
        assertEquals("The update didn't happen", (session.phase.value as UpdatePhase.Failed).title)
    }

    @Test
    fun `an earlier update's outcome is not taken for this session's`() {
        box!!.infoJson = info(update = "committed", result = "committed 1.0.0 ocbm f8f18c8 (from 0.9.0 ocbm old)")
        start()
        waitUntil(2000) { session.offer.value is UpdateOffer.InPlace }
        assertEquals(UpdatePhase.Idle, session.phase.value)
    }

    @Test
    fun `the offer follows the install as it is read, and the free flash the adapter reports`() {
        install.value = null
        box!!.infoJson = info(freeKb = 300)
        start()
        Thread.sleep(100) // shows that nothing is offered before the install is known
        assertEquals(UpdateOffer.None, session.offer.value)
        install.value = OneFileInstall(InstallMode.TRIAL, "1.0.0")
        waitUntil(2000) { session.offer.value is UpdateOffer.FinishFirst }
        install.value = OneFileInstall(InstallMode.CONFIRMED, "1.0.0")
        waitUntil(2000) { session.offer.value is UpdateOffer.AfterThisDrive }
        session.update()
        Thread.sleep(100) // shows that the tap starts nothing while the install finishes
        assertEquals(UpdatePhase.Idle, session.phase.value)
        assertTrue(box!!.pushed.isEmpty())
    }

    @Test
    fun `a final install read short of room while its finish frees it is read again until the package fits`() {
        // 9 Nov bench: 2728 KB free at the first connect after the finish, 4128 KB two minutes later.
        install.value = OneFileInstall(InstallMode.FINAL, "1.0.0")
        box!!.infoJson = info(freeKb = 300)
        start(timing = AdapterUpdateSession.Timing(pollMs = 20, deadlineMs = 20_000, startMs = 100, roomRecheckMs = 50, roomRecheckForMs = 2_000))
        waitUntil(2000) { session.offer.value is UpdateOffer.CannotTake }
        box!!.infoJson = info(freeKb = 4128)
        waitUntil(2000) { session.offer.value is UpdateOffer.InPlace }
    }

    /** A trial adapter with [pkg] and too little room for it: the offer is to finish the install first. */
    private fun withoutRoom() {
        box!!.infoJson = info(freeKb = 300)
        start()
        waitUntil(2000) { session.offer.value is UpdateOffer.FinishFirst }
    }

    @Test
    fun `without room, a proven trial asks to finish, and yes sends the install confirm and nothing else`() {
        withoutRoom()
        session.askToFinish()
        waitUntil(2000) { session.finishAsk.value != null }
        assertEquals(0, confirms.get())
        session.finish()
        waitUntil(2000) { confirms.get() == 1 }
        assertEquals(null, session.finishAsk.value)
        assertEquals(UpdatePhase.Idle, session.phase.value)
        assertTrue("the update waits for the finish: nothing is sent", box!!.pushed.isEmpty() && box!!.started.isEmpty())
    }

    @Test
    fun `no leaves the update uninstalled and says why, with nothing written`() {
        withoutRoom()
        session.askToFinish()
        waitUntil(2000) { session.finishAsk.value != null }
        session.declineFinish()
        val phase = session.phase.value as UpdatePhase.Failed
        assertEquals("The update wasn't installed", phase.title)
        assertTrue(phase.body.startsWith("It needs about 387 KB of flash, and this adapter has 300 KB free."))
        assertEquals(0, confirms.get())
        assertTrue(box!!.pushed.isEmpty())
    }

    @Test
    fun `a trial that hasn't proven itself is refused with the reason, before anything is asked`() {
        box!!.selfTestLine = "FAILED after 60 s: ocbmd is not running"
        withoutRoom()
        session.askToFinish()
        waitUntil(2000) { session.phase.value is UpdatePhase.Failed }
        assertTrue((session.phase.value as UpdatePhase.Failed).body.contains("self-test"))
        session.dismiss()

        box!!.selfTestLine = "PASSED in 4 s"
        carriedCarPlay = false
        session.askToFinish()
        waitUntil(2000) { session.phase.value is UpdatePhase.Failed }
        assertTrue((session.phase.value as UpdatePhase.Failed).body.contains("CarPlay"))
        assertEquals(null, session.finishAsk.value)
        assertEquals(0, confirms.get())
        assertTrue(box!!.pushed.isEmpty())
    }

    @Test
    fun `a confirm the adapter refuses or doesn't answer is said so`() {
        withoutRoom()
        confirmAck = 1
        session.askToFinish()
        waitUntil(2000) { session.finishAsk.value != null }
        session.finish()
        waitUntil(2000) { session.phase.value is UpdatePhase.Failed }
        assertEquals(UpdatePhase.Failed("The install didn't finish", "The adapter refused it. Nothing was changed."), session.phase.value)
    }

    @Test
    fun `with updates off, or an adapter without CAP_UPDATE, nothing is offered`() {
        start(enabled = false)
        Thread.sleep(200) // shows that the offer stays empty
        assertEquals(UpdateOffer.None, session.offer.value)

        box!!.takesUpdates = false
        start()
        Thread.sleep(200)
        assertEquals(UpdateOffer.None, session.offer.value)
    }

    @Test
    fun `a bench update says whether it started, so the bench follows only its own`() {
        start()
        assertFalse("not a package", session.benchUpdate(byteArrayOf(1, 2, 3)))
        assertEquals(UpdatePhase.Idle, session.phase.value)

        assertTrue(session.benchUpdate(UpdateFixtures.PACKAGE_1_1_0))
        waitUntil(2000) { session.phase.value is UpdatePhase.Installing }
        assertFalse("one already in flight", session.benchUpdate(UpdateFixtures.PACKAGE_1_1_0))
        assertEquals("only the first was sent", 1, box!!.pushed.size)
    }

    // ---- two-step updates (the owner, 1 Dec) ----------------------------------------------------------

    /** Made-up pins: the step every older adapter takes, and the next release, which updates from it only. */
    private val stepOne = UpdatePackage(version = "2.7.1", fromMin = "1.0.1", needKb = 387)
    private val stepTwo = UpdatePackage(version = "2.8.0", fromMin = "2.7.1", needKb = 387)

    private fun twoSteps() =
        FakeSupplier(
            listOf(stepTwo, stepOne),
            byVersion = listOf(stepOne, stepTwo).associate { it.version to UpdateFixtures.packageOf(it.version, it.fromMin, it.needKb) },
        )

    /** A final install on [version], by the made-up serial and install id a first step is remembered for ([OneFileInstall.recordKey]). */
    private fun finalOn(
        version: String,
        serial: String = "ABC",
        installId: String = "0123456789abcdef",
    ) = OneFileInstall(InstallMode.FINAL, version, serial = serial, installId = installId)

    @Test
    fun `an older adapter takes the step first, and the next is offered after its commit as step 2 of 2 with its own confirm, never started by itself`() {
        install.value = finalOn("2.6.5")
        val supplier = twoSteps()
        start(supplier)
        waitUntil(2000) { session.offer.value is UpdateOffer.InPlace }
        assertEquals(UpdateOffer.InPlace(stepOne, UpdateStep(of = 2, last = stepTwo, have = "2.6.5")), session.offer.value)
        session.update()
        waitUntil(2000) { session.phase.value is UpdatePhase.Installing }
        assertEquals(listOf("2.7.1"), supplier.asked)
        assertEquals(UpdatePackageFile.read(box!!.pushed.single().second)?.version, "2.7.1")

        // The adapter restarts into 2.7.1 and commits it.
        box = null
        session.reset()
        box = FakeBox().also { it.infoJson = info(update = "committed", result = "committed 2.7.1 ocbm a (from 2.6.5 ocbm b)") }
        session.onSubscribed()
        waitUntil(2000) { session.phase.value == UpdatePhase.Updated("2.7.1") }
        waitUntil(2000) { updated.get() >= 1 }
        install.value = finalOn("2.7.1") // host.updated() reads the install again: the same install, on the step's version

        // Step 2 is offered on its own, saying so (the owner, 1 Dec): in place, with nothing sent until the driver's own Update.
        waitUntil(2000) { session.offer.value == UpdateOffer.InPlace(stepTwo, UpdateStep(of = 2, last = stepTwo, have = "2.7.1", at = 2)) }
        Thread.sleep(200) // shows that nothing goes out by itself
        assertTrue(box!!.pushed.isEmpty() && box!!.started.isEmpty())
        session.dismiss()
        Thread.sleep(100)
        assertTrue("OK on the outcome starts nothing either", box!!.pushed.isEmpty())
        assertEquals(listOf("2.7.1"), supplier.asked)

        session.update()
        waitUntil(2000) { session.phase.value == UpdatePhase.Installing("2.8.0") }
        assertEquals(listOf("2.7.1", "2.8.0"), supplier.asked)
        assertEquals("2.8.0", UpdatePackageFile.read(box!!.pushed.single().second)?.version)
    }

    @Test
    fun `an adapter already on the step's version takes the newest in one step, and says no step`() {
        install.value = finalOn("2.7.1")
        start(twoSteps())
        waitUntil(2000) { session.offer.value is UpdateOffer.InPlace }
        assertEquals(UpdateOffer.InPlace(stepTwo), session.offer.value)
    }

    @Test
    fun `after a first step, only the install it went to says step 2, not another adapter or a fresh install on that version`() {
        install.value = finalOn("2.6.5")
        start(twoSteps())
        waitUntil(2000) { session.offer.value is UpdateOffer.InPlace }
        session.update()
        waitUntil(2000) { session.phase.value is UpdatePhase.Installing }
        val second = UpdateOffer.InPlace(stepTwo, UpdateStep(of = 2, last = stepTwo, have = "2.7.1", at = 2))
        // Each change below changes the offer, so each wait sees the offer read for that install.
        install.value = finalOn("2.7.1", serial = "XYZ")
        waitUntil(2000) { session.offer.value == UpdateOffer.InPlace(stepTwo) }
        install.value = finalOn("2.7.1")
        waitUntil(2000) { session.offer.value == second }
        install.value = finalOn("2.7.1", installId = "fedcba9876543210") // this adapter installed again, from a stick
        waitUntil(2000) { session.offer.value == UpdateOffer.InPlace(stepTwo) }
    }

    @Test
    fun `an adapter that doesn't say its serial can't be told from another, so its next step says no step`() {
        install.value = OneFileInstall(InstallMode.FINAL, "2.6.5")
        start(twoSteps())
        waitUntil(2000) { session.offer.value is UpdateOffer.InPlace }
        session.update()
        waitUntil(2000) { session.phase.value is UpdatePhase.Installing }
        install.value = OneFileInstall(InstallMode.FINAL, "2.7.1")
        waitUntil(2000) { session.offer.value == UpdateOffer.InPlace(stepTwo) }
    }

    @Test
    fun `a final adapter short of room for the step is read again against the step's own figure`() {
        install.value = OneFileInstall(InstallMode.FINAL, "2.6.5")
        val big = stepOne.copy(needKb = 3349)
        box!!.infoJson = info(freeKb = 2000) // the next release alone (387 KB) would fit
        start(
            FakeSupplier(listOf(stepTwo, big)),
            timing = AdapterUpdateSession.Timing(pollMs = 20, deadlineMs = 20_000, startMs = 100, roomRecheckMs = 50, roomRecheckForMs = 2_000),
        )
        waitUntil(2000) { session.offer.value is UpdateOffer.CannotTake }
        assertEquals(big, session.offer.value.pkg)
        box!!.infoJson = info(freeKb = 4000)
        waitUntil(2000) { session.offer.value == UpdateOffer.InPlace(big, UpdateStep(2, stepTwo, "2.6.5")) }
    }

    private fun waitUntil(
        timeoutMs: Long,
        done: () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!done()) {
            if (System.currentTimeMillis() > deadline) fail("timed out; phase ${session.phase.value}, offer ${session.offer.value}")
            Thread.sleep(10)
        }
    }
}
