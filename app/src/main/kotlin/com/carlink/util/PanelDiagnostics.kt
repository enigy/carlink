package com.carlink.util

import java.util.Locale
import kotlin.math.roundToInt

/** Report Android's measurements independently of the projected video, bars and split layout. */
internal fun DisplayProfile.panelDiagnostics(): String {
    val rate = if (refreshHz.isFinite() && refreshHz > 0) "${refreshHz.roundToInt()} Hz" else "Refresh unavailable"
    val ui = if (densityDpi > 0) "UI density $densityDpi dpi" else "UI density unavailable"
    val panel = "$physicalWidthPx × $physicalHeightPx detected · $rate"
    val validDpi = xdpi.isFinite() && ydpi.isFinite() && xdpi >= 1f && ydpi >= 1f
    val estimate =
        if (validDpi && physicalWidthPx > 0 && physicalHeightPx > 0) {
            val size = String.format(Locale.ROOT, "%.1f", diagonalInches)
            "$size″ estimated · ${xdpi.roundToInt()} × ${ydpi.roundToInt()} ppi (X/Y)"
        } else {
            "Physical size and density unavailable"
        }
    return "$panel\n$estimate\n$ui"
}
