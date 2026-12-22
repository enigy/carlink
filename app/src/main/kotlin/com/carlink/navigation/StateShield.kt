package com.carlink.navigation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Typeface
import androidx.core.graphics.PathParser

/** Carlink's HUD mockups, in 100-unit coordinates. The route number stays dynamic. */
internal class StateShield private constructor(
    private val canvas: Canvas,
    private val number: String,
) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun roundRect(
        l: Float,
        t: Float,
        r: Float,
        b: Float,
        radius: Float,
    ) = Path().apply { addRoundRect(l, t, r, b, radius, radius, Path.Direction.CW) }

    private fun shape(
        path: Path,
        fill: Int,
        stroke: Int = Color.TRANSPARENT,
        width: Float = 0f,
    ) {
        paint.style = Paint.Style.FILL
        paint.color = fill
        canvas.drawPath(path, paint)
        if (width > 0) {
            paint.style = Paint.Style.STROKE
            paint.strokeJoin = Paint.Join.ROUND
            paint.strokeWidth = width
            paint.color = stroke
            canvas.drawPath(path, paint)
        }
    }

    private fun circle(
        x: Float,
        y: Float,
        r: Float,
        color: Int,
    ) {
        paint.style = Paint.Style.FILL
        paint.color = color
        canvas.drawCircle(x, y, r, paint)
    }

    @Suppress("LongParameterList") // Text, center, bounding box and ink in mockup coordinates.
    private fun label(value: String, x: Float, y: Float, height: Float, width: Float, color: Int) {
        paint.style = Paint.Style.FILL
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textSize = 100f
        paint.color = color
        val bounds = Rect()
        paint.getTextBounds(value, 0, value.length, bounds)
        val scale = height / bounds.height()
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(minOf(scale, width / bounds.width()), scale)
        canvas.drawText(value, -bounds.exactCenterX(), -bounds.exactCenterY(), paint)
        canvas.restore()
    }

    companion object {
        private val INK = 0xff090e16.toInt()

        fun draw(
            code: String,
            number: String,
        ): Bitmap {
            val image = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
            designs.getValue(code).invoke(StateShield(Canvas(image), number))
            return image
        }

        private val designs =
            mapOf<String, StateShield.() -> Unit>(
                "AL" to {
                    shape(PathParser.createPathFromPathData("M16 4H84L96 56L93 61V79H36L39 87L34 96H25L20 83L16 84V95L7 93L5 64Z"), Color.WHITE)
                    label(number, 51f, 41f, 53f, 65f, INK)
                },
                "AK" to {
                    shape(roundRect(2f, 2f, 98f, 98f, 8f), Color.WHITE)
                    shape(roundRect(6f, 6f, 94f, 94f, 5f), Color.WHITE, INK, 3f)
                    label("ALASKA", 39f, 21f, 11f, 52f, INK)
                    shape(PathParser.createPathFromPathData("M83 13L84.89 17.39L89.66 17.84L86.06 21L87.11 25.66L83 23.22L78.89 25.66L79.94 21L76.34 17.84L81.11 17.39Z"), INK)
                    shape(PathParser.createPathFromPathData("M13 44L14.08 46.51L16.8 46.76L14.75 48.57L15.35 51.24L13 49.84L10.65 51.24L11.25 48.57L9.2 46.76L11.92 46.51Z"), INK)
                    shape(PathParser.createPathFromPathData("M24 50L25.08 52.51L27.8 52.76L25.75 54.57L26.35 57.24L24 55.84L21.65 57.24L22.25 54.57L20.2 52.76L22.92 52.51Z"), INK)
                    shape(PathParser.createPathFromPathData("M32 61L33.08 63.51L35.8 63.76L33.75 65.57L34.35 68.24L32 66.84L29.65 68.24L30.25 65.57L28.2 63.76L30.92 63.51Z"), INK)
                    shape(PathParser.createPathFromPathData("M38 67L39.08 69.51L41.8 69.76L39.75 71.57L40.35 74.24L38 72.84L35.65 74.24L36.25 71.57L34.2 69.76L36.92 69.51Z"), INK)
                    shape(PathParser.createPathFromPathData("M32 79L33.08 81.51L35.8 81.76L33.75 83.57L34.35 86.24L32 84.84L29.65 86.24L30.25 83.57L28.2 81.76L30.92 81.51Z"), INK)
                    shape(PathParser.createPathFromPathData("M46 82L47.08 84.51L49.8 84.76L47.75 86.57L48.35 89.24L46 87.84L43.65 89.24L44.25 86.57L42.2 84.76L44.92 84.51Z"), INK)
                    shape(PathParser.createPathFromPathData("M51 73L52.08 75.51L54.8 75.76L52.75 77.57L53.35 80.24L51 78.84L48.65 80.24L49.25 77.57L47.2 75.76L49.92 75.51Z"), INK)
                    label(number, 69f, 53f, 46f, 40f, INK)
                },
                "AZ" to {
                    shape(PathParser.createPathFromPathData("M20 4H96V96H67L4 82V18H20Z"), Color.WHITE)
                    label("ARIZONA", 57f, 15f, 11f, 65f, INK)
                    label(number, 50f, 53f, 48f, 78f, INK)
                },
                "AR" to {
                    shape(PathParser.createPathFromPathData("M2 5H88L86 16H98L89 39L78 59L76 75V96H16V82H7Z"), Color.WHITE)
                    label(number, 44f, 45f, 52f, 62f, INK)
                },
                "CA" to {
                    shape(PathParser.createPathFromPathData("M50 3Q96 22 96 68V80Q96 96 78 96Q50 100 22 96Q4 96 4 80V68Q4 22 50 3Z"), 0xff00705d.toInt(), Color.WHITE, 3f)
                    canvas.save()
                    canvas.translate(20.07f, 37.09f)
                    canvas.rotate(-27f)
                    label("C", 0f, 0f, 8f, 7f, Color.WHITE)
                    canvas.restore()
                    canvas.save()
                    canvas.translate(26.72f, 34.29f)
                    canvas.rotate(-21f)
                    label("A", 0f, 0f, 8f, 7f, Color.WHITE)
                    canvas.restore()
                    canvas.save()
                    canvas.translate(33.38f, 32.19f)
                    canvas.rotate(-15f)
                    label("L", 0f, 0f, 8f, 7f, Color.WHITE)
                    canvas.restore()
                    canvas.save()
                    canvas.translate(40.02f, 30.79f)
                    canvas.rotate(-9f)
                    label("I", 0f, 0f, 8f, 7f, Color.WHITE)
                    canvas.restore()
                    canvas.save()
                    canvas.translate(46.67f, 30.09f)
                    canvas.rotate(-3f)
                    label("F", 0f, 0f, 8f, 7f, Color.WHITE)
                    canvas.restore()
                    canvas.save()
                    canvas.translate(53.33f, 30.09f)
                    canvas.rotate(3f)
                    label("O", 0f, 0f, 8f, 7f, Color.WHITE)
                    canvas.restore()
                    canvas.save()
                    canvas.translate(59.98f, 30.79f)
                    canvas.rotate(9f)
                    label("R", 0f, 0f, 8f, 7f, Color.WHITE)
                    canvas.restore()
                    canvas.save()
                    canvas.translate(66.62f, 32.19f)
                    canvas.rotate(15f)
                    label("N", 0f, 0f, 8f, 7f, Color.WHITE)
                    canvas.restore()
                    canvas.save()
                    canvas.translate(73.28f, 34.29f)
                    canvas.rotate(21f)
                    label("I", 0f, 0f, 8f, 7f, Color.WHITE)
                    canvas.restore()
                    canvas.save()
                    canvas.translate(79.92f, 37.09f)
                    canvas.rotate(27f)
                    label("A", 0f, 0f, 8f, 7f, Color.WHITE)
                    canvas.restore()
                    label(number, 50f, 64f, 47f, 76f, Color.WHITE)
                },
                "CO" to {
                    shape(roundRect(2f, 2f, 98f, 98f, 8f), Color.WHITE)
                    shape(roundRect(4f, 4f, 96f, 45f, 4f), 0xff072d69.toInt())
                    shape(roundRect(4f, 17f, 96f, 31f, 0f), Color.WHITE)
                    circle(33f, 24f, 16f, 0xffca002d.toInt())
                    shape(PathParser.createPathFromPathData("M33 24L52 17V31Z"), Color.WHITE)
                    circle(33f, 24f, 8f, 0xffffce17.toInt())
                    label(number, 50f, 70f, 41f, 83f, INK)
                },
                "CT" to {
                    shape(roundRect(6f, 6f, 94f, 94f, 1f), Color.WHITE)
                    label(number, 50f, 50f, 54f, 74f, INK)
                },
                "DE" to {
                    circle(50f, 50f, 48f, Color.WHITE)
                    label(number, 50f, 50f, 53f, 75f, INK)
                },
                "FL" to {
                    shape(roundRect(2f, 2f, 98f, 98f, 8f), Color.WHITE)
                    shape(roundRect(6f, 6f, 94f, 94f, 5f), Color.WHITE, INK, 3f)
                    shape(
                        PathParser.createPathFromPathData("M11 13H36L38 16H69L71 12H78L84 35L82 47L89 69V79L80 88L73 85M12 13L14 20L29 21L40 30L51 27L58 30"),
                        Color.TRANSPARENT,
                        INK,
                        4f,
                    )
                    label(number, 39f, 60f, 43f, 54f, INK)
                },
                "GA" to {
                    shape(
                        PathParser.createPathFromPathData("M4 5H68L65 14L70 20L76 22L80 29L95 43L90 58L87 64L86 83L81 87L80 95L75 95L73 91H13L10 77L11 65L9 59L11 49Z"),
                        Color.WHITE,
                    )
                    label(number, 48f, 55f, if (number.length == 3) 40f else 46f, 66f, INK)
                },
                "HI" to {
                    shape(PathParser.createPathFromPathData("M50 4C65 4 96 51 96 73Q96 95 50 96Q4 95 4 73C4 51 35 4 50 4Z"), Color.WHITE)
                    label(number, 50f, 64f, 38f, 61f, INK)
                },
                "ID" to {
                    shape(roundRect(2f, 2f, 98f, 98f, 8f), Color.WHITE)
                    shape(PathParser.createPathFromPathData("M9 7H16V22L22 31L26 29L32 43L38 40L45 54L57 53L61 49L64 55V94H9V67L14 58L11 55L16 47L9 42Z"), INK)
                    label(number, 69f, 25f, 34f, 51f, INK)
                },
                "IL" to {
                    shape(roundRect(2f, 2f, 98f, 98f, 8f), Color.WHITE)
                    shape(roundRect(6f, 6f, 94f, 94f, 5f), Color.WHITE, INK, 3f)
                    label("ILLINOIS", 50f, 21f, 12f, 76f, INK)
                    label(number, 50f, 62f, 45f, 76f, INK)
                },
                "IN" to {
                    shape(roundRect(2f, 2f, 98f, 98f, 8f), Color.WHITE)
                    shape(roundRect(6f, 6f, 94f, 94f, 5f), Color.WHITE, INK, 3f)
                    label("INDIANA", 50f, 21f, 12f, 76f, INK)
                    label(number, 50f, 62f, 45f, 76f, INK)
                },
                "IA" to {
                    circle(50f, 50f, 48f, Color.WHITE)
                    label(number, 50f, 50f, 53f, 75f, INK)
                },
                "KS" to {
                    circle(50f, 89f, 8f, 0xffffce17.toInt())
                    circle(60.99f, 87.42f, 8f, 0xffffce17.toInt())
                    circle(71.08f, 82.81f, 8f, 0xffffce17.toInt())
                    circle(79.47f, 75.54f, 8f, 0xffffce17.toInt())
                    circle(85.48f, 66.2f, 8f, 0xffffce17.toInt())
                    circle(88.6f, 55.55f, 8f, 0xffffce17.toInt())
                    circle(88.6f, 44.45f, 8f, 0xffffce17.toInt())
                    circle(85.48f, 33.8f, 8f, 0xffffce17.toInt())
                    circle(79.47f, 24.46f, 8f, 0xffffce17.toInt())
                    circle(71.08f, 17.19f, 8f, 0xffffce17.toInt())
                    circle(60.99f, 12.58f, 8f, 0xffffce17.toInt())
                    circle(50f, 11f, 8f, 0xffffce17.toInt())
                    circle(39.01f, 12.58f, 8f, 0xffffce17.toInt())
                    circle(28.92f, 17.19f, 8f, 0xffffce17.toInt())
                    circle(20.53f, 24.46f, 8f, 0xffffce17.toInt())
                    circle(14.52f, 33.8f, 8f, 0xffffce17.toInt())
                    circle(11.4f, 44.45f, 8f, 0xffffce17.toInt())
                    circle(11.4f, 55.55f, 8f, 0xffffce17.toInt())
                    circle(14.52f, 66.2f, 8f, 0xffffce17.toInt())
                    circle(20.53f, 75.54f, 8f, 0xffffce17.toInt())
                    circle(28.92f, 82.81f, 8f, 0xffffce17.toInt())
                    circle(39.01f, 87.42f, 8f, 0xffffce17.toInt())
                    circle(50f, 50f, 38f, 0xffffce17.toInt())
                    label(number, 50f, 50f, 49f, 69f, INK)
                },
                "KY" to {
                    circle(50f, 50f, 48f, Color.WHITE)
                    label(number, 50f, 50f, 53f, 75f, INK)
                },
                "LA" to {
                    shape(
                        PathParser.createPathFromPathData(
                            "M7 5H60L63 20L53 37L55 45H86L94 62L87 66L95 73L81 75L96 89L91 94L80 87L73 94L67 87L65 93L4" +
                                "3 85L30 89L6 86L9 60L6 50L11 40L7 31Z",
                        ),
                        Color.WHITE,
                    )
                    label("LA", 31f, 23f, 21f, 34f, INK)
                    label(number, 40f, 64f, 34f, 55f, INK)
                },
                "ME" to {
                    shape(roundRect(2f, 2f, 98f, 98f, 8f), Color.WHITE)
                    shape(roundRect(6f, 6f, 94f, 94f, 5f), Color.WHITE, INK, 3f)
                    label(number, 50f, 50f, 54f, 74f, INK)
                },
                "MD" to {
                    shape(roundRect(2f, 2f, 98f, 98f, 8f), Color.WHITE)
                    shape(roundRect(6f, 6f, 94f, 94f, 5f), Color.WHITE, INK, 3f)
                    label("MARYLAND", 50f, 21f, 12f, 76f, INK)
                    shape(roundRect(6f, 32f, 94f, 36f, 0f), INK)
                    label(number, 50f, 62f, 45f, 76f, INK)
                },
                "MA" to {
                    shape(roundRect(2f, 2f, 98f, 98f, 8f), Color.WHITE)
                    shape(roundRect(6f, 6f, 94f, 94f, 5f), Color.WHITE, INK, 3f)
                    label(number, 50f, 50f, 54f, 74f, INK)
                },
                "MI" to {
                    shape(PathParser.createPathFromPathData("M50 2L98 50L50 98L2 50Z"), Color.WHITE)
                    label("M", 50f, 25f, 13f, 20f, INK)
                    label(number, 50f, 52f, 31f, 53f, INK)
                },
                "MN" to {
                    shape(roundRect(2f, 2f, 98f, 98f, 8f), 0xffffce17.toInt())
                    shape(roundRect(5f, 26f, 95f, 95f, 5f), 0xff0b4296.toInt())
                    shape(PathParser.createPathFromPathData("M7 7L14 7L16 4L18 9L29 11L21 16L20 20L24 23H7Z"), 0xff0b4296.toInt())
                    label("MINNESOTA", 62f, 15f, 12f, 65f, 0xff0b4296.toInt())
                    label(number, 50f, 60f, 52f, 72f, Color.WHITE)
                },
                "MS" to {
                    circle(50f, 50f, 48f, Color.WHITE)
                    label(number, 50f, 50f, 53f, 75f, INK)
                },
                "MO" to {
                    shape(PathParser.createPathFromPathData("M5 5H77L80 18L91 34L92 50L98 72L90 80L86 95H70L75 82H13V38Z"), Color.WHITE)
                    label(number, 48f, 44f, 51f, 62f, INK)
                },
                "MT" to {
                    shape(roundRect(2f, 10f, 98f, 90f, 2f), Color.WHITE)
                    label("MONTANA", 50f, 24f, 11f, 72f, INK)
                    label(number, 50f, 57f, 44f, 88f, INK)
                },
                "NE" to {
                    shape(PathParser.createPathFromPathData("M3 4H97L80 95Q50 89 20 95Z"), Color.WHITE)
                    label("NEBRASKA", 50f, 15f, 9f, 73f, INK)
                    label(number, 50f, 43f, 39f, 64f, INK)
                    shape(PathParser.createPathFromPathData("M27 87Q43 80 74 89L74 93Q50 89 27 93Z"), INK)
                    shape(PathParser.createPathFromPathData("M37 81Q34 69 44 68L55 70Q64 71 61 82Z"), Color.WHITE, INK, 2f)
                    shape(PathParser.createPathFromPathData("M39 79L60 80L58 84H40ZM42 78Q41 70 46 69M48 79Q48 70 52 70M54 79Q54 72 57 71"), Color.TRANSPARENT, INK, 1.5f)
                    circle(42f, 85f, 5f, INK)
                    circle(42f, 85f, 2f, Color.WHITE)
                    circle(57f, 85f, 4f, INK)
                    circle(57f, 85f, 1.5f, Color.WHITE)
                },
                "NV" to {
                    shape(PathParser.createPathFromPathData("M12 4H88V84L83 81L85 95L53 71H12V56H29L12 43Z"), Color.WHITE)
                    label(number, 52f, 29f, 34f, 60f, INK)
                    label("NEVADA", 49f, 63f, 11f, 67f, INK)
                },
                "NH" to {
                    shape(
                        PathParser.createPathFromPathData("M4 13L11 9L23 8L36 3H92Q98 3 98 10V91Q98 97 91 97H10Q3 97 7 87L16 67L17 58L6 57L9 46L7 42L11 39L3 37L7 25L4 22Z"),
                        Color.WHITE,
                    )
                    label(number, 55f, 50f, 51f, 72f, INK)
                },
                "NJ" to {
                    circle(50f, 50f, 48f, Color.WHITE)
                    label(number, 50f, 50f, 53f, 75f, INK)
                },
                "NM" to {
                    circle(50f, 50f, 49f, Color.WHITE)
                    canvas.save()
                    canvas.rotate(0f, 50f, 50f)
                    shape(roundRect(41f, 5f, 43.7f, 15f, 0f), 0xffe12529.toInt())
                    shape(roundRect(46f, 2f, 48.7f, 12f, 0f), 0xffe12529.toInt())
                    shape(roundRect(51f, 2f, 53.7f, 12f, 0f), 0xffe12529.toInt())
                    shape(roundRect(56f, 5f, 58.7f, 15f, 0f), 0xffe12529.toInt())
                    canvas.restore()
                    canvas.save()
                    canvas.rotate(90f, 50f, 50f)
                    shape(roundRect(41f, 5f, 43.7f, 15f, 0f), 0xffe12529.toInt())
                    shape(roundRect(46f, 2f, 48.7f, 12f, 0f), 0xffe12529.toInt())
                    shape(roundRect(51f, 2f, 53.7f, 12f, 0f), 0xffe12529.toInt())
                    shape(roundRect(56f, 5f, 58.7f, 15f, 0f), 0xffe12529.toInt())
                    canvas.restore()
                    canvas.save()
                    canvas.rotate(180f, 50f, 50f)
                    shape(roundRect(41f, 5f, 43.7f, 15f, 0f), 0xffe12529.toInt())
                    shape(roundRect(46f, 2f, 48.7f, 12f, 0f), 0xffe12529.toInt())
                    shape(roundRect(51f, 2f, 53.7f, 12f, 0f), 0xffe12529.toInt())
                    shape(roundRect(56f, 5f, 58.7f, 15f, 0f), 0xffe12529.toInt())
                    canvas.restore()
                    canvas.save()
                    canvas.rotate(270f, 50f, 50f)
                    shape(roundRect(41f, 5f, 43.7f, 15f, 0f), 0xffe12529.toInt())
                    shape(roundRect(46f, 2f, 48.7f, 12f, 0f), 0xffe12529.toInt())
                    shape(roundRect(51f, 2f, 53.7f, 12f, 0f), 0xffe12529.toInt())
                    shape(roundRect(56f, 5f, 58.7f, 15f, 0f), 0xffe12529.toInt())
                    canvas.restore()
                    circle(50f, 50f, 39f, 0xffe12529.toInt())
                    circle(50f, 50f, 36f, Color.WHITE)
                    label(number, 50f, 50f, 34f, 60f, INK)
                },
                "NY" to {
                    shape(PathParser.createPathFromPathData("M5 20Q19 20 29 11Q50 -1 71 11Q81 20 95 20V74Q95 83 50 95Q5 83 5 74Z"), Color.WHITE)
                    label(number, 50f, 49f, 49f, 73f, INK)
                },
                "NC" to {
                    shape(PathParser.createPathFromPathData("M46 4Q50 0 54 4L96 46Q100 50 96 54L54 96Q50 100 46 96L4 54Q0 50 4 46Z"), Color.WHITE)
                    label(number, 50f, 50f, 36f, 59f, INK)
                },
                "ND" to {
                    label("NORTH DAKOTA", 50f, 15f, 10f, 92f, Color.WHITE)
                    shape(PathParser.createPathFromPathData("M5 25H90L93 46L94 68L99 84V91H1Z"), Color.WHITE)
                    label(number, 48f, 58f, 44f, 82f, INK)
                },
                "OH" to {
                    shape(
                        PathParser.createPathFromPathData("M4 6H33L43 9L53 8L63 12L73 8L82 7L97 3V41L94 44L95 52L91 57L90 73L78 84L71 85L63 92L46 96L32 89L13 83L4 79Z"),
                        Color.WHITE,
                    )
                    label(number, 49f, 48f, 54f, 71f, INK)
                },
                "OK" to {
                    shape(roundRect(2f, 2f, 98f, 98f, 8f), Color.WHITE)
                    shape(roundRect(6f, 6f, 94f, 94f, 5f), Color.WHITE, INK, 3f)
                    shape(PathParser.createPathFromPathData("M10 14H85L90 32V51L83 49L77 51L72 49L69 51M10 14V21H31V35"), Color.TRANSPARENT, INK, 3f)
                    label(number, 44f, 64f, 44f, 44f, INK)
                },
                "OR" to {
                    shape(PathParser.createPathFromPathData("M50 10Q99 10 98 38Q96 83 50 91Q4 83 2 38Q1 10 50 10Z"), Color.WHITE)
                    label(number, 50f, 47f, 42f, 79f, INK)
                },
                "PA" to {
                    shape(PathParser.createPathFromPathData("M22 4H78L76 21H96L84 96H16L4 21H24Z"), Color.WHITE)
                    label(number, 50f, 53f, 52f, 70f, INK)
                },
                "RI" to {
                    shape(roundRect(1f, 9f, 99f, 91f, 5f), Color.WHITE)
                    shape(roundRect(4f, 12f, 96f, 88f, 4f), Color.WHITE, INK, 2f)
                    label("R.I.", 50f, 27f, 14f, 44f, INK)
                    label(number, 50f, 60f, 43f, 82f, INK)
                },
                "SC" to {
                    shape(roundRect(1f, 10f, 99f, 90f, 5f), 0xff0b4296.toInt())
                    shape(roundRect(4f, 22f, 96f, 87f, 3f), Color.WHITE)
                    label("SOUTH", 17f, 16f, 7f, 26f, Color.WHITE)
                    label("CAROLINA", 80f, 16f, 7f, 33f, Color.WHITE)
                    shape(PathParser.createPathFromPathData("M30 16L37 12H49L51 14H58L65 22L58 31L49 36L42 28Z"), 0xff0b4296.toInt(), Color.WHITE, 1.5f)
                    shape(PathParser.createPathFromPathData("M48 35V25L43 27L45 23L41 22L47 21L44 17L50 19L52 16L52 20L57 19L55 22L59 24L53 25L54 29L51 26V35Z"), Color.WHITE)
                    label(number, 50f, 59f, 42f, 72f, 0xff0b4296.toInt())
                },
                "SD" to {
                    shape(roundRect(2f, 2f, 98f, 98f, 7f), 0xff006c54.toInt())
                    shape(PathParser.createPathFromPathData("M9 8L52 10L89 8L87 16L92 21L94 91L84 85L73 86L64 83L7 81Z"), Color.WHITE)
                    label(number, 49f, 47f, 48f, 72f, INK)
                },
                "TN" to {
                    shape(roundRect(1f, 10f, 99f, 90f, 5f), Color.WHITE)
                    shape(roundRect(4f, 13f, 96f, 87f, 3f), Color.WHITE, INK, 2f)
                    label(number, 50f, 41f, 45f, 75f, INK)
                    shape(PathParser.createPathFromPathData("M6 86L15 71H95L81 86Z"), Color.WHITE, INK, 2f)
                    label("Tennessee", 49f, 79f, 9f, 62f, INK)
                },
                "TX" to {
                    shape(roundRect(4f, 4f, 96f, 96f, 2f), Color.WHITE)
                    label(number, 50f, 38f, 50f, 76f, INK)
                    label("TEXAS", 50f, 79f, 15f, 74f, INK)
                },
                "UT" to {
                    shape(
                        PathParser.createPathFromPathData(
                            "M4 95V78L9 74Q5 67 11 62Q9 56 14 49Q12 43 20 38Q19 31 25 28Q25 20 32 19Q34 11 42 11Q50 0 5" +
                                "8 11Q66 11 68 19Q75 20 75 28Q81 31 80 38Q88 43 86 49Q91 56 89 62Q95 67 91 74L96 78V95Z",
                        ),
                        INK,
                        Color.WHITE,
                        2.8f,
                    )
                    shape(
                        PathParser.createPathFromPathData(
                            "M9 91V81L15 77Q50 89 85 77L91 81V91ZM14 73Q14 33 33 22Q50 29 67 22Q86 33 86 73Q50 84 14 73ZM36 18Q50 4 64 18Q50 24 36 18Z",
                        ),
                        Color.WHITE,
                    )
                    shape(roundRect(44f, 67f, 56f, 80f, 5f), INK)
                    label(number, 50f, 49f, 31f, 58f, INK)
                },
                "VT" to {
                    shape(roundRect(2f, 2f, 98f, 98f, 7f), 0xff00705d.toInt())
                    shape(roundRect(6f, 7f, 94f, 31f, 4f), Color.WHITE)
                    label("VERMONT", 50f, 19f, 14f, 79f, 0xff00705d.toInt())
                    shape(PathParser.createPathFromPathData("M16 36H84Q105 65 84 92H16Q-5 65 16 36Z"), Color.WHITE)
                    label(number, 50f, 64f, 47f, 74f, 0xff00705d.toInt())
                },
                "VA" to {
                    shape(PathParser.createPathFromPathData("M16 3H84Q98 3 98 19V42Q96 80 50 97Q4 80 2 42V19Q2 3 16 3Z"), Color.WHITE)
                    label(number, 50f, 43f, 52f, 76f, INK)
                },
                "WA" to {
                    shape(
                        PathParser.createPathFromPathData(
                            "M53 3Q79 4 82 30L91 43L84 55L76 61L81 69L86 65L83 79L91 88V96H13L32 76L30 71L11 67L12 59L9" +
                                " 55L13 49L6 48L14 33L15 23L23 12L24 8Z",
                        ),
                        Color.WHITE,
                    )
                    label(number, 48f, 41f, 41f, 57f, INK)
                },
                "WV" to {
                    shape(roundRect(6f, 6f, 94f, 94f, 7f), Color.WHITE)
                    label(number, 50f, 50f, 54f, 74f, INK)
                },
                "WI" to {
                    shape(PathParser.createPathFromPathData("M7 6H93L87 16Q98 15 98 26V80Q98 89 88 89H55L50 97L45 89H12Q2 89 2 80V26Q2 15 13 16Z"), Color.WHITE)
                    label(number, 50f, 50f, 53f, 80f, INK)
                },
                "WY" to {
                    shape(roundRect(3f, 3f, 97f, 97f, 5f), 0xffffce17.toInt())
                    label("WYOMING", 50f, 18f, 14f, 82f, INK)
                    label(number, 50f, 49f, 39f, 75f, INK)
                    shape(
                        PathParser.createPathFromPathData(
                            "M40 77L44 80L51 80L55 78L60 79L64 85L61 87L58 84L56 87L60 92L55 91L51 86L46 85L45 92L42 85" +
                                "L43 83L37 80ZM48 81L47 76L44 75L44 73L49 74L52 79L55 76L56 77L52 82Z",
                        ),
                        INK,
                    )
                    circle(48f, 72f, 1.8f, INK)
                    shape(roundRect(45f, 72f, 51f, 73f, 0f), INK)
                },
            )
        val codes = designs.keys
    }
}
