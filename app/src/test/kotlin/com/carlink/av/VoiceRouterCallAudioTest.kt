package com.carlink.av

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.carlink.ocbm.seam.SeamCrypto
import com.carlink.ocbm.seam.VoiceTag
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * [VoiceRouter.callAudioUp]: the call's audio as [VoiceRouter.isCallActive] reports it, read without the sink map's lock.
 * The steering-wheel watch's gate ([SWC]) reads it on the main thread as a press arrives, before the session runs the HUD
 * service's skip, so it must answer while that lock is held for a sink's setup.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class VoiceRouterCallAudioTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    /** Ends the voice stream: the consume thread then releases every sink and returns. */
    private val streamEnds = CountDownLatch(1)

    /** Lets a call sink's setup, held in onCallAudio, finish. */
    private val setupMayFinish = CountDownLatch(1)

    private val routers = mutableListOf<VoiceRouter>()
    private val threads = mutableListOf<Thread>()

    @After
    fun tearDown() {
        setupMayFinish.countDown()
        streamEnds.countDown()
        threads.forEach { it.join(WAIT_MS) }
        routers.forEach { it.stop() }
    }

    /** One tagged access unit of [atype]: 20 ms of silent PCM (a phone call's downlink for telephony). */
    private fun au(
        atype: Int,
        rate: Int = 16_000,
        channels: Int = 1,
    ): ByteArray = VoiceTag.wrap(ByteArray(rate / 50 * 2 * channels), VoiceTag.Fmt(rate, channels, atype, SeamCrypto.CODEC_PCM))

    /** [router] consumes [stream] on a thread of its own, the stream held open after it until [streamEnds]. */
    private fun consume(
        router: VoiceRouter,
        stream: ByteArray,
    ): Thread {
        routers += router
        router.start()
        return thread(name = "voice-consume-test") { router.consume(HeldOpen(stream, streamEnds)) }.also { threads += it }
    }

    /** [read] on a thread of its own, so a read that waits fails the test by timing out instead of hanging it. */
    private fun <T> onOwnThread(read: () -> T): Pair<FutureTask<T>, Thread> {
        val task = FutureTask(read)
        return task to thread(name = "voice-read-test") { task.run() }.also { threads += it }
    }

    /** Whether [t] comes to wait for a lock within [WAIT_MS]. */
    private fun waitsForLock(t: Thread): Boolean {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(WAIT_MS)
        while (t.state != Thread.State.BLOCKED) {
            if (t.state == Thread.State.TERMINATED || System.nanoTime() > deadline) return false
            Thread.sleep(1)
        }
        return true
    }

    @Test
    fun `the call's audio is up from its sink's setup to its release, as isCallActive says`() {
        val callAudio = CountDownLatch(1)
        val router = VoiceRouter(ctx, onDuck = {}, onCallAudio = { callAudio.countDown() })
        assertFalse(router.callAudioUp)
        val consumer = consume(router, au(SeamCrypto.ATYPE_TELEPHONY))
        assertTrue("the call's sink is set up", callAudio.await(WAIT_MS, TimeUnit.MILLISECONDS))
        assertTrue(router.callAudioUp)
        assertTrue("isCallActive agrees once its lock is free", router.isCallActive())

        streamEnds.countDown()
        consumer.join(WAIT_MS)
        assertFalse("the stream ended, so every sink was released", router.callAudioUp)
        assertFalse(router.isCallActive())
    }

    @Test
    fun `callAudioUp answers while a call sink's setup holds the sink map's lock, where isCallActive waits for it`() {
        val inSetup = CountDownLatch(1)
        // onCallAudio runs inside a new call sink's setup, under the sink map's lock. Held here, it stands in for a focus
        // request or an AudioTrack build that takes its time: until the test lets it finish (tearDown at the latest), so
        // longer than any of the test's waits, and a read that takes the lock times out.
        val router =
            VoiceRouter(
                ctx,
                onDuck = {},
                onCallAudio = {
                    inSetup.countDown()
                    setupMayFinish.await()
                },
            )
        consume(router, au(SeamCrypto.ATYPE_TELEPHONY))
        assertTrue("the call's sink is being set up", inSetup.await(WAIT_MS, TimeUnit.MILLISECONDS))

        val (up, _) = onOwnThread { router.callAudioUp }
        assertTrue("answered with the lock held", up.get(WAIT_MS, TimeUnit.MILLISECONDS))

        val (active, asker) = onOwnThread { router.isCallActive() }
        assertTrue("isCallActive waits for the lock", waitsForLock(asker))
        assertFalse(active.isDone)
        setupMayFinish.countDown()
        assertTrue("then agrees", active.get(WAIT_MS, TimeUnit.MILLISECONDS))
    }

    @Test
    fun `Siri's sink leaves it down`() {
        val speaking = CountDownLatch(1)
        val router = VoiceRouter(ctx, onDuck = {}, onAssistant = { if (it) speaking.countDown() })
        consume(router, au(SeamCrypto.ATYPE_SPEECH_RECOGNITION))
        assertTrue("Siri's sink is set up", speaking.await(WAIT_MS, TimeUnit.MILLISECONDS))
        assertFalse(router.callAudioUp)
        assertFalse(router.isCallActive())
    }

    /** Serves [bytes], then holds the stream open until [ends], then ends it. */
    private class HeldOpen(
        bytes: ByteArray,
        private val ends: CountDownLatch,
    ) : InputStream() {
        private val data = ByteArrayInputStream(bytes)

        override fun read(): Int = data.read().takeIf { it >= 0 } ?: endOfStream()

        override fun read(
            b: ByteArray,
            off: Int,
            len: Int,
        ): Int {
            val n = data.read(b, off, len)
            return if (n >= 0) n else endOfStream()
        }

        private fun endOfStream(): Int {
            ends.await(WAIT_MS, TimeUnit.MILLISECONDS)
            return -1
        }
    }

    private companion object {
        /** Each wait's bound: a test that would hang fails instead. */
        const val WAIT_MS = 5_000L
    }
}
