package com.carlink.navigation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StateShieldDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun allStates() {
        val boundaries = StateBoundaries(context)
        val sheet = Bitmap.createBitmap(1200, 760, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(0xff132033.toInt())
        val paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 19f
                textAlign = Paint.Align.CENTER
            }
        val samples =
            """
            AK 64.84 -147.72
            AL 32.37 -86.30
            AR 34.75 -92.29
            AZ 33.45 -112.07
            CA 38.58 -121.49
            CO 39.74 -104.99
            CT 41.76 -72.67
            DE 39.16 -75.52
            FL 30.44 -84.28
            GA 34.09 -84.52
            HI 21.31 -157.86
            IA 41.59 -93.62
            ID 43.62 -116.20
            IL 39.8 -89.65
            IN 39.77 -86.16
            KS 39.05 -95.67
            KY 38.20 -84.87
            LA 30.45 -91.14
            MA 42.35 -71.07
            MD 39.29 -76.62
            ME 44.31 -69.78
            MI 42.73 -84.55
            MN 44.95 -93.1
            MO 38.57 -92.19
            MS 32.30 -90.18
            MT 46.59 -112.02
            NC 35.78 -78.64
            ND 46.81 -100.78
            NE 40.81 -96.70
            NH 43.21 -71.54
            NJ 40.73 -74.17
            NM 35.68 -105.94
            NV 39.16 -119.77
            NY 42.65 -73.77
            OH 39.96 -83.0
            OK 35.47 -97.52
            OR 44.94 -123.03
            PA 40.27 -76.87
            RI 41.82 -71.41
            SC 34.0 -81.03
            SD 44.37 -100.35
            TN 36.16 -86.78
            TX 30.27 -97.74
            UT 40.76 -111.89
            VA 37.54 -77.43
            VT 44.26 -72.58
            WA 47.04 -122.90
            WI 43.07 -89.4
            WV 38.35 -81.63
            WY 41.14 -104.82
            """.trimIndent().lines()
        assertEquals(50, StateShield.codes.size)
        assertEquals(StateShield.codes, samples.map { it.take(2) }.toSet())
        samples.forEachIndexed { i, line ->
            val (code, lat, lon) = line.split(" ")
            val region = boundaries.resolve(lat.toDouble(), lon.toDouble(), 10f)
            assertEquals(code, region)
            val choice = StateRoad.localize(HudRoad.decide("SR-92", HudRoad.Hints()), "SR-92", region)
            assertEquals("$code 92", choice.artwork)
            val image = RouteShields.icon(code, "92")
            assertFalse(image.sameAs(RouteShields.icon(code, "400")))
            for (number in listOf("1", "92", "400", "1234")) {
                val result = requireNotNull(HudArtwork.render("$code-$number", SignOptions()))
                assertEquals(code, result.families)
                assertEquals("100x100", result.pixels)
            }
            val x = (i % 10) * 120f + 10f
            val y = (i / 10) * 152f + 10f
            canvas.drawBitmap(image, x, y, null)
            canvas.drawText(code, x + 50, y + 124, paint)
        }
        assertNull(boundaries.resolve(0.0, 0.0, 5f))
        assertNull(boundaries.resolve(34.1, -84.5, 500f))
        assertNull(boundaries.resolve(39.0, -120.0, 10f))
        context.openFileOutput("shields.png", 0).use { assertTrue(sheet.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    @Test
    fun transitionReplay() {
        val feed = OcbmNavigationFeed
        feed.clear()
        try {
            for ((i, road) in listOf("I-575 North", "SR-92 North", "FL-400").withIndex()) {
                feed.onManeuver(
                    JSONObject()
                        .put("index", i)
                        .put("description", road)
                        .put("afterManeuverRoadName", "SR-92 North")
                        .put("maneuverType", i + 1),
                )
            }
            val summary = JSONObject().put("routeGuidanceState", 1).put("currentManeuverIndex", 0)
            feed.onRouteGuidance(summary)
            feed.updateRegion("GA")
            TurnAlert.onCarSpeed(12.0, android.os.SystemClock.elapsedRealtime())
            feed.onRouteGuidance(summary.put("currentManeuverIndex", 1).put("currentRoadName", "SR-92 North"))
            assertEquals("GA 92 North", NavigationStateManager.state.value.hudRoad)
            feed.updateRegion("NC")
            assertEquals("NC 92 North", NavigationStateManager.state.value.hudRoad)
            feed.updateRegion(null)
            assertNull(NavigationStateManager.state.value.hudRoad)
            feed.updateRegion("GA")
            feed.onRouteGuidance(summary.put("currentManeuverIndex", 2).put("roadClass", "private").put("currentRoadName", ""))
            assertEquals("FL-400", NavigationStateManager.state.value.stepCue)
            assertNull(NavigationStateManager.state.value.hudRoad)
        } finally {
            feed.clear()
            TurnAlert.reset()
        }
    }

    @Test
    fun gpsAndFallback() {
        val lookup = HudRegion(context)
        val fix =
            android.location.Location("gps").apply {
                latitude = 34.09
                longitude = -84.52
                elapsedRealtimeNanos = 5000000000L
                accuracy = 15f
            }
        assertEquals("GA", lookup.resolve(fix, 6000L))
        assertNull(lookup.resolve(fix, 21000L))
        assertNull(lookup.sample(false))
        val options = SignOptions()
        assertEquals("SR", HudArtwork.render("SR-92", options)?.families)
        assertEquals("EXIT+FL", HudArtwork.render("Exit 7 to FL-92", options)?.families)
        assertEquals("CA", HudArtwork.render("California State Route 1", options)?.families)
        assertEquals("I+US", HudArtwork.render("I-575 / US 92", options)?.families)
        assertNull(HudArtwork.render("IN 500 feet", options))
        assertNull(HudArtwork.render("in 300 meters", options))
        assertNull(HudArtwork.render("FL-92", options.copy(roads = false)))
    }
}
