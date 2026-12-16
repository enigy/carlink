package com.carlink.ui.components

import android.graphics.ColorSpace
import android.graphics.PixelFormat
import android.os.Build
import android.view.View
import com.carlink.logging.logInfo
import kotlinx.coroutines.flow.MutableStateFlow

internal object SurfaceColors {
    val report = MutableStateFlow("Waiting for video surface")

    fun direct(format: Int): String =
        when (format) {
            PixelFormat.RGB_565 -> "Direct · RGB565"
            PixelFormat.RGB_888 -> "Direct · RGB888"
            PixelFormat.RGBA_8888 -> "Direct · RGBA8888"
            PixelFormat.RGBX_8888 -> "Direct · RGBX8888"
            else -> "Direct · format $format"
        }

    fun record(
        view: View,
        path: String,
        space: Int? = null,
    ) {
        val display = view.display ?: return
        val gamut = if (display.isWideColorGamut) "Wide gamut supported" else "Standard gamut"
        val preferred =
            display.preferredWideGamutColorSpace
                ?.name
                ?.let { " · $it" }
                .orEmpty()
        val input =
            if (space == 0x201) {
                "sRGB (0x201)"
            } else if (path.startsWith("Direct")) {
                "No GPU adjustment"
            } else if (Build.VERSION.SDK_INT >= 33 && space != null && space != 0) {
                runCatching { ColorSpace.getFromDataSpace(space)?.name }.getOrNull() ?: "0x${space.toString(16)}"
            } else {
                "Not reported"
            }
        val screen = if (view.resources.configuration.isScreenWideColorGamut) "Wide" else "Standard"
        val text = "$gamut$preferred · Screen $screen\nSurface · $path\nTexture color space · $input"
        report.value = text
        logInfo("[VIDEO_COLOR] ${text.replace('\n', ' ')}", tag = "UI")
    }
}
