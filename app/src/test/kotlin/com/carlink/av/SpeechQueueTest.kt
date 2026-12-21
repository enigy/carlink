package com.carlink.av

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class SpeechQueueTest {
    @Test fun retriesBlockedAndPartialWritesBeforeLaterSpeech() {
        val q = SpeechQueue(48000, 2)
        val data = ByteArray(19200) { (it / 7).toByte() }
        val out = ByteArrayOutputStream()
        q.offer(data, 0, 9600, 0)
        q.drain(1) { _, _, _ -> 0 }
        assertEquals(9600, q.pending)
        q.drain(10) { b, o, _ ->
            out.write(b, o, 800)
            800
        }
        q.offer(data, 9600, 9600, 15)
        q.drain(20) { b, o, n ->
            out.write(b, o, n)
            n
        }
        assertArrayEquals(data, out.toByteArray())
        assertTrue(q.report().contains("discardedFrames=0 zeroWrites=1 partialWrites=1"))
    }

    @Test fun shortSiriPromptDrainsOnDeadlineWithoutNewInput() {
        val q = SpeechQueue(16000, 1)
        q.offer(ByteArray(320), 0, 320, 100)
        q.drain(149) { _, _, _ -> error("too soon") }
        assertEquals(320, q.pending)
        q.drain(150) { _, _, n -> n }
        assertEquals(0, q.pending)
        assertFalse(q.allowSilence(349))
        assertTrue(q.allowSilence(350))
    }

    @Test fun pendingSpeechPreventsKeepAliveAndExpiresOnStall() {
        val q = SpeechQueue(16000, 1)
        q.offer(ByteArray(1600), 0, 1600, 0)
        q.drain(250) { _, _, _ -> 0 }
        assertFalse(q.allowSilence(300))
        q.offer(ByteArray(1600) { 2 }, 0, 1600, 510)
        q.drain(511) { b, o, n ->
            assertEquals(2, b[o].toInt())
            n
        }
        assertTrue(q.report().contains("discardedFrames=800"))
        assertTrue(q.report().contains("expired=1"))
    }

    @Test fun wrappedWritesRemainOrderedAndBounded() {
        val q = SpeechQueue(8000, 1)
        val data = ByteArray(14000) { (it % 53).toByte() }
        val out = ByteArrayOutputStream()
        q.offer(data, 0, 7000, 0)
        q.drain(1) { b, o, _ ->
            out.write(b, o, 5000)
            5000
        }
        q.offer(data, 7000, 7000, 5)
        assertEquals(8000, q.pending)
        q.drain(10) { b, o, n ->
            out.write(b, o, n)
            n
        }
        assertArrayEquals(data.copyOf(13000), out.toByteArray())
        assertTrue(q.report().contains("discardedFrames=500"))
    }

    @Test fun deadTrackSignalsRebuild() {
        val q = SpeechQueue(16000, 1)
        q.offer(ByteArray(1600), 0, 1600, 0)
        assertFalse(q.drain(1) { _, _, _ -> -6 })
        assertEquals(1600, q.pending)
    }
}
