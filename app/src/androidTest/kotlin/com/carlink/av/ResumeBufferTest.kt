package com.carlink.av

import android.media.AudioAttributes
import android.os.SystemClock
import android.util.Log
import com.carlink.logging.ProbeLog
import com.carlink.ui.settings.MusicBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean

/** Exercise the production AudioTrack writer without a phone, music content or an audio focus request. */
class ResumeBufferTest {
    @Test(timeout = 15000)
    fun defaultReprimesOnLongGapsAndReturnsToEighty() {
        val recovery = MusicRecovery(MusicBuffer.DEFAULT)
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
        val track = MediaTrack(48000, 2, attrs, ProbeLog.silent(), recovery) { _, _, _ -> null }
        val events = mutableListOf<String>()
        val session = StreamPerformance("USB bridge", { recovery.report }, emit = events::add)
        track.performance = { session }
        val running = AtomicBoolean(true)
        val pcm = ByteArray(480 * 4) // 10 ms of stereo S16 silence

        fun feed() {
            assertTrue(track.write(pcm, 0, pcm.size, running, false))
        }
        try {
            repeat(18) { feed() }
            assertTrue(recovery.firstFillMs > 0)
            SystemClock.sleep(400)
            feed()
            assertEquals(0L, recovery.refills)
            repeat(3) {
                SystemClock.sleep(1150)
                feed()
                assertEquals(150, recovery.fillTargetMs)
                repeat(17) { feed() }
                assertEquals(80, recovery.fillTargetMs)
                assertEquals(80, recovery.targetMs)
                assertEquals(recovery.firstFillMs, recovery.appliedMs)
                Log.i("ResumeBufferTest", recovery.report)
            }
            assertEquals(3L, recovery.refills)
            assertEquals(3, events.count { "resume gapMs=" in it && "fillTargetMs=150" in it })
        } finally {
            running.set(false)
            track.release()
            session.finish()
        }
    }
}
