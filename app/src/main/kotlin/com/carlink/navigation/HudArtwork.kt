package com.carlink.navigation

import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.ByteArrayOutputStream
import kotlin.math.ceil

internal data class SignOptions(
    val roads: Boolean = true,
    val exits: Boolean = true,
    val fit: Boolean = true,
    val percent: Int = 165,
) {
    companion object {
        val changes = MutableStateFlow(0)

        fun read(prefs: SharedPreferences) =
            SignOptions(
                prefs.getBoolean("road_shields", true),
                prefs.getBoolean("exit_signs", true),
                prefs.getBoolean("hud_fit", true),
                prefs.getInt("hud_text", 165).coerceIn(60, 180),
            )
    }

    fun save(prefs: SharedPreferences) {
        prefs
            .edit()
            .putBoolean("road_shields", roads)
            .putBoolean("exit_signs", exits)
            .putBoolean("hud_fit", fit)
            .putInt("hud_text", percent)
            .apply()
        changes.value++
    }
}

internal data class HudArtwork(
    val png: ByteArray,
    val pixels: String,
    val percent: Int,
    val families: String,
) {
    companion object {
        // Slightly wider than the 1019 px long instruction marked in the truck.
        private const val TARGET = 1024
        private const val GAP = 14
        private val labels =
            Regex(
                """(?<![\p{L}\p{N}])(?:(Exit)[\p{Zs}]+([0-9]{1,3}[A-Za-z]?)|""" +
                    """(Interstate|I|U\.?S\.?(?: (?:Highway|Hwy|Route))?|GA|SR|State Route|State Highway|Highway|Hwy)[\p{Zs}\p{Pd}]+([1-9][0-9]{0,2}))(?![\p{L}\p{N}]|[.,][0-9])""",
                RegexOption.IGNORE_CASE,
            )

        private fun family(match: MatchResult): String {
            val prefix = match.groupValues[3].uppercase()
            return when {
                prefix.isEmpty() -> "EXIT"
                prefix.startsWith("I") -> "I"
                prefix.startsWith("U") -> "US"
                prefix == "GA" -> "GA"
                prefix == "HIGHWAY" || prefix == "HWY" -> "HWY"
                else -> "SR"
            }
        }

        fun render(
            text: String,
            options: SignOptions,
        ): HudArtwork? {
            if (text.length > 160 || text.any { it.isISOControl() } || java.text.Bidi.requiresBidi(text.toCharArray(), 0, text.length)) return null
            val parts = mutableListOf<Any>()
            val families = mutableListOf<String>()
            var offset = 0

            fun words(end: Int) {
                text
                    .substring(offset, end)
                    .trim()
                    .takeIf { it.isNotEmpty() }
                    ?.let { parts.add(it) }
            }
            for (match in labels.findAll(text)) {
                val kind = family(match)
                if (!(if (kind == "EXIT") options.exits else options.roads)) continue
                words(match.range.first)
                families.add(kind)
                parts.add(RouteShields.icon(kind, match.groupValues[2].uppercase() + match.groupValues[4]))
                offset = match.range.last + 1
            }
            if (families.isEmpty()) return null
            words(text.length)
            if (parts.size == 1) return encode(parts.first() as Bitmap, 0, families)
            return compose(parts, options, families)
        }

        private fun compose(
            parts: List<Any>,
            options: SignOptions,
            families: List<String>,
        ): HudArtwork? {
            val paint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    color = Color.WHITE
                }
            var scale = options.percent

            fun measure(): List<Int> {
                paint.textSize = 54f * scale / 100f
                return parts.map { if (it is Bitmap) it.width else ceil(paint.measureText(it as String)).toInt() }
            }
            val padding = 12 + GAP * (parts.size - 1)
            var widths = measure()
            while (options.fit && scale > 60 && widths.sum() + padding > TARGET) {
                scale -= 5
                widths = measure()
            }
            val width = widths.sum() + padding
            if (width > if (options.fit) TARGET else 2048) return null
            val bounds = Rect()
            paint.getTextBounds("SOUTH", 0, 5, bounds)
            val shift = -bounds.exactCenterY()
            val extent =
                parts.filterIsInstance<String>().maxOfOrNull {
                    paint.getTextBounds(it, 0, it.length, bounds)
                    maxOf(bounds.bottom + shift, -bounds.top - shift)
                } ?: 0f
            val height = maxOf(100, ceil(2 * extent).toInt()) + 8
            val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(image)
            var x = 6f
            parts.forEachIndexed { i, part ->
                if (part is Bitmap) {
                    canvas.drawBitmap(part, x, ((height - 100) / 2).toFloat(), null)
                } else {
                    canvas.drawText(part as String, x, height / 2f + shift, paint)
                }
                x += widths[i] + GAP
            }
            return encode(image, scale, families)
        }

        private fun encode(
            image: Bitmap,
            percent: Int,
            families: List<String>,
        ): HudArtwork {
            val bytes = ByteArrayOutputStream()
            check(image.compress(Bitmap.CompressFormat.PNG, 100, bytes))
            return HudArtwork(bytes.toByteArray(), "${image.width}x${image.height}", percent, families.joinToString("+"))
        }
    }
}
