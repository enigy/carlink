package com.carlink.ocbm

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.carlink.convert.InstallerImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/** Real pinned packages, fake management responses. No client, adapter, USB or firmware commands. */
@RunWith(AndroidJUnit4::class)
class PublishedUpgradeTest :
    UpdateHost,
    UpdateBox {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val install = MutableStateFlow<OneFileInstall?>(null)
    private val sent = CopyOnWriteArrayList<String>()

    @Volatile private var kept: FirstStep? = null

    @Volatile private var reply = "none"

    @Volatile private var proven = false

    @Volatile private var confirmed = false

    @Volatile private var room = 6000
    private val session =
        AdapterUpdateSession(
            this,
            AdapterUpdateStore(context, bench = false),
            install,
            scope,
            AdapterUpdateSession.Switches(true, true),
            AdapterUpdateSession.Timing(pollMs = 50),
        )

    override fun box() = this

    override fun notNow(): String? = null

    override fun updated() = Unit

    override fun carriedCarPlay() = proven

    override fun confirmInstall(): Int {
        confirmed = true
        return 0
    }

    override fun firstStep() = kept

    override fun keepFirstStep(step: FirstStep?) {
        kept = step
    }

    override val takesUpdates = true

    override fun selfTest() = "PASSED in 4 s"

    override fun info() = """{"rootfs_free_kb":$room,"update":"$reply"}"""

    override fun push(
        path: String,
        bytes: ByteArray,
        progress: (Long, Long) -> Unit,
    ): Result<Unit> {
        sent += InstallerImage.sha256Hex(bytes)
        return Result.success(Unit)
    }

    override fun update(
        sha256: String,
        timeoutMs: Long,
    ) = if (sha256 == sent.last()) 0 else 1

    @After fun close() = scope.cancel()

    private fun await(done: () -> Boolean) {
        val end = System.currentTimeMillis() + 8000
        while (!done()) {
            check(System.currentTimeMillis() < end) { "phase=" + session.phase.value + " offer=" + session.offer.value }
            Thread.sleep(15)
        }
    }

    private fun performUpdate(version: String) {
        val pin = AdapterUpdates.PINS.single { it.pkg.version == version }
        assumeTrue(File(context.cacheDir, "ocbm/" + pin.sha256 + ".tgz").isFile)
        await { (session.offer.value as? UpdateOffer.InPlace)?.pkg?.version == version }
        val count = sent.size
        reply = "none"
        session.update()
        await { session.phase.value == UpdatePhase.Installing(version) }
        assertEquals(count + 1, sent.size)
        assertEquals(pin.sha256, sent.last())
        session.reset()
        reply = "trial"
        session.onSubscribed()
        await { session.phase.value == UpdatePhase.Checking(version) }
        reply = "committed"
        await { session.phase.value == UpdatePhase.Updated(version) }
        install.value = requireNotNull(install.value).copy(version = version)
        session.dismiss()
    }

    @Test fun olderAdapterNeedsTwoDecisions() {
        install.value = OneFileInstall(InstallMode.FINAL, "2.7.0", "test")
        session.onSubscribed()
        performUpdate("2.7.1")
        await { (session.offer.value as? UpdateOffer.InPlace)?.pkg?.version == "3.0.0" }
        assertEquals(1, sent.size)
        performUpdate("3.0.0")
        await { session.offer.value == UpdateOffer.None }
    }

    @Test fun fallbackRequiresCarPlayThenConfirmationThenNewSession() {
        room = 1000
        install.value = OneFileInstall(InstallMode.TRIAL, "2.7.1", "test")
        session.onSubscribed()
        await { session.offer.value is UpdateOffer.FinishFirst }
        session.askToFinish()
        await { session.phase.value is UpdatePhase.Failed }
        assertTrue(!confirmed)
        session.dismiss()
        proven = true
        session.askToFinish()
        await { session.finishAsk.value != null }
        assertTrue(!confirmed)
        session.finish()
        await { confirmed }
        assertTrue(sent.isEmpty())
        session.reset()
        room = 6000
        install.value = OneFileInstall(InstallMode.FINAL, "2.7.1", "test")
        session.onSubscribed()
        performUpdate("3.0.0")
        await { session.offer.value == UpdateOffer.None }
    }
}
