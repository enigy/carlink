package com.carlink.navigation

import android.content.Context
import android.text.Spanned
import androidx.car.app.model.CarIconSpan
import androidx.test.core.app.ApplicationProvider
import com.carlink.cluster.ClusterNavigation
import com.carlink.ui.settings.DriverProfiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
class PlainHudCueTest {
    @Test
    fun `both steps keep route and exit text when 417 sign preferences are enabled`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = DriverProfiles.fileName(context, ClusterNavigation.PREFS)
        context
            .getSharedPreferences(file, Context.MODE_PRIVATE)
            .edit()
            .putBoolean("road_shields", true)
            .putBoolean("exit_signs", true)
            .apply()
        val state =
            NavigationState(
                status = 1,
                roadName = "I-575 SOUTH",
                exitInfo = "123",
                nextManeuverType = 1,
                nextRoadName = "US 66",
                nextExitInfo = "7A",
            )
        val steps = TripBuilder.buildTrip(state, context).steps
        assertEquals(listOf("Exit 123 · I-575 SOUTH", "Exit 7A · US 66"), steps.map { it.cue.toString() })
        for (step in steps) {
            val cue = step.cue!!.toCharSequence()
            assertTrue(cue !is Spanned || cue.getSpans(0, cue.length, CarIconSpan::class.java).isEmpty())
        }
    }
}
