package com.carlink.ui.settings

import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.core.view.drawToBitmap
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w1920dp-h960dp-land")
class ProjectionScalePickerTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun trackIs36DpAndSelectorIs8DpWide() {
        lateinit var view: View
        compose.setContent {
            view = LocalView.current
            MaterialTheme {
                Column { ProjectionScalePicker(ProjectionScale.NATIVE, true) {} }
            }
        }
        val bounds = compose.onNodeWithContentDescription("Projection scale").fetchSemanticsNode().boundsInRoot
        val pixels = compose.runOnIdle { view.drawToBitmap() }
        val expected = with(compose.density) { 36.dp.roundToPx() }
        val center = bounds.center.x.toInt()
        val yCenter = bounds.center.y.toInt()
        val thumb = pixels.getPixel(center, yCenter)
        val width = with(compose.density) { 8.dp.roundToPx() }
        val columns = center - width until center + width
        assertEquals(width, columns.count { pixels.getPixel(it, yCenter) == thumb })
        // Sample between the step markers on either side of the thumb.
        for (fraction in listOf(0.23f, 0.77f)) {
            val x = (bounds.left + bounds.width * fraction).toInt()
            val track = pixels.getPixel(x, bounds.center.y.toInt())
            val rows = bounds.top.toInt() until bounds.bottom.toInt()
            assertEquals(expected, rows.count { y -> pixels.getPixel(x, y) == track })
        }
    }

    @Test
    fun otherSnapsToFivePercentAndStaysOpenAcrossNative() {
        val custom = mutableStateOf<ProjectionScale?>(null)
        val enabled = mutableStateOf(true)
        compose.setContent {
            MaterialTheme {
                Column { ProjectionScalePicker(custom.value, enabled.value) { custom.value = it } }
            }
        }
        val slider = compose.onNodeWithContentDescription("Projection scale")
        val native = compose.onNodeWithText("Native")
        native.assertIsSelected()
        slider.assertDoesNotExist()
        compose.onNodeWithText("Other").performClick()
        for ((input, percent) in listOf(60 to 60, 84 to 85, 100 to 100, 113 to 115, 140 to 140)) {
            slider.performSemanticsAction(SemanticsActions.SetProgress) { it(input.toFloat()) }
            compose.runOnIdle { assertEquals(percent, custom.value?.percent) }
            compose.onNodeWithText("Other").assertIsSelected()
        }
        compose.runOnIdle { enabled.value = false }
        slider.assertIsNotEnabled()
        native.assertIsNotEnabled()
        compose.runOnIdle { enabled.value = true }
        native.performClick()
        slider.assertDoesNotExist()
        compose.runOnIdle { assertEquals(null, custom.value) }
    }
}
