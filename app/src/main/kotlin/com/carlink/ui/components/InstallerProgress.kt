package com.carlink.ui.components

import com.carlink.convert.ConversionPhase
import java.util.Locale

internal fun downloadPanel(phase: ConversionPhase.Downloading): PanelContent =
    if (phase.fallback) {
        PanelContent("Getting OCBM 2.7.1", "Verifying the smaller installer. Leave the stick in the adapter and keep USB connected.", busy = true)
    } else if (phase.total > 0) {
        PanelContent("Downloading the installer", megabytes(phase.done, phase.total), progress = fraction(phase.done, phase.total))
    } else {
        PanelContent("Getting the installer", "Checking it before anything is written.", busy = true)
    }

internal fun megabytes(
    done: Long,
    total: Long,
): String = "${String.format(Locale.US, "%.1f", done / BYTES_PER_MB)} of ${String.format(Locale.US, "%.1f", total / BYTES_PER_MB)} MB"

internal fun fraction(
    done: Long,
    total: Long,
): Float = if (total > 0) done.toFloat() / total else 0f

private const val BYTES_PER_MB = 1_000_000.0
