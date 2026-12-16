package com.carlink.ui.settings

import com.carlink.av.VideoCodecs
import com.carlink.ocbm.PanelRule
import com.carlink.ocbm.PixelRect
import com.carlink.ocbm.ViewAreaRule
import com.carlink.util.PanelGeometry

/** Adapted from jrs04d's projection scaling. The Android window and touch surface stay physical. */
@JvmInline
value class ProjectionScale private constructor(
    val percent: Int,
) {
    val label: String get() = if (this == NATIVE) "Native" else "$percent%"

    companion object {
        val entries = (60..140 step 5).map { ProjectionScale(it) }
        val NATIVE = ProjectionScale(100)
        val MAX = entries.last()
        val MIN = entries.first()

        fun fromPercent(value: Int) = entries.firstOrNull { it.percent == value } ?: NATIVE
    }
}

enum class FrameLimit(
    val fps: Int,
    override val label: String,
) : Labelled {
    AUTO(0, "Automatic"),
    THIRTY(30, "30 FPS"),
    SIXTY(60, "60 FPS"),
    ;

    companion object {
        fun fromFps(value: Int) = entries.firstOrNull { it.fps == value } ?: AUTO
    }
}

data class Projection(
    val layout: LayoutConfig,
    val panel: PanelGeometry,
    val reason: String? = null,
) {
    val effectiveScale get() = if (reason == null) layout.scale else ProjectionScale.NATIVE
    val report get() =
        "codecChoice=${layout.codec.name} " +
            "scaleRequested=${layout.scale.percent} scaleEffective=${effectiveScale.percent} fpsChoice=${layout.frameLimit.name} fallback=${reason ?: "none"}"
    val description get() =
        "${panel.width} × ${panel.height} · ${panel.maxFps} FPS max · ${effectiveScale.label} · ${layout.codec.label}" +
            (reason?.let { " · Using Native because ${it.replace('_',' ')}." } ?: "")

    val custom get() = reason == null && layout != layout.defaults()
}

fun LayoutConfig.defaults() = copy(scale = ProjectionScale.NATIVE, frameLimit = FrameLimit.AUTO, codec = CodecChoice.AUTO)

internal object ProjectionResolver {
    fun resolve(
        native: PanelGeometry,
        layout: LayoutConfig,
        probe: (Int, Int, Int) -> VideoCodecs.Capabilities = VideoCodecs::probe,
    ): Projection {
        // Preserve the existing native path even when a driver's capability list is incomplete.
        if (layout == layout.defaults()) return Projection(layout, native)
        val fps = layout.frameLimit.fps.takeIf { it != 0 } ?: native.maxFps
        val panel = scaled(native, layout.scale).copy(maxFps = fps)
        val reason = invalidPanel(panel, native, layout)
        if (reason != null) return Projection(layout, native, reason)
        val caps = probe(panel.width, panel.height, fps)
        val lower =
            layout.codec.preferLowerRate(layout.frameLimit, fps, caps.hevc) {
                probe(panel.width, panel.height, 30).hevc
            }
        return when {
            lower -> Projection(layout, panel.copy(maxFps = 30))
            layout.codec == CodecChoice.AVC && caps.h264Decoder == null -> Projection(layout, native, "H.264_is_unavailable")
            layout.codec == CodecChoice.HEVC && !caps.hevc -> Projection(layout, native, "HEVC_is_unavailable")
            caps.hevc || caps.h264Decoder != null -> Projection(layout, panel)
            else -> Projection(layout, native, "decoder_does_not_support_this_size_and_rate")
        }
    }

    private fun invalidPanel(
        panel: PanelGeometry,
        native: PanelGeometry,
        layout: LayoutConfig,
    ): String? =
        when {
            panel.maxFps > native.maxFps -> "display_refresh_is_too_low"
            PanelRule.verdict(panel.width, panel.height) != null -> "size_is_out_of_range"
            !legalSafeArea(panel) -> "safe_area_is_too_small"
            layout.split && layout.carPlayArea(panel.width, panel.height) == null -> "split_area_is_too_small"
            else -> null
        }

    private fun legalSafeArea(g: PanelGeometry) =
        ViewAreaRule.teardownVerdict(g.safe, g.width, g.height) == null &&
            ViewAreaRule.floorVerdict(g.safe.width, g.safe.height) == null

    /** Round dimensions to even and each inset inward, retaining physical DPI and diagonal. */
    private fun scaled(
        native: PanelGeometry,
        scale: ProjectionScale,
    ): PanelGeometry {
        if (scale == ProjectionScale.NATIVE) return native

        fun dimension(px: Int) = (px * scale.percent + 100) / 200 * 2

        fun inset(
            px: Int,
            dest: Int,
            src: Int,
        ) = (px * dest + 2 * src - 1) / (2 * src) * 2
        val w = dimension(native.width)
        val h = dimension(native.height)
        val s = native.safe
        val x = inset(s.x, w, native.width)
        val y = inset(s.y, h, native.height)
        val right = inset(native.width - s.x - s.width, w, native.width)
        val bottom = inset(native.height - s.y - s.height, h, native.height)
        return native.copy(width = w, height = h, safe = PixelRect(x, y, w - x - right, h - y - bottom), source = "projection ${scale.label}")
    }
}

/** One fallback per custom manager, only on repeated real decoder setup failures before first output. */
internal class ProjectionStartup {
    private var failures = 0
    private var done = false

    @Synchronized fun failed(): Boolean {
        if (done) return false
        failures++
        done = failures >= 2
        return done
    }

    @Synchronized fun rendered() {
        done = true
    }
}
