package com.carlink.ui.settings

import com.carlink.av.VideoCodecs
import com.carlink.ocbm.PixelRect
import com.carlink.ocbm.ViewAreaRule
import com.carlink.util.PanelGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectionTest {
    private val native = PanelGeometry(2400, 960, 60, PixelRect(0, 0, 2400, 960), 160, 13.4, "test")
    private val yes: (Int, Int, Int) -> VideoCodecs.Capabilities = { _, _, _ -> VideoCodecs.Capabilities("avc", "hevc") }

    @Test fun codecPolicy() {
        val hevc = LayoutConfig(scale = ProjectionScale.MAX, codec = CodecChoice.HEVC)
        val slow: (Int, Int, Int) -> VideoCodecs.Capabilities = { _, _, fps ->
            VideoCodecs.Capabilities("avc", if (fps == 30) "hevc" else null)
        }
        val lower = ProjectionResolver.resolve(native, hevc, slow)
        assertEquals(30, lower.panel.maxFps)
        assertEquals(3360, lower.panel.width)
        assertNull(lower.reason)
        assertNotNull(ProjectionResolver.resolve(native, hevc.copy(frameLimit = FrameLimit.SIXTY), slow).reason)
        val avc = hevc.copy(codec = CodecChoice.AVC)
        assertEquals(60, ProjectionResolver.resolve(native, avc, slow).panel.maxFps)
        assertNotNull(ProjectionResolver.resolve(native, avc) { _, _, _ -> VideoCodecs.Capabilities(null, "hevc") }.reason)
        assertFalse(CodecChoice.AVC.advertiseHevc(true, true))
        assertTrue(CodecChoice.AVC.advertiseHevc(true, false))
        assertFalse(CodecChoice.HEVC.advertiseHevc(false, true))
        assertEquals(LayoutConfig(music = MusicBuffer.MAXIMUM), avc.copy(music = MusicBuffer.MAXIMUM).defaults())
    }

    @Test fun matrix() {
        val layouts = PaneLayout.entries.flatMap { side -> PaneWidth.entries.map { width -> LayoutConfig(side, width) } }
        for (base in layouts.flatMap { item -> CodecChoice.entries.map { item.copy(codec = it) } }) {
            for (scale in ProjectionScale.entries) {
                for (rate in FrameLimit.entries) {
                    verifyGeometry(base.copy(scale = scale, frameLimit = rate))
                }
            }
        }
    }

    private fun verifyGeometry(layout: LayoutConfig) {
        val side = layout.layout
        val scale = layout.scale
        val rate = layout.frameLimit
        val result = ProjectionResolver.resolve(native, layout, yes)
        assertNull(result.reason)
        val p = result.panel
        assertEquals(native.width * scale.percent / 100, p.width)
        assertEquals((native.height * scale.percent + 100) / 200 * 2, p.height)
        assertEquals(if (rate == FrameLimit.THIRTY) 30 else 60, p.maxFps)
        assertEquals(native.dpi, p.dpi)
        assertEquals(PixelRect(0, 0, p.width, p.height), p.safe)
        val split = layout.carPlayArea(p.width, p.height)
        assertEquals(layout.split, split != null)
        split?.let {
            assertNull(ViewAreaRule.teardownVerdict(it, p.width, p.height))
            assertEquals(side.paneOnLeft, it.x > 0)
            assertNull(ViewAreaRule.floorVerdict(it.width, it.height))
        }
    }

    @Test fun cutoutAndVisibleBars() {
        val source = native.copy(height = 788, safe = PixelRect(14, 18, 2360, 740), drawUiOutsideSafeArea = true)
        for (scale in ProjectionScale.entries) {
            val result = ProjectionResolver.resolve(source, LayoutConfig(scale = scale), yes)
            if (scale.percent == 60) assertNotNull(result.reason) else assertNull(result.reason)
            val g = result.panel
            assertNull(ViewAreaRule.teardownVerdict(g.safe, g.width, g.height))
            assertTrue(g.safe.x * source.width >= source.safe.x * g.width)
            assertTrue((g.safe.x + g.safe.width) * source.width <= (source.safe.x + source.safe.width) * g.width)
            assertTrue(g.drawUiOutsideSafeArea)
        }
    }

    @Test fun rateAndSizeResolvedTogether() {
        val config = LayoutConfig(scale = ProjectionScale.MAX)
        val only30: (Int, Int, Int) -> VideoCodecs.Capabilities = { w, h, fps ->
            VideoCodecs.Capabilities(null, if (w == 3360 && h == 1344 && fps == 30) "hevc" else null)
        }
        val capped = ProjectionResolver.resolve(native, config.copy(frameLimit = FrameLimit.THIRTY), only30)
        assertNull(capped.reason)
        assertEquals(30, capped.panel.maxFps)
        val unsupported = ProjectionResolver.resolve(native, config, only30)
        assertEquals(native, unsupported.panel)
        assertEquals(ProjectionScale.NATIVE, unsupported.effectiveScale)
        assertNotNull(unsupported.reason)
        assertNotNull(ProjectionResolver.resolve(native.copy(maxFps = 30), config.copy(frameLimit = FrameLimit.SIXTY), yes).reason)
    }

    @Test fun splitMinimumAndPanelCeiling() {
        val narrow = native.copy(width = 1600, safe = PixelRect(0, 0, 1600, 960))
        val small = LayoutConfig(scale = ProjectionScale.SIXTY)
        assertNull(ProjectionResolver.resolve(narrow, small, yes).reason)
        assertEquals("split_area_is_too_small", ProjectionResolver.resolve(narrow, small.copy(layout = PaneLayout.MEDIA_LEFT), yes).reason)
        val wide = native.copy(width = 3840, safe = PixelRect(0, 0, 3840, 960))
        assertEquals(wide, ProjectionResolver.resolve(wide, LayoutConfig(scale = ProjectionScale.MAX), yes).panel)
    }

    @Test fun defaultsAndUnknownPreferencesRetainTheOriginalPanel() {
        assertEquals(ProjectionScale.NATIVE, ProjectionScale.fromPercent(-1))
        assertEquals(FrameLimit.AUTO, FrameLimit.fromFps(24))
        assertEquals(native, ProjectionResolver.resolve(native, LayoutConfig()) { _, _, _ -> error("native") }.panel)
    }

    @Test fun boundedStartupRecovery() {
        val failed = ProjectionStartup()
        assertFalse(failed.failed())
        assertTrue(failed.failed())
        assertFalse(failed.failed())
        val ok = ProjectionStartup()
        assertFalse(ok.failed())
        ok.rendered()
        assertFalse(ok.failed())
    }
}
