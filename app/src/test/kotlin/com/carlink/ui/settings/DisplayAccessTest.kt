package com.carlink.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.carlink.car.DrivingState
import com.carlink.ui.components.LocalSettingsVisible
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1920dp-h960dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DisplayAccessTest {
    @get:Rule val compose = createComposeRule()

    // Robolectric replaces the application between tests. Drop stores holding its preferences.
    @Before
    @After
    fun resetStores() {
        LoadingAppearanceStore.resetForTest()
        CarPlayLimitStore.resetForTest()
        DriverProfiles.resetForTest()
    }

    @Test
    fun performanceIsHiddenByDefaultAndOnlyComposedWhenEnabled() {
        val mounted = mutableStateOf(true)
        compose.setContent {
            MaterialTheme {
                Column {
                    if (mounted.value) {
                        PerformanceDisclosure { androidx.compose.material3.Text("System performance") }
                    }
                }
            }
        }
        val toggle = compose.onNodeWithText("Show Performance Data")
        val section = compose.onNodeWithText("System performance")
        section.assertDoesNotExist()
        toggle.performClick()
        section.assertExists()
        compose.runOnIdle { mounted.value = false }
        section.assertDoesNotExist()
        compose.runOnIdle { mounted.value = true }
        section.assertExists()
        toggle.performClick()
        section.assertDoesNotExist()
    }

    @Test
    fun hiddenAboutDisposesDiagnosticsAndRestartsOnReopen() {
        val visible = mutableStateOf(false)
        val events = mutableListOf<Boolean>()
        compose.setContent {
            CompositionLocalProvider(LocalSettingsVisible provides visible.value) {
                if (diagnosticsActive()) {
                    DisposableEffect(Unit) {
                        events.add(true)
                        onDispose { events.add(false) }
                    }
                }
            }
        }
        compose.runOnIdle {
            assertEquals(emptyList<Boolean>(), events)
            visible.value = true
        }
        compose.runOnIdle { visible.value = false }
        compose.runOnIdle { visible.value = true }
        compose.runOnIdle { assertEquals(listOf(true, false, true), events) }
    }

    @Test
    fun colorCalibrationClosesWhenRestrictedAndRequiresAnExplicitReopen() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val limit = CarPlayLimitStore.get(context)
        val original = limit.limitWhileDriving
        val wasParked = DrivingState.parked.value
        try {
            DrivingState.setParked(false)
            limit.setLimitWhileDriving(true)
            compose.setContent { MaterialTheme { Column { VideoColorControls() } } }
            val calibrate = compose.onNodeWithText("Calibrate")
            val gamma = compose.onNodeWithText("Gamma")
            calibrate.assertIsNotEnabled()
            gamma.assertDoesNotExist()
            compose.runOnIdle { limit.setLimitWhileDriving(false) }
            calibrate.assertIsEnabled().performClick()
            gamma.assertExists()
            compose.runOnIdle { limit.setLimitWhileDriving(true) }
            gamma.assertDoesNotExist()
            calibrate.assertIsNotEnabled()
            compose.runOnIdle { DrivingState.setParked(true) }
            gamma.assertDoesNotExist()
            calibrate.assertIsEnabled().performClick()
            gamma.assertExists()
            compose.runOnIdle { DrivingState.setParked(false) }
            gamma.assertDoesNotExist()
            calibrate.assertIsNotEnabled()
        } finally {
            DrivingState.setParked(wasParked)
            limit.setLimitWhileDriving(original)
        }
    }

    @Test
    fun mediaBufferAndRefreshFollowActiveLimit() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val limit = CarPlayLimitStore.get(context)
        val original = limit.limitWhileDriving
        val target = if (LayoutStore.get(context).current.music == MusicBuffer.STABLE) MusicBuffer.DEFAULT else MusicBuffer.STABLE
        var choice: MusicBuffer? = null
        try {
            limit.setLimitWhileDriving(true)
            compose.setContent {
                MaterialTheme {
                    val enabled = drivingLimitAllowsEdits(false, limit.flow.collectAsState().value)
                    Column {
                        PlaybackControls(enabled) { choice = it.music }
                        HudSongRow(enabled)
                    }
                }
            }
            val refresh = compose.onNodeWithText("Refresh")
            val option = compose.onNodeWithText(target.label)
            val apply = compose.onNodeWithText("Apply and restart CarPlay")
            val reconnect = compose.onNodeWithText("Reconnect HUD")
            reconnect.assertIsNotEnabled()
            refresh.assertIsNotEnabled()
            option.assertIsNotEnabled()
            compose.runOnIdle { limit.setLimitWhileDriving(false) }
            reconnect.assertIsEnabled()
            refresh.assertIsEnabled()
            option.assertIsEnabled().performClick()
            apply.assertIsEnabled()
            compose.runOnIdle { limit.setLimitWhileDriving(true) }
            apply.assertIsNotEnabled()
            refresh.assertIsNotEnabled()
            compose.runOnIdle { limit.setLimitWhileDriving(false) }
            apply.performClick()
            compose.runOnIdle { assertEquals(target, choice) }
        } finally {
            limit.setLimitWhileDriving(original)
        }
    }

    @Test
    fun displayControlsFollowActiveLimitAndRecheckBeforeSaving() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val limit = CarPlayLimitStore.get(context)
        val appearance = AppearanceStore(context)
        val original = limit.limitWhileDriving
        try {
            DrivingState.setParked(false)
            limit.setLimitWhileDriving(true)
            compose.setContent {
                MaterialTheme {
                    Column {
                        AppearanceControls(appearance)
                        ArtworkImport(logo = true)
                    }
                }
            }
            val maps = compose.onNodeWithText("Always Dark Maps")
            val logo = compose.onNodeWithText("Import logo")
            maps.assertIsNotEnabled()
            logo.assertIsNotEnabled()
            compose.runOnIdle { limit.setLimitWhileDriving(false) }
            logo.assertIsEnabled()
            maps.assertIsEnabled().performClick()
            compose.runOnIdle {
                assertEquals(true, AppearanceStore(context).flow.value.darkMaps)
                limit.setLimitWhileDriving(true)
                appearance.set(CarPlayAppearance())
                assertEquals(true, AppearanceStore(context).flow.value.darkMaps)
            }
            maps.assertIsNotEnabled()
            logo.assertIsNotEnabled()
            compose.runOnIdle { DrivingState.setParked(true) }
            maps.assertIsEnabled()
            logo.assertIsEnabled()
        } finally {
            limit.setLimitWhileDriving(original)
            DrivingState.setParked(false)
        }
    }
}
