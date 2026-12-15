// Author: jrs04d (Carlink 4.05 contribution)
package com.carlink.av

import com.carlink.ocbm.seam.SeamPipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class MediaRefillDeadlineTest {
    @Test
    fun `only the first fresh PCM in a recovery starts the deadline`() {
        val deadline = MediaRefillDeadline()
        deadline.queued(now = 500, targetMs = 120)
        assertNull(deadline.remaining(now = 1000)) // initial prefill is unchanged
        deadline.arm()
        assertTrue(deadline.needsFirstWrite)
        assertFalse(deadline.hasFirstWrite)
        assertNull(deadline.remaining(now = 2000)) // an empty track cannot time out into playback
        deadline.queued(now = 2000, targetMs = 120)
        assertFalse(deadline.needsFirstWrite)
        assertTrue(deadline.hasFirstWrite)
        assertEquals(120L, deadline.remaining(now = 2000))
        deadline.queued(now = 2100, targetMs = 120)
        assertEquals(1L, deadline.remaining(now = 2119))
        assertEquals(0L, deadline.remaining(now = 2120))
    }

    @Test
    fun `full refill and a subsequent starvation clear the previous deadline`() {
        val deadline = MediaRefillDeadline()
        deadline.arm()
        deadline.queued(now = 2000, targetMs = 120)
        deadline.reset()
        assertNull(deadline.remaining(now = 2100))
        deadline.arm()
        deadline.queued(now = 2150, targetMs = 160)
        assertEquals(150L, deadline.remaining(now = 2160))
    }

    @Test
    fun `waiting reader wakes for recovery without another packet`() {
        val pipe = SeamPipe(4096)
        val executor = Executors.newSingleThreadExecutor()
        try {
            val result =
                executor.submit<Int> {
                    val owner = Thread.currentThread()
                    var waits = 0
                    pipe.beforeReadWait = {
                        assertEquals(owner, Thread.currentThread())
                        if (++waits == 2) pipe.write(byteArrayOf(42))
                        1L
                    }
                    pipe.read()
                }
            assertEquals(42, result.get(2, TimeUnit.SECONDS))
        } finally {
            pipe.close()
            executor.shutdownNow()
        }
    }

    @Test
    fun `closed pipe returns EOF without running recovery work`() {
        val pipe = SeamPipe(4096)
        pipe.beforeReadWait = { error("recovery work must not run after close") }
        pipe.close()
        assertEquals(-1, pipe.read())
    }
}
