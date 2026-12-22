package com.carlink.navigation

import android.os.Looper
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.Duration

/**
 * The OCBM box's route-guidance JSON (`iap2-core/src/metadata.rs`) → the [NavigationState] the
 * cluster/HUD pipeline renders. Shapes here mirror what `route_guidance()` and `maneuver()` emit.
 */
@RunWith(RobolectricTestRunner::class)
class OcbmNavigationFeedTest {
    @Before
    fun reset() {
        OcbmNavigationFeed.clear()
    }

    @After
    fun tearDown() {
        OcbmNavigationFeed.clear()
    }

    private fun maneuver(
        index: Int,
        type: Int,
        description: String,
        road: String = "",
        exit: String? = null,
    ) = JSONObject().apply {
        put("kind", "maneuver")
        put("index", index)
        put("maneuverType", type)
        put("description", description)
        put("afterManeuverRoadName", road)
        put("distanceM", 1200)
        if (exit != null) put("exitInfo", exit)
    }

    private fun guidance(
        current: Int,
        state: Int = 1,
        toManeuver: Int = 800,
        remaining: Int = 42_000,
        destination: String = "Home",
    ) = JSONObject().apply {
        put("kind", "routeGuidance")
        put("routeGuidanceState", state)
        put("currentManeuverIndex", current)
        put("distanceToManeuverM", toManeuver)
        put("distanceRemainingM", remaining)
        put("timeRemainingSec", 1800)
        put("destinationName", destination)
    }

    @Test
    fun numericRoadHintsOnlyAffectArtwork() {
        OcbmNavigationFeed.onManeuver(maneuver(4, 1, "92\u00a0South", "GA-92"))
        OcbmNavigationFeed.onManeuver(maneuver(5, 1, "I-575\u00a0South"))
        OcbmNavigationFeed.onManeuver(maneuver(6, 3, "Merge onto 575\u00a0South"))
        OcbmNavigationFeed.onRouteGuidance(guidance(current = 4))
        assertEquals("GA 92 South", NavigationStateManager.state.value.hudRoad)
        OcbmNavigationFeed.onRouteGuidance(guidance(current = 6))
        val state = NavigationStateManager.state.value
        assertEquals("Merge onto I 575 South", state.hudRoad)
        assertEquals("Merge onto 575\u00a0South", state.stepCue)
        assertEquals("Merge onto Hwy 75 North", HudRoad.resolve("Merge onto 75 North", "", "I-575 North"))
        assertEquals("Merge onto Hwy 75 North", HudRoad.resolve("Merge onto 75 North", "", "I-75 South"))
        assertEquals("Merge onto US 75 North", HudRoad.resolve("Merge onto 75 North", "US 75", "I-75 North"))
    }

    @Test
    fun liveManeuverAndLookAheadComeFromTheIndex0x5201Names() {
        OcbmNavigationFeed.onManeuver(maneuver(12, 2, "Turn right onto Main St", "Main St"))
        OcbmNavigationFeed.onManeuver(maneuver(13, 8, "Wade Green Rd", "Wade Green Rd", exit = "273"))
        OcbmNavigationFeed.onManeuver(maneuver(14, 9, "I-75 N"))
        OcbmNavigationFeed.onRouteGuidance(guidance(current = 13))

        val s = NavigationStateManager.state.value
        assertEquals(1, s.status)
        assertEquals(8, s.maneuverType)
        assertEquals("Wade Green Rd", s.roadName)
        assertEquals("273", s.exitInfo)
        assertEquals("Exit 273 · Wade Green Rd", s.stepCue)
        assertEquals(800, s.remainDistance)
        assertEquals(42_000, s.distanceToDestination)
        assertEquals(1800, s.timeToDestination)
        assertEquals("Home", s.destinationName)
        assertEquals(9, s.nextManeuverType)
        assertEquals("I-75 N", s.nextRoadName)
        assertNull(s.nextExitInfo)
    }

    @Test
    fun maneuversArrivingAfterTheSummaryStillPublishWhenTheyAreLive() {
        OcbmNavigationFeed.onRouteGuidance(guidance(current = 3))
        assertEquals(0, NavigationStateManager.state.value.maneuverType) // nothing to show yet
        OcbmNavigationFeed.onManeuver(maneuver(3, 1, "Turn left onto Elm St", "Elm St"))
        val s = NavigationStateManager.state.value
        assertEquals(1, s.maneuverType)
        assertEquals("Turn left onto Elm St", s.roadName)
    }

    @Test
    fun junctionGeometryFromTheBoxReachesTheManeuver() {
        val m = maneuver(5, 30, "At the roundabout, take the third exit", "Elm St")
        m.put("junctionAngles", org.json.JSONArray(listOf(-90, 0, 95, 180)))
        m.put("junctionExitAngle", 95)
        OcbmNavigationFeed.onManeuver(m)
        OcbmNavigationFeed.onRouteGuidance(guidance(current = 5))
        val s = NavigationStateManager.state.value
        assertEquals(30, s.maneuverType)
        assertEquals(95, s.exitAngle)
    }

    @Test
    fun endedRouteClearsEverythingAfterTheGrace() {
        OcbmNavigationFeed.onManeuver(maneuver(0, 3, "Head north"))
        OcbmNavigationFeed.onRouteGuidance(guidance(current = 0))
        assertEquals(3, NavigationStateManager.state.value.maneuverType)
        OcbmNavigationFeed.onRouteGuidance(guidance(current = 0, state = 0))
        // A zero alone does not clear: the box was seen sending one every ~4 s mid-route.
        assertEquals(3, NavigationStateManager.state.value.maneuverType)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(7))
        val s = NavigationStateManager.state.value
        assertEquals(0, s.status)
        assertEquals(0, s.maneuverType)
        assertNull(s.roadName)
    }

    @Test
    fun aZeroFollowedByGuidanceKeepsTheTrip() {
        OcbmNavigationFeed.onManeuver(maneuver(0, 3, "Head north"))
        OcbmNavigationFeed.onRouteGuidance(guidance(current = 0))
        OcbmNavigationFeed.onRouteGuidance(guidance(current = 0, state = 0))
        OcbmNavigationFeed.onRouteGuidance(guidance(current = 0))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(7))
        assertEquals(3, NavigationStateManager.state.value.maneuverType)
    }

    @Test
    fun unsignedNumberNeedsMatchingRoadAndPreservesOriginalCue() {
        OcbmNavigationFeed.onRouteGuidance(guidance(8))
        OcbmNavigationFeed.onManeuver(maneuver(8, 1, "92"))
        assertNull(NavigationStateManager.state.value.hudRoad)
        OcbmNavigationFeed.onManeuver(maneuver(8, 1, "92", "GA-400"))
        assertNull(NavigationStateManager.state.value.hudRoad)
        OcbmNavigationFeed.onManeuver(maneuver(8, 1, "92", "GA\u201192 South"))
        assertEquals("GA 92", NavigationStateManager.state.value.hudRoad)
        assertEquals("92", NavigationStateManager.state.value.stepCue)
    }

    @Test
    fun previousStepArrivingAfterMergeCorrectsTheFamily() {
        OcbmNavigationFeed.onManeuver(maneuver(4, 3, "Merge onto 575\u00a0South"))
        OcbmNavigationFeed.onRouteGuidance(guidance(4))
        assertEquals("Merge onto Hwy 575 South", NavigationStateManager.state.value.hudRoad)
        OcbmNavigationFeed.onManeuver(maneuver(3, 1, "I-575 S"))
        assertEquals("Merge onto I 575 South", NavigationStateManager.state.value.hudRoad)
        OcbmNavigationFeed.onManeuver(maneuver(4, 3, "Merge onto 575 South", "I-575 North"))
        assertEquals("Merge onto Hwy 575 South", NavigationStateManager.state.value.hudRoad)
    }

    @Test
    fun currentRoadOnlyAppliesToContinuationAndExpires() {
        OcbmNavigationFeed.onManeuver(maneuver(1, 3, "92"))
        OcbmNavigationFeed.onManeuver(maneuver(2, 3, "92"))
        OcbmNavigationFeed.onRouteGuidance(guidance(1).put("currentRoadName", "GA-92"))
        assertEquals("GA 92", NavigationStateManager.state.value.hudRoad)
        OcbmNavigationFeed.onRouteGuidance(guidance(2))
        assertNull(NavigationStateManager.state.value.hudRoad)
        OcbmNavigationFeed.onManeuver(maneuver(2, 1, "92"))
        OcbmNavigationFeed.onRouteGuidance(guidance(2).put("currentRoadName", "GA-92"))
        assertNull(NavigationStateManager.state.value.hudRoad)
        OcbmNavigationFeed.onManeuver(maneuver(2, 8, "92", "GA-92", "92"))
        assertNull(NavigationStateManager.state.value.hudRoad)
        assertEquals("Exit 92", NavigationStateManager.state.value.stepCue)
    }

    @Test
    fun diagnosticsDoNotContainRouteDetails() {
        val hints = HudRoad.Hints("GA-92", "123 Private St", "I-575 South")
        assertEquals("source=after family=GA after=GA current=different prior=unsigned", HudRoad.decide("92", hints).diagnostic)
        assertEquals("source=unconfirmed family=text after=empty current=absent prior=absent", HudRoad.decide("92", HudRoad.Hints("")).diagnostic)
        assertNull(HudRoad.resolve("92 South Street", "GA-92"))
        assertNull(HudRoad.resolve("Exit 92", "GA-92"))
    }

    @Test
    fun rerouteAndExitInvalidatePriorEvidence() {
        OcbmNavigationFeed.onManeuver(maneuver(1, 1, "On ramp", "I-575 South"))
        OcbmNavigationFeed.onManeuver(maneuver(2, 3, "Merge onto 575 South"))
        OcbmNavigationFeed.onRouteGuidance(guidance(2).put("maneuverTotalCount", 8))
        assertEquals("Merge onto I 575 South", NavigationStateManager.state.value.hudRoad)
        OcbmNavigationFeed.onRouteGuidance(guidance(2).put("maneuverTotalCount", 10))
        assertNull(NavigationStateManager.state.value.stepCue)
        OcbmNavigationFeed.onManeuver(maneuver(2, 3, "Merge onto 575 South"))
        assertEquals("Merge onto Hwy 575 South", NavigationStateManager.state.value.hudRoad)
        OcbmNavigationFeed.onManeuver(maneuver(1, 8, "I-575 South", exit = "12"))
        assertEquals("Merge onto Hwy 575 South", NavigationStateManager.state.value.hudRoad)
    }

    @Test
    fun numberedDestinationAndInterstateMerge() {
        OcbmNavigationFeed.onManeuver(maneuver(0, 2, "I-575 North to Example", "I-575 North"))
        OcbmNavigationFeed.onManeuver(maneuver(1, 3, "Merge onto 575\u00a0North", "SR-92"))
        OcbmNavigationFeed.onManeuver(maneuver(2, 8, "SR-92 to Example", "SR-92", "Exit 7"))
        OcbmNavigationFeed.onManeuver(maneuver(3, 2, "Example Road", "SR-92"))
        OcbmNavigationFeed.onManeuver(maneuver(4, 2, "92 North to Example", "SR-92 N"))
        OcbmNavigationFeed.onRouteGuidance(guidance(1))
        assertEquals("Merge onto I 575 North", NavigationStateManager.state.value.hudRoad)
        OcbmNavigationFeed.onRouteGuidance(guidance(2))
        assertEquals("GA 92 to Example", NavigationStateManager.state.value.hudRoad)
        assertEquals("Exit 7 · SR-92 to Example", NavigationStateManager.state.value.stepCue)
        OcbmNavigationFeed.onRouteGuidance(guidance(4))
        assertEquals("GA 92 North to Example", NavigationStateManager.state.value.hudRoad)
        assertEquals("92 North to Example", NavigationStateManager.state.value.stepCue)
    }

    @Test
    fun stateRouteWithoutConfirmedJunctionIsGeneric() {
        assertEquals("SR 92 North to Example", HudRoad.resolve("92 North to Example", "SR-92 N"))
        assertEquals("SR 92 North toward Example", HudRoad.resolve("92 North toward Example", "SR-92 N"))
        assertNull(HudRoad.resolve("92 North Street", "SR-92"))
        assertEquals("Merge onto Hwy 575 North", HudRoad.resolve("Merge onto 575 North", "SR-92", "I-575 South"))
        assertEquals("Merge onto Hwy 575 North", HudRoad.resolve("Merge onto 575 North", "I-575 South", "I-575 North"))
    }

    @Test
    fun replacementBurstBeforeSummaryPreservesNewFieldsAndRemovesOldTail() {
        for (i in 0..3) OcbmNavigationFeed.onManeuver(maneuver(i, 2, "Old"))
        OcbmNavigationFeed.onRouteGuidance(guidance(2).put("maneuverTotalCount", 4))
        OcbmNavigationFeed.onManeuver(maneuver(0, 2, "Old"))
        OcbmNavigationFeed.onManeuver(maneuver(1, 2, "92 North to Example", "SR-92 N"))
        OcbmNavigationFeed.onRouteGuidance(guidance(1).put("maneuverTotalCount", 2))
        assertEquals("SR 92 North to Example", NavigationStateManager.state.value.hudRoad)
        assertNull(NavigationStateManager.state.value.nextRoadName)
        assertEquals("maneuvers=2", OcbmNavigationFeed.describe().substringBefore(" "))
    }
}
