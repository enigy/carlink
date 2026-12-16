package com.carlink.ui.settings

import com.carlink.av.VideoCodecs
import com.carlink.util.DisplayProfile
import com.carlink.util.panelDiagnostics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Display408Test {
    private val panel = DisplayProfile(2400, 960, 59.94f, 160, 200f, 200f)

    @Test fun sliderStepsPreserveSavedPercentages() {
        assertEquals((60..140 step 5).toList(), ProjectionScale.entries.map { it.percent })
        for (invalid in listOf(55, 97, 141)) assertEquals(ProjectionScale.NATIVE, ProjectionScale.fromPercent(invalid))
        ProjectionScale.entries.forEach { assertEquals(it, ProjectionScale.fromPercent(it.percent)) }
    }

    @Test fun newScalesHaveExactRequestedDimensions() {
        for ((percent, size) in mapOf(105 to (2520 to 1008), 110 to (2640 to 1056), 120 to (2880 to 1152))) {
            val layout = LayoutConfig(scale = ProjectionScale.fromPercent(percent))
            val result = ProjectionResolver.resolve(panel.geometry, layout) { _, _, _ -> VideoCodecs.Capabilities("avc", "hevc") }
            assertNull(result.reason)
            assertEquals(size, result.panel.width to result.panel.height)
            assertEquals(percent, result.effectiveScale.percent)
            assertEquals(layout.defaults(), layout.copy(scale = ProjectionScale.NATIVE))
        }
    }

    @Test fun panelIsIndependentOfContentSizeAndLogicalDensity() {
        val smaller = panel.copy(widthPx = 1800, heightPx = 800)
        assertEquals(panel.panelDiagnostics(), smaller.panelDiagnostics())
        assertEquals("2400 × 960 detected · 60 Hz\n12.9″ estimated · 200 × 200 ppi (X/Y)\nUI density 160 dpi", smaller.panelDiagnostics())
        assertTrue(panel.copy(ydpi = 160f).panelDiagnostics().contains("13.4″ estimated · 200 × 160 ppi"))
    }

    @Test fun missingPhysicalDensityNeverUsesUiDensity() {
        for (bad in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertTrue(panel.copy(xdpi = bad).panelDiagnostics().contains("Physical size and density unavailable"))
            assertTrue(panel.copy(ydpi = bad).panelDiagnostics().contains("Physical size and density unavailable"))
        }
    }
}
