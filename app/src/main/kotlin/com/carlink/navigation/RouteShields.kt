package com.carlink.navigation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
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
        val bitmap = if (kind == "EXIT") drawExit(number) else draw(kind, number)
        icons.put(key, bitmap)
        return bitmap
    }

    private fun drawExit(number: String): Bitmap {
        val width = if (number.length > 3) 144 else 120
        val bitmap = Bitmap.createBitmap(width, 100, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = 0xff006747.toInt()
        canvas.drawRoundRect(0f, 0f, width.toFloat(), 100f, 12f, 12f, paint)
        paint.color = Color.WHITE
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4f
        canvas.drawRoundRect(4f, 4f, width - 4f, 96f, 9f, 9f, paint)
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textSize = 30f
        canvas.drawText("EXIT", width / 2f, 35f, paint)
        paint.textSize = 56f
        paint.textScaleX = minOf(1f, (width - 24f) / paint.measureText(number))
        canvas.drawText(number, width / 2f, 84f, paint)
        return bitmap
    }

    private const val INTERSTATE = "M5 25 L12 5 Q36 12 60 4 Q84 12 108 5 L115 25 Q122 83 60 96 Q-2 83 5 25Z"
    private const val US = "M60 4 Q86 15 105 6 L116 20 C103 39 132 76 96 83 Q71 86 60 96 Q49 86 24 83 C-12 76 17 39 4 20 L15 6 Q34 15 60 4Z"
    private const val STATE = "M15 3 H105 Q117 3 117 15 V85 Q117 97 105 97 H15 Q3 97 3 85 V15 Q3 3 15 3Z"

    private fun draw(
        kind: String,
        number: String,
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(120, 100, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val interstate = kind == "I"
        val state = !interstate && kind != "US"
        val shape =
            when (kind) {
                "I" -> INTERSTATE
                "US" -> US
                else -> STATE
            }
        val outline = PathParser.createPathFromPathData(shape)
        paint.color = if (interstate) 0xff10449b.toInt() else Color.WHITE
        canvas.drawPath(outline, paint)
        if (interstate) {
            canvas.save()
            canvas.clipPath(outline)
            paint.color = 0xffd42632.toInt()
            canvas.drawRect(0f, 0f, 120f, 25f, paint)
            canvas.restore()
            paint.color = Color.WHITE
            paint.strokeWidth = 4f
            canvas.drawLine(6f, 25f, 114f, 25f, paint)
        }
        paint.color = if (interstate) Color.WHITE else Color.BLACK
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
                "I" -> 72f
                "US" -> 68f
                else -> 83f
            }
        canvas.drawText(number, 60f, baseline, paint)
        return bitmap
    }
}
