package com.carlink.av

import android.media.MediaFormat

/** One decoder format event. Never retain the codec's mutable MediaFormat or change the Surface. */
internal data class DecoderOutput(
    val width: Int? = null,
    val height: Int? = null,
    val range: Int? = null,
    val standard: Int? = null,
    val transfer: Int? = null,
) {
    private val size = if (width != null && height != null) "${width}x$height" else "unknown"

    private val rangeName =
        when (range) {
            MediaFormat.COLOR_RANGE_FULL -> "Full"
            MediaFormat.COLOR_RANGE_LIMITED -> "Limited"
            else -> label(range)
        }
    private val standardName =
        when (standard) {
            MediaFormat.COLOR_STANDARD_BT709 -> "BT.709"
            MediaFormat.COLOR_STANDARD_BT601_NTSC -> "BT.601 NTSC"
            MediaFormat.COLOR_STANDARD_BT601_PAL -> "BT.601 PAL"
            MediaFormat.COLOR_STANDARD_BT2020 -> "BT.2020"
            else -> label(standard)
        }
    private val transferName =
        when (transfer) {
            2 -> "sRGB"
            MediaFormat.COLOR_TRANSFER_LINEAR -> "Linear"
            MediaFormat.COLOR_TRANSFER_SDR_VIDEO -> "SDR video"
            MediaFormat.COLOR_TRANSFER_ST2084 -> "ST 2084 (PQ)"
            MediaFormat.COLOR_TRANSFER_HLG -> "HLG"
            else -> label(transfer)
        }

    val colors = "Range · $rangeName\nStandard · $standardName\nTransfer · $transferName"

    private fun match(
        requestedWidth: Int,
        requestedHeight: Int,
    ): String =
        when {
            width == null || height == null -> "unknown"
            width == requestedWidth && height == requestedHeight -> "match"
            else -> "mismatch"
        }

    fun description(
        requestedWidth: Int,
        requestedHeight: Int,
    ): String =
        when (match(requestedWidth, requestedHeight)) {
            "unknown" -> "Decoded size unavailable"
            "mismatch" -> "$width × $height decoded · Different from requested size"
            else -> "$width × $height decoded"
        }

    fun report(
        requestedWidth: Int,
        requestedHeight: Int,
        decoder: String,
    ): String =
        "decoded=$size decoder=$decoder sizeCheck=${match(requestedWidth, requestedHeight)} " +
            "colorRange=${range ?: "unknown"} colorStandard=${standard ?: "unknown"} colorTransfer=${transfer ?: "unknown"}"

    companion object {
        private fun label(code: Int?) = code?.let { "Code $it" } ?: "Not reported"

        fun read(integer: (String) -> Int?): DecoderOutput {
            fun value(key: String) = runCatching { integer(key) }.getOrNull()

            fun extent(
                start: String,
                end: String,
                dimension: String,
            ): Int? {
                val first = value(start)
                val last = value(end)
                val coded = value(dimension)?.takeIf { it > 0 }
                if (first == null && last == null) return coded
                if (first == null || last == null) return null
                if (first < 0 || last < first) return null
                if (coded != null && last >= coded) return null
                return (last - first + 1).takeIf { it > 0 }
            }

            return DecoderOutput(
                extent("crop-left", "crop-right", MediaFormat.KEY_WIDTH),
                extent("crop-top", "crop-bottom", MediaFormat.KEY_HEIGHT),
                value(MediaFormat.KEY_COLOR_RANGE),
                value(MediaFormat.KEY_COLOR_STANDARD),
                value(MediaFormat.KEY_COLOR_TRANSFER),
            )
        }
    }
}
