package com.carlink.av

import android.media.MediaFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DecoderOutputTest {
    @Test
    fun `emulator range and standard keep unrecognized transfer code`() {
        val fields = mapOf("width" to 3360, "height" to 1344, "color-range" to 1, "color-standard" to 1, "color-transfer" to 2)
        val output = DecoderOutput.read(fields::get)
        assertEquals("Range · Full\nStandard · BT.709\nTransfer · Code 2", output.colors)
        assertEquals(
            "decoded=3360x1344 decoder=hevc sizeCheck=match colorRange=1 colorStandard=1 colorTransfer=2",
            output.report(3360, 1344, "hevc"),
        )
    }

    @Test
    fun `visible crop avoids mismatch from decoder padding`() {
        val fields =
            mapOf(
                "width" to 1936,
                "height" to 784,
                "crop-left" to 8,
                "crop-right" to 1927,
                "crop-top" to 4,
                "crop-bottom" to 771,
            )
        val output = DecoderOutput.read(fields::get)
        assertEquals("1920 × 768 decoded", output.description(1920, 768))
        assertTrue(output.report(1920, 768, "test").contains("sizeCheck=match"))
    }

    @Test
    fun `quick relaunch retaining native resolution is visible`() {
        val output = DecoderOutput(2400, 960)
        assertTrue(output.description(1440, 576).contains("Different from requested size"))
        assertTrue(output.report(1440, 576, "test").contains("decoded=2400x960 decoder=test sizeCheck=mismatch"))
    }

    @Test
    fun `missing metadata cannot claim a match or infer a range`() {
        val output = DecoderOutput.read { null }
        assertEquals(
            "decoded=unknown decoder=unknown sizeCheck=unknown colorRange=unknown colorStandard=unknown colorTransfer=unknown",
            output.report(1920, 768, "unknown"),
        )
        assertTrue(output.colors.contains("Range · Not reported"))
    }

    @Test
    fun `bad crop and wrong metadata type leave valid fields available`() {
        val fields = mapOf("width" to 1920, "height" to 768, "crop-left" to 9, "crop-right" to 3, "color-range" to 2, "color-transfer" to 3)
        val output = DecoderOutput.read { if (it == MediaFormat.KEY_COLOR_STANDARD) error("wrong type") else fields[it] }
        assertTrue(output.report(1920, 768, "test").contains("sizeCheck=unknown"))
        assertEquals("Range · Limited\nStandard · Not reported\nTransfer · SDR video", output.colors)
    }
}
