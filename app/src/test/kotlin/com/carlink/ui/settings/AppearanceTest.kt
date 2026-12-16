package com.carlink.ui.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.carlink.car.DrivingState
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class AppearanceTest {
    @Test fun vehicleLightDarkAndMapOverride() {
        for (theme in CarPlayTheme.entries) {
            for (night in listOf(true, false)) {
                val ui = theme == CarPlayTheme.DARK || (night && theme == CarPlayTheme.VEHICLE)
                val follow = CarPlayAppearance(theme)
                val maps = follow.copy(darkMaps = true)
                assertEquals(ui, follow.darkInterface(night))
                assertEquals(ui, maps.darkInterface(night))
                assertEquals(ui, follow.darkMap(night))
                assertEquals(true, maps.darkMap(night))
            }
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ProjectionPreferenceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun existingLayoutUpgradesWithoutChangingTheSplit() {
        context
            .getSharedPreferences("carlink_layout", Context.MODE_PRIVATE)
            .edit()
            .putString("layout", "right")
            .putString("pane_width", "35")
            .commit()
        val store = LayoutStore.get(context)
        assertEquals(LayoutConfig(PaneLayout.MEDIA_RIGHT, PaneWidth.WIDE), store.current)
        val changed = store.current.copy(scale = ProjectionScale.fromPercent(125), frameLimit = FrameLimit.THIRTY)
        store.set(changed)
        val prefs = context.getSharedPreferences("carlink_layout", Context.MODE_PRIVATE)
        assertEquals(125, prefs.getInt("projection_scale", 0))
        assertEquals(30, prefs.getInt("projection_fps", 0))
        val built = SessionSettings(DisplayMode.DEFAULT, changed.defaults(), DriveSide.DEFAULT, false)
        assertEquals(listOf("Projection scale", "Maximum frame rate"), built.differences(built.copy(layout = changed)))
    }

    @Test fun appearanceRequiresParkAndPersists() {
        val before = AppearanceStore(context)
        val requested = CarPlayAppearance(CarPlayTheme.LIGHT, true)
        DrivingState.setParked(false)
        before.set(requested)
        assertEquals(CarPlayAppearance(), before.flow.value)
        try {
            DrivingState.setParked(true)
            before.set(requested)
            assertEquals(requested, AppearanceStore(context).flow.value)
        } finally {
            DrivingState.setParked(false)
        }
    }
}
