package com.carlink.navigation

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.carlink.car.DrivingState
import com.carlink.cluster.ClusterNavigation
import com.carlink.ui.settings.HudSignsGroup
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h900dp-land")
class HudControlsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun onlyTextScalesAndSwitchesAreIndependent() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val pkg =
            PackageInfo().apply {
                packageName = HudSignProvider.DOMAIN
                applicationInfo =
                    ApplicationInfo().apply {
                        packageName = HudSignProvider.DOMAIN
                        flags = ApplicationInfo.FLAG_SYSTEM
                        enabled = true
                    }
            }
        shadowOf(ctx.packageManager).installPackage(pkg)
        DrivingState.setParked(true)
        try {
            compose.setContent { HudSignsGroup(null, 0, true) }
            val roads = compose.onNodeWithText("Show highway signs")
            val exits = compose.onNodeWithText("Show exit signs")
            val slider = compose.onNodeWithContentDescription("HUD text size")
            compose.onNodeWithContentDescription("Sign size").assertDoesNotExist()
            compose.onNodeWithText("Automatically fit long instructions").assertIsOn()
            roads.assertIsOn().performClick()
            roads.assertIsOff()
            exits.assertIsOn()
            slider.assertIsEnabled().performSemanticsAction(SemanticsActions.SetProgress) { it(150f) }
            compose.onNodeWithText("150%", substring = true).assertExists()
            assertEquals(SignOptions(false, true, true, 150), SignOptions.read(ClusterNavigation.prefs(ctx)))
            exits.performClick()
            slider.assertDoesNotExist()
            roads.performClick()
            exits.assertIsOff()
            slider.assertIsEnabled()
        } finally {
            DrivingState.setParked(false)
        }
    }
}
