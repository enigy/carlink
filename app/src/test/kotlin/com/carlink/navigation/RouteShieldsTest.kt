package com.carlink.navigation

import android.content.Context
import android.text.Spanned
import androidx.car.app.model.CarIconSpan
import androidx.car.app.navigation.model.Step
import androidx.test.core.app.ApplicationProvider
import com.carlink.cluster.ClusterNavigation
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
class RouteShieldsTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()

    private fun tokens(step: Step): List<String> {
        val cue = step.cue!!.toCharSequence()
        if (cue !is Spanned) return emptyList()
        return cue.getSpans(0, cue.length, CarIconSpan::class.java).sortedBy { cue.getSpanStart(it) }.map {
            cue.toString().substring(cue.getSpanStart(it), cue.getSpanEnd(it))
        }
    }

    private fun step(text: String): Step = ClusterStep.primary(NavigationState(roadName = text), ctx)

    @Test
    fun defaultOffAndReversiblePerDriver() {
        val text = "Stay on I-575 SOUTH"
        assertEquals(emptyList<String>(), tokens(step(text)))
        ClusterNavigation.setShields(ctx, true)
        assertEquals(false, ClusterNavigation.shieldsEnabled(ctx, "11:22:33:44:55:66"))
        assertEquals(listOf("I-575"), tokens(step(text)))
        ClusterNavigation.setShields(ctx, false)
        assertEquals(emptyList<String>(), tokens(step(text)))
        assertEquals(text, step(text).cue.toString())
    }

    @Test
    fun tripRetainsTextAndShields() {
        ClusterNavigation.setShields(ctx, true)
        val state =
            NavigationState(
                roadName = "Stay on I-575 SOUTH",
                nextManeuverType = 9,
                nextExitInfo = "7",
                nextRoadName = "US 41 / GA-92 East",
            )
        val trip = TripBuilder.buildTrip(state, ctx)
        assertEquals("Stay on I-575 SOUTH", trip.steps[0].cue.toString())
        assertEquals(listOf("I-575"), tokens(trip.steps[0]))
        assertEquals("Exit 7 · US 41 / GA-92 East", trip.steps[1].cue.toString())
        assertEquals(listOf("US 41", "GA-92"), tokens(trip.steps[1]))
    }

    @Test
    fun exitSignsRequireStructuredNumbersAndStayIndependent() {
        val state = NavigationState(exitInfo = "Exit 273A", roadName = "I-575 South")
        assertEquals(emptyList<String>(), tokens(ClusterStep.primary(state, ctx)))
        ClusterNavigation.setExitSigns(ctx, true)
        assertEquals(false, ClusterNavigation.exitSignsEnabled(ctx, "11:22:33:44:55:66"))
        assertEquals(listOf("Exit 273A"), tokens(ClusterStep.primary(state, ctx)))
        assertEquals(emptyList<String>(), tokens(step("Exit 7 Road")))
        for (exit in listOf("7-9", "Downtown", "Exit 2A/B", "1234", " ")) {
            val plain = state.copy(exitInfo = exit)
            assertEquals(emptyList<String>(), tokens(ClusterStep.primary(plain, ctx)))
        }
        ClusterNavigation.setShields(ctx, true)
        assertEquals(listOf("Exit 273A", "I-575"), tokens(ClusterStep.primary(state, ctx)))
        ClusterNavigation.setExitSigns(ctx, false)
        assertEquals(listOf("I-575"), tokens(ClusterStep.primary(state, ctx)))
    }

    @Test
    fun conservativeMatchingAndBoundedIcons() {
        ClusterNavigation.setShields(ctx, true)
        val plain = "Exit 575 · 400 Main St, US-1234, I-75A, HI-5, 2.5 mi"
        assertEquals(emptyList<String>(), tokens(step(plain)))
        assertEquals(listOf("I‑75", "SR 20"), tokens(step("I‑75 / SR 20 / US 41")))
        assertEquals(listOf("Interstate 285", "U.S. 19"), tokens(step("Interstate 285 to U.S. 19")))
    }
}
