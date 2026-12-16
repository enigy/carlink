package com.carlink.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.Surface
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import com.carlink.ui.components.AdjustedVideoView
import com.carlink.ui.components.VideoSurfaceView
import com.carlink.ui.settings.VideoColor
import com.carlink.ui.settings.graySteps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** Feed known pixels to the same external texture used by the codec, without a phone or adapter. */
class VideoColorInstrumentedTest : VideoSurfaceView.Callback {
    private val inputs = ArrayBlockingQueue<Surface>(2)
    private lateinit var view: AdjustedVideoView

    override fun onSurfaceCreated(
        surface: Surface,
        width: Int,
        height: Int,
    ) {
        inputs.offer(surface)
    }

    override fun onSurfaceChanged(
        width: Int,
        height: Int,
    ) = Unit

    override fun onSurfaceDestroyed() = Unit

    override fun onTouchEvent(event: MotionEvent) = true

    @Test
    fun shaderMatchesPreviewAndPreservesOrientation() {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity {
                view = AdjustedVideoView(it, this) { error("GPU setup failed") }
                it.setContentView(view)
            }
            val surface = checkNotNull(inputs.poll(10, TimeUnit.SECONDS))
            val canvas = surface.lockCanvas(null)
            val paint = Paint()
            val width = canvas.width.toFloat() / graySteps.size
            canvas.drawColor(Color.RED)
            graySteps.forEachIndexed { i, gray ->
                paint.color = Color.rgb(gray, gray, gray)
                canvas.drawRect(i * width, 0f, (i + 1) * width, canvas.height / 2f, paint)
            }
            surface.unlockCanvasAndPost(canvas)
            for (color in listOf(VideoColor(), VideoColor(120, 80, 5), VideoColor(80, 120, -5), VideoColor())) {
                scenario.onActivity { view.adjust(color) }
                verify(color)
            }
        }
    }

    private fun verify(color: VideoColor) {
        val target = Bitmap.createBitmap(graySteps.size * 4, 8, Bitmap.Config.ARGB_8888)
        val copied = ArrayBlockingQueue<Int>(1)
        var actual = emptyList<Int>()
        repeat(30) {
            Thread.sleep(50)
            PixelCopy.request(view, target, { copied.offer(it) }, Handler(Looper.getMainLooper()))
            if (copied.poll(2, TimeUnit.SECONDS) == PixelCopy.SUCCESS) {
                actual = graySteps.indices.map { i -> Color.green(target.getPixel(i * 4 + 2, 2)) }
                if (graySteps.indices.all { i -> abs(actual[i] - color.gray(graySteps[i])) <= 2 }) {
                    val marker = target.getPixel(2, 6)
                    assertTrue(Color.red(marker) > Color.green(marker))
                    assertEquals(Color.blue(marker), Color.green(marker))
                    return
                }
            }
        }
        error("Expected ${graySteps.map(color::gray)} for $color, received $actual")
    }
}
