package com.carlink.av

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioDiagnosticsTest {
    @Test fun countsFullScalePerChannelAcrossBuffers() {
        val d = AudioDiagnostics()
        assertNull(d.report())
        val frame = byteArrayOf(0, -1, 127, 0, 0, 0, -128, 0, 0)
        repeat(2) { d.pcm(frame, 1, 8, 2) }
        assertTrue(d.report()!!.contains("pcmSamples=8 peakAbs=32768 fullScale=4 fullScalePct=50.000000 maxRun=4"))
    }

    @Test fun handlesRtpWrapReorderingDuplicatesAndStreamChanges() {
        val d = AudioDiagnostics()
        d.packet(1, 65535, -1024, 1, true)
        d.packet(1, 0, 0, 22, true)
        d.packet(1, 2, 2048, 65, true)
        d.packet(1, 1, 1024, 66, true)
        d.packet(1, 2, 2048, 68, true)
        d.packet(1, 3, 5000, 87, true)
        d.packet(2, 90, 10, 1000, false)
        d.packet(2, 91, 50, 1010, false)
        d.resetStream()
        d.packet(2, 200, 10, 3000, true)
        assertTrue(d.report()!!.contains("rtpPackets=9 seqGaps=1 late=1 duplicates=1 aacStepChanges=1 hostGapMaxMs=43 arrivalsWithin1ms=1"))
    }

    @Test fun excludesArbitraryDeviceLabels() {
        assertEquals("phoneModel=unknown osVersion=unknown", audioDevice("iPhone with name", "27.3 extra"))
        assertEquals("phoneModel=iPhone17,1 osVersion=27.3", audioDevice("iPhone17,1", "27.3"))
    }
}
