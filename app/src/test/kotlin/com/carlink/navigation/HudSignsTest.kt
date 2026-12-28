package com.carlink.navigation

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.carlink.cluster.ClusterNavigation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
class HudSignsTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()

    private fun draw(
        text: String,
        options: SignOptions = SignOptions(),
    ) = requireNotNull(HudArtwork.render(text, options))

    @Test fun cueDiagnostics() {
        val raw = "Towne Lake Pkwy to Woodstock"
        val state = NavigationState(status = 1, roadName = raw, nextManeuverType = 1)
        val wrapped = HudSigns.wrap(raw)
        assertEquals("Towne Lake Pkwy\nto Woodstock", wrapped)
        val report = HudSigns.diagnostic(state, wrapped)
        assertTrue("path=wrap" in report && "inputLF=false outputLF=true" in report)
        assertFalse("Woodstock" in report)
        assertTrue("inputLF=true outputLF=true" in HudSigns.diagnostic(state.copy(roadName = wrapped), wrapped))
        val image = HudSigns.diagnostic(state, "content://example.hudsign/private")
        assertTrue("path=image" in image && "private" !in image)
    }

    @Test fun nativeRows() {
        val original = "North Peachtree Industrial Boulevard"
        val wrapped = HudSigns.wrap(original)
        assertEquals("North Peachtree\nIndustrial Boulevard", wrapped)
        assertEquals(original, wrapped.replace('\n', ' '))
        for (text in listOf("Main Street", "TOP A\nBOTTOM B", "A".repeat(40))) {
            assertEquals(text, HudSigns.wrap(text))
        }
        for (label in listOf("Exit 123A", "US 66", "GA 92", "Highway 92")) {
            assertTrue(HudSigns.wrap("Stay on $label toward Atlanta").contains(label))
        }
        val state = NavigationState(status = 1, roadName = original, nextManeuverType = 1, nextRoadName = "Main Street")
        val trip = TripBuilder.buildTrip(state, ctx, wrapped)
        val first = trip.steps.first()
        val next = trip.steps.last()
        assertEquals(wrapped, first.cue.toString())
        assertEquals("Main Street", next.cue.toString())
        assertEquals(original, state.stepCue)
    }

    @Test fun examples() {
        for ((cue, kind) in mapOf(
            "I-575" to "I",
            "I‑75" to "I",
            "GA 92" to "GA",
            "Highway 92" to "HWY",
            "SR-92" to "SR",
            "State Route 92" to "SR",
            "US 66" to "US",
            "U.S. Highway 41" to "US",
            "Exit 321B" to "EXIT",
        )) {
            val result = draw(cue)
            assertEquals(kind, result.families)
            assertEquals(mapOf("EXIT" to "226x100", "I" to "134x100", "GA" to "100x100")[kind] ?: "120x100", result.pixels)
        }
    }

    @Test fun independent() {
        val cue = "Exit 321B · I-75 SOUTH"
        assertEquals("EXIT+I", draw(cue).families)
        assertEquals("I", draw(cue, SignOptions(exits = false)).families)
        assertEquals("EXIT", draw(cue, SignOptions(roads = false)).families)
        assertNull(HudArtwork.render(cue, SignOptions(false, false)))
        assertEquals("134x100", draw("I-575", SignOptions(percent = 180)).pixels)
    }

    @Test fun fit() {
        val long = "Stay on I-575 SOUTH toward Atlanta"
        assertEquals(165, draw("Take Exit 123A").percent)
        assertTrue(draw(long).percent in 100..145)
        assertTrue(draw(long).pixels.substringBefore("x").toInt() <= 874)
        assertEquals(180, draw(long, SignOptions(fit = false, percent = 180)).percent)
        assertEquals(90, draw(long, SignOptions(percent = 90)).percent)
    }

    @Test fun destinationBreak() {
        assertEquals("I-575 SOUTH\ntoward Atlanta", HudSigns.wrap("I-575 SOUTH toward Atlanta"))
        assertEquals("Highway 92\ntoward Alpharetta", HudSigns.wrap("Highway 92 toward Alpharetta"))
    }

    @Test fun preferredLayouts() {
        val full = "Stay on I-575 SOUTH toward Atlanta"
        val compact = "I-575 S toward Atlanta"
        assertEquals(165, draw(compact).percent)
        assertEquals(145, draw(full).percent)
        assertEquals(165, draw("Exit 123A toward Marietta").percent)
        assertTrue(draw(full).png.contentEquals(draw("Stay on $compact").png))
        assertFalse(draw(full).png.contentEquals(draw(compact).png))
        val long = "I-575 SOUTH toward Chattanooga"
        assertTrue(draw("Stay on $long").png.contentEquals(draw(long).png))
        assertFalse(draw("Merge onto $long").png.contentEquals(draw(long).png))
        val manual = SignOptions(fit = false)
        assertFalse(draw(full, manual).png.contentEquals(draw("Stay on $compact", manual).png))
        assertFalse(draw("I-75 South Street").png.contentEquals(draw("I-75 S Street").png))
    }

    @Test fun shortCompassWordsStayWhole() {
        for (cue in listOf("I-575\u00a0South", "I-75\u00a0North", "US 66 East", "GA 92 West")) {
            val short = cue.dropLastWhile { it.isLowerCase() }
            for (percent in 60..180 step 5) {
                val options = SignOptions(percent = percent)
                val full = draw(cue, options)
                assertEquals(percent, full.percent)
                assertFalse(full.png.contentEquals(draw(short, options).png))
            }
        }
        val long = "Stay on I-575 SOUTH toward Atlanta"
        val small = SignOptions(percent = 75)
        assertFalse(draw(long, small).png.contentEquals(draw("Stay on I-575 S toward Atlanta", small).png))
    }

    @Test fun numericDirections() {
        assertEquals("HWY", draw("92\u00a0South").families)
        assertEquals("HWY", draw("Merge onto 575\u00a0South").families)
        assertNull(HudArtwork.render("92 South", SignOptions(roads = false)))
        for (cue in listOf("92", "92 South Street", "Exit 92 South", "0 North", "92.5 South", "Turn in 92 feet")) {
            assertNull(HudRoad.resolve(cue))
        }
        assertEquals("EXIT", draw("Exit 92 South").families)
    }

    @Test fun fallback() {
        for (cue in listOf("Main St", "Exit 2.5 miles", "Exit 12345", "I-75th", "Highway 92B", "92", "I-575 " + "W".repeat(99))) {
            assertNull(cue, HudArtwork.render(cue, SignOptions()))
        }
    }

    @Test fun profiles() {
        val first = ClusterNavigation.prefs(ctx, "11:22:33:44:55:66")
        val second = ClusterNavigation.prefs(ctx, "aa:bb:cc:dd:ee:ff")
        val custom = SignOptions(false, true, false, 145)
        custom.save(first)
        assertEquals(custom, SignOptions.read(first))
        assertEquals(SignOptions(), SignOptions.read(second))
    }

    @Test fun currentOnly() {
        val state = NavigationState(status = 1, roadName = "I-575", exitInfo = "123", nextManeuverType = 1, nextRoadName = "US 66")
        val uri = "content://test.hudsign/example"
        val original = TripBuilder.buildTrip(state, ctx)
        val actual = TripBuilder.buildTrip(state, ctx, uri)
        assertEquals(
            uri,
            actual.steps
                .first()
                .cue
                .toString(),
        )
        assertEquals(
            "US 66",
            actual.steps
                .last()
                .cue
                .toString(),
        )
        assertEquals(
            original.steps
                .first()
                .maneuver!!
                .type,
            actual.steps
                .first()
                .maneuver!!
                .type,
        )
        assertEquals(original.stepTravelEstimates.first().remainingDistance, actual.stepTravelEstimates.first().remainingDistance)
        assertEquals("Exit 123 · I-575", state.stepCue)
    }

    private fun installRenderer() {
        assertFalse(HudSigns.supported(ctx))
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
        assertTrue(HudSigns.supported(ctx))
    }

    @Test fun stackedExitLabelAndVariableWidth() {
        val sign = RouteShields.icon("EXIT", "123A")
        val white = android.graphics.Color.WHITE
        assertEquals(listOf(118, 154, 190, 226), listOf("7", "12", "123", "123A").map { RouteShields.icon("EXIT", it).width })
        for (row in listOf(17, 31, 45, 55, 69, 83)) assertTrue((13..43).any { sign.getPixel(it, row) == white })
        assertTrue((13..43).none { sign.getPixel(it, 50) == white })
        for (row in listOf(21, 33, 50, 78)) assertTrue((50..210).any { sign.getPixel(it, row) == white })
        assertEquals("EXIT", draw("Exit 123A").families)
    }

    @Test fun timeoutRevertsToText() =
        runBlocking {
            installRenderer()
            var latch = CompletableDeferred<Unit>()
            val signs = HudSigns(ctx, this) { latch.complete(Unit) }
            try {
                assertNull(signs.cue("GA 92"))
                withTimeout(4000) { latch.await() }
                latch = CompletableDeferred()
                assertTrue(signs.cue("GA 92")!!.startsWith("content://"))
                withTimeout(6000) { latch.await() }
                assertNull(HudSignProvider.active.get())
                assertEquals("GA 92", signs.cue("GA 92"))
            } finally {
                signs.clear()
            }
        }

    @Test fun session() =
        runBlocking {
            installRenderer()
            val latch = CompletableDeferred<Unit>()
            val signs = HudSigns(ctx, this) { latch.complete(Unit) }
            try {
                assertNull(signs.cue("I-575"))
                withTimeout(4000) { latch.await() }
                val uri = Uri.parse(signs.cue("I-575"))
                val image = HudSignProvider.active.get()
                assertNotNull(image)
                assertSame(image, HudSignProvider.resolve(uri, "r", HudSignProvider.DOMAIN))
                assertNull(HudSignProvider.resolve(uri, "r", "other"))
                assertNull(HudSignProvider.resolve(uri, "rw", HudSignProvider.DOMAIN))
                assertNull(HudSignProvider.resolve(Uri.withAppendedPath(uri, "bad"), "r", HudSignProvider.DOMAIN))
                assertEquals(uri.toString(), signs.cue("I-575"))
                signs.cue("Main Street")
                assertNull(HudSignProvider.resolve(uri, "r", HudSignProvider.DOMAIN))
            } finally {
                signs.clear()
            }
        }

    @Test fun prewarmReplacesObsoleteCueWithoutPublishingText() =
        runBlocking {
            installRenderer()
            var refreshes = 0
            val signs = HudSigns(ctx, this) { refreshes++ }
            try {
                signs.prepare("Exit 7")
                signs.prepare("575 North", "I-575 North")
                val job = coroutineContext[kotlinx.coroutines.Job]!!
                val workers = job.children.toList()
                withTimeout(4000) { workers.forEach { it.join() } }
                assertNull(HudSignProvider.active.get())
                val first = signs.cue("575 North", "I-575 North")
                assertTrue(first!!.startsWith("content://"))
                assertEquals(
                    "I",
                    HudSignProvider.active
                        .get()!!
                        .artwork.families,
                )
                assertEquals(0, refreshes)
                assertEquals(first, signs.cue("575 North", "I-575 North"))
            } finally {
                signs.clear()
            }
        }

    @Test fun georgiaOutlineAndLongText() {
        for (number in listOf("9", "92", "400")) {
            val shape = RouteShields.icon("GA", number)
            assertEquals(100, shape.width)
            assertEquals(100, shape.height)
            assertEquals(0, shape.getPixel(90, 10))
            assertEquals(android.graphics.Color.WHITE, shape.getPixel(25, 15))
        }
        val cue = "GA 92 West toward Downtown Woodstock"
        for (percent in listOf(155, 165, 180)) {
            val art = draw(cue, SignOptions(percent = percent))
            assertTrue("effective ${art.percent}", art.percent >= 145)
            assertTrue(art.pixels.substringBefore("x").toInt() <= 874)
        }
        assertTrue(draw(cue, SignOptions(percent = 130)).percent <= 130)
        assertEquals("EXIT+GA", draw("Exit 123A to GA 92 East").families)
        assertEquals("EXIT", draw("Exit 123A to GA 92 East", SignOptions(roads = false)).families)
        assertEquals("GA", draw("Exit 123A to GA 92 East", SignOptions(exits = false)).families)
    }

    @Test fun routeSuffix() {
        val merge = HudRoad.resolve("Merge onto 575 North", "SR-92", "I-575 North")
        assertEquals("I", draw(requireNotNull(merge)).families)
        val signed = HudRoad.resolve("92 North to Example", "SR-92 N")
        assertEquals("SR", draw(requireNotNull(signed)).families)
        assertEquals("EXIT+SR", draw("Exit 7 · SR-92 to Example").families)
        assertEquals("EXIT+GA", draw("Exit 7 · GA 92 to Example").families)
        assertEquals("SR", draw("Turn onto SR-92 North").families)
    }
}
