package com.carlink.navigation

import android.content.Context
import android.os.Parcel
import android.text.Spanned
import androidx.car.app.model.CarIconSpan
import androidx.car.app.navigation.model.Trip
import androidx.car.app.serialization.Bundler
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.carlink.cluster.ClusterNavigation
import com.carlink.ui.settings.DriverProfiles
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Exercise real Android spans. Robolectric adds a field to CharacterStyle that Bundler rejects. */
@RunWith(AndroidJUnit4::class)
class RouteShieldTransportTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun plainText() = verify(false, false)

    @Test fun highwayOnly() = verify(true, false)

    @Test fun exitOnly() = verify(false, true)

    @Test fun bothSigns() = verify(true, true)

    private fun verify(
        shields: Boolean,
        exits: Boolean,
    ) {
        val previous = ClusterNavigation.shieldsEnabled(ctx)
        val previousExits = ClusterNavigation.exitSignsEnabled(ctx)
        val parcel = Parcel.obtain()
        try {
            ClusterNavigation.setShields(ctx, shields)
            ClusterNavigation.setExitSigns(ctx, exits)
            val state =
                NavigationState(
                    roadName = "I-575 SOUTH",
                    exitInfo = "273A",
                    nextManeuverType = 9,
                    nextRoadName = "US 41 / GA-92 East",
                    nextExitInfo = "Exit 7",
                )
            parcel.writeBundle(Bundler.toBundle(TripBuilder.buildTrip(state, ctx)))
            parcel.setDataPosition(0)
            val restored = Bundler.fromBundle(parcel.readBundle(Trip::class.java.classLoader)!!) as Trip
            val now = restored.steps[0].cue!!.toCharSequence()
            val next = restored.steps[1].cue!!.toCharSequence()
            assertEquals("Exit 273A · I-575 SOUTH", now.toString())
            assertEquals("Exit 7 · US 41 / GA-92 East", next.toString())
            assertEquals(listOfNotNull("Exit 273A".takeIf { exits }, "I-575".takeIf { shields }), tokens(now))
            val expected = listOfNotNull("Exit 7".takeIf { exits }, "US 41".takeIf { shields }, "GA-92".takeIf { shields })
            assertEquals(expected, tokens(next))
        } finally {
            parcel.recycle()
            ClusterNavigation.setShields(ctx, previous)
            ClusterNavigation.setExitSigns(ctx, previousExits)
            // Drain pending apply() writes before Android tears down the instrumentation process.
            val name = DriverProfiles.fileName(ctx, ClusterNavigation.PREFS)
            check(ctx.getSharedPreferences(name, Context.MODE_PRIVATE).edit().commit())
        }
    }

    private fun tokens(cue: CharSequence): List<String> {
        if (cue !is Spanned) return emptyList()
        return cue.getSpans(0, cue.length, CarIconSpan::class.java).sortedBy { cue.getSpanStart(it) }.map {
            val label = cue.toString().substring(cue.getSpanStart(it), cue.getSpanEnd(it))
            val bitmap = it.icon.icon!!.bitmap!!
            assertEquals(100, bitmap.height)
            if (label.startsWith("Exit")) assertEquals(0xff006747.toInt(), bitmap.getPixel(12, 50))
            label
        }
    }
}
