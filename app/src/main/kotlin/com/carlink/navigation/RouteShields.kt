package com.carlink.navigation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.util.LruCache
import androidx.core.graphics.PathParser

internal object RouteShields {
    private val icons = LruCache<String, Bitmap>(24)

    fun icon(
        kind: String,
        number: String,
    ): Bitmap {
        val key = kind + number
        icons.get(key)?.let { return it }
        val bitmap =
            when (kind) {
                "EXIT", "I" -> drawSign(kind, number)
                "GA" -> georgia(number)
                else -> draw(kind, number)
            }
        icons.put(key, bitmap)
        return bitmap
    }

    // Lab 31 case 8. Keep digits inside the narrow southern edge of the outline.
    private fun georgia(number: String): Bitmap {
        val image = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        val outline =
            PathParser.createPathFromPathData(
                "M4 5H68L65 14L70 20L76 22L80 29L95 43L90 58L87 64L86 83L81 87L80 95L75 95L73 91H13L10 77L11 65L9 59L11 49Z",
            )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.WHITE
        canvas.drawPath(outline, paint)
        paint.color = 0xff090e16.toInt()
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textSize = 100f
        val bounds = Rect()
        paint.getTextBounds(number, 0, number.length, bounds)
        val height = if (number.length == 3) 40f else 46f
        val scale = height / bounds.height()
        canvas.translate(48f, 55f)
        canvas.scale(minOf(scale, 66f / bounds.width()), scale)
        canvas.drawText(number, -bounds.exactCenterX(), -bounds.exactCenterY(), paint)
        return image
    }

    private fun drawSign(
        kind: String,
        number: String,
    ): Bitmap {
        val width = if (kind == "EXIT") 164 else 134
        val image = Bitmap.createBitmap(width, 100, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }

        fun text(
            value: String,
            top: Int,
            bottom: Int,
            span: Float,
        ) {
            paint.style = Paint.Style.FILL
            paint.textSize = 100f
            paint.color = Color.WHITE
            val bounds = Rect()
            paint.getTextBounds(value, 0, value.length, bounds)
            val sy = (bottom - top).toFloat() / bounds.height()
            canvas.save()
            canvas.translate(width / 2f, (top + bottom) / 2f)
            canvas.scale(minOf(sy, span / bounds.width()), sy)
            canvas.drawText(value, -bounds.exactCenterX(), -bounds.exactCenterY(), paint)
            canvas.restore()
        }
        val outline =
            PathParser.createPathFromPathData(
                when (kind) {
                    "I" -> "M4 18 L11 4 Q39 11 67 3 Q95 11 123 4 L130 18 Q137 84 67 97 Q-3 84 4 18Z"
                    else -> "M12 3 H${width - 12} Q${width - 3} 3 ${width - 3} 12 V88 Q${width - 3} 97 ${width - 12} 97 H12 Q3 97 3 88 V12 Q3 3 12 3Z"
                },
            )
        paint.color = if (kind == "EXIT") 0xff006747.toInt() else 0xff093e92.toInt()
        canvas.drawPath(outline, paint)
        if (kind == "I") {
            canvas.save()
            canvas.clipPath(outline)
            paint.color = 0xffda2635.toInt()
            canvas.drawRect(0f, 0f, 134f, 19f, paint)
            paint.color = Color.WHITE
            canvas.drawRect(0f, 17f, 134f, 21f, paint)
            canvas.restore()
        }
        paint.color = Color.WHITE
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 5f
        canvas.drawPath(outline, paint)
        when (kind) {
            "I" -> text(number, 26, 73, 96f)
            "EXIT" -> {
                text("EXIT", 10, 30, 100f)
                text(number, 36, 89, 140f)
            }
        }
        return image
    }

    private const val US = "M60 4 Q86 15 105 6 L116 20 C103 39 132 76 96 83 Q71 86 60 96 Q49 86 24 83 C-12 76 17 39 4 20 L15 6 Q34 15 60 4Z"
    private const val STATE = "M15 3 H105 Q117 3 117 15 V85 Q117 97 105 97 H15 Q3 97 3 85 V15 Q3 3 15 3Z"

    private fun draw(
        kind: String,
        number: String,
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(120, 100, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val state = kind != "US"
        val shape =
            when (kind) {
                "US" -> US
                else -> STATE
            }
        val outline = PathParser.createPathFromPathData(shape)
        paint.color = Color.WHITE
        canvas.drawPath(outline, paint)
        paint.color = Color.BLACK
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 5f
        canvas.drawPath(outline, paint)
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.DEFAULT_BOLD
        if (state) {
            paint.textSize = if (kind == "HWY") 24f else 28f
            canvas.drawText(kind, 60f, 30f, paint)
        }
        paint.textSize = 54f
        paint.textScaleX = minOf(1f, 84f / paint.measureText(number))
        val baseline =
            when (kind) {
                "US" -> 68f
                else -> 83f
            }
        canvas.drawText(number, 60f, baseline, paint)
        return bitmap
    }
}
