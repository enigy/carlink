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
        // Lab 29 used the GM 306:35 image aspect ratio for 100 px signs.
        private const val TARGET = 874
        private const val GAP = 14
        private val labels =
            Regex(
                """(?<![\p{L}\p{N}])(?:(Exit)[\p{Zs}]+([0-9]{1,3}[A-Za-z]?)|""" +
                    """(Interstate|I|U\.?S\.?(?: (?:Highway|Hwy|Route))?|${StateRoad.prefix}|SR|State Route|State Highway|Highway|Hwy)""" +
                    """[\p{Zs}\p{Pd}]+([1-9][0-9]{0,3}))(?![\p{L}\p{N}]|[.,][0-9])""",
                RegexOption.IGNORE_CASE,
            )

        private val distanceUnits = setOf("ft", "feet", "mi", "miles", "mile", "yards", "m", "km", "meters")
        private val direction = Regex("""^(NORTH|SOUTH|EAST|WEST)(?= towards? |$)""", RegexOption.IGNORE_CASE)

        private fun family(match: MatchResult): String {
            val prefix = match.groupValues[3].uppercase()
            StateRoad.code(prefix)?.let { return it }
            return when {
                prefix.isEmpty() -> "EXIT"
                prefix.startsWith("I") -> "I"
                prefix.startsWith("U") -> "US"
                prefix == "HIGHWAY" || prefix == "HWY" -> "HWY"
                else -> "SR"
            }
        }

        private fun enabled(
            kind: String,
            options: SignOptions,
            cue: String,
            end: Int,
        ): Boolean {
            if (kind == "EXIT") return options.exits
            if (kind == "IN" &&
                cue
                    .substring(end)
                    .trimStart()
                    .substringBefore(' ')
                    .lowercase() in distanceUnits
            ) {
                return false
            }
            return options.roads
        }

        private fun compact(
            parts: List<Any>,
            families: List<String>,
        ): List<Any> {
            var sign = -1
            return parts.map { part ->
                if (part is Bitmap) sign++
                if (part is String && families.getOrNull(sign)?.let { it != "EXIT" } == true) {
                    direction.replaceFirst(part, part.first().uppercase())
                } else {
                    part
                }
            }
        }

        fun render(
            text: String,
            options: SignOptions,
        ): HudArtwork? {
            if (text.length > 160 || text.any { it.isISOControl() } || java.text.Bidi.requiresBidi(text.toCharArray(), 0, text.length)) return null
            val cue = if (options.roads) HudRoad.resolve(text) ?: text else text
            val parts = mutableListOf<Any>()
            val families = mutableListOf<String>()
            var offset = 0

            fun words(end: Int) {
                cue
                    .substring(offset, end)
                    .trim()
                    .takeIf { it.isNotEmpty() }
                    ?.let { words ->
                        parts.add(words)
                    }
            }
            for (match in labels.findAll(cue)) {
                val kind = family(match)
                if (!enabled(kind, options, cue, match.range.last + 1)) continue
                words(match.range.first)
                families.add(kind)
                parts.add(RouteShields.icon(kind, match.groupValues[2].uppercase() + match.groupValues[4]))
                offset = match.range.last + 1
            }
            if (families.isEmpty()) return null
            words(cue.length)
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
            if (!options.fit) return paintLayout(parts, options, families, paint)
            paint.textScaleX = 0.83f
            // Measure the entire cue with signs and gaps before shortening any words.
            if (measure(parts, paint, options.percent).sum() + padding(parts) <= TARGET) {
                return paintLayout(parts, options, families, paint)
            }
            return fitLong(compact(parts, families), options, families, paint)
        }

        private fun fitLong(
            parts: List<Any>,
            options: SignOptions,
            families: List<String>,
            paint: Paint,
        ): HudArtwork? {
            // Keep the action when it fits at the truck-tested 145% or the user's lower setting.
            // Only "Stay on" directly before a shield is redundant. Never drop a turn or exit.
            val stayOnRoad = parts.first() == "Stay on" && families.first() != "EXIT"
            if (stayOnRoad && parts.size > 2) {
                val width = measure(parts, paint, minOf(options.percent, 145)).sum() + padding(parts)
                if (width > TARGET) return paintLayout(parts.drop(1), options, families, paint)
            }
            return paintLayout(parts, options, families, paint)
        }

        private fun padding(parts: List<Any>) = 12 + GAP * (parts.size - 1)

        private fun measure(
            parts: List<Any>,
            paint: Paint,
            scale: Int,
        ): List<Int> {
            paint.textSize = 54f * scale / 100f
            return parts.map { if (it is Bitmap) it.width else ceil(paint.measureText(it as String)).toInt() }
        }

        private fun paintLayout(
            parts: List<Any>,
            options: SignOptions,
            families: List<String>,
            paint: Paint,
        ): HudArtwork? {
            var scale = options.percent

            val padding = padding(parts)
            var widths = measure(parts, paint, scale)
            // Preserve the Lab 31 lettering height by narrowing long text before shrinking it.
            while (options.fit && scale > 145 && widths.sum() + padding > TARGET) {
                scale -= 5
                widths = measure(parts, paint, scale)
            }
            if (options.fit && widths.sum() + padding > TARGET) {
                val fixed = parts.filterIsInstance<Bitmap>().sumOf { it.width } + padding
                val letters = widths.sum() + padding - fixed
                if (letters > 0) {
                    paint.textScaleX = (paint.textScaleX * (TARGET - fixed - parts.size) / letters).coerceIn(0.64f, 0.83f)
                    widths = measure(parts, paint, scale)
                }
            }
            while (options.fit && scale > 60 && widths.sum() + padding > TARGET) {
                scale -= 5
                widths = measure(parts, paint, scale)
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
            val height = maxOf(100, ceil(2 * extent).toInt() + 2)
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
