package com.carlink.ui.components

import com.carlink.ocbm.UpdateOffer
import com.carlink.ocbm.UpdatePackage
import com.carlink.ocbm.UpdatePhase
import com.carlink.ocbm.UpdateStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The Kept panel's reason in plain words (Scott, 5 Nov), from the adapter's update_result; a two-step update's first line. */
class UpdatePanelsTest {
    @Test
    fun `an update that never answered names both versions`() {
        // The dev adapter's broken-link bench, 5 Nov.
        val kept = UpdatePhase.Kept("1.0.2", "ocbmd heard the host for 121 s and never answered it", "1.0.3")
        assertEquals("The adapter on OCBM 1.0.3 didn't answer Carlink, so it put back OCBM 1.0.2.", keptText(kept))
    }

    @Test
    fun `the other known reasons read plainly too`() {
        assertEquals(
            "OCBM 1.0.3 failed the adapter's start-up self-test, so it put back OCBM 1.0.2.",
            keptText(UpdatePhase.Kept("1.0.2", "its start-up self-test failed (FAILED after 30 s: ocbmd is not running)", "1.0.3")),
        )
        assertEquals(
            "OCBM 1.0.3 didn't start properly twice in a row, so the adapter put back OCBM 1.0.2.",
            keptText(UpdatePhase.Kept("1.0.2", "OCBM 1.0.3 started 2 times in a row without passing its start-up self-test", "1.0.3")),
        )
        assertEquals(
            "Power was lost during the update, so the adapter put back OCBM 1.0.2.",
            keptText(UpdatePhase.Kept("1.0.2", "power was lost while the update was being placed", "1.0.3")),
        )
    }

    @Test
    fun `an unknown reason is shown as it came, and a missing version reads generically`() {
        assertEquals("/usr/sbin/ocbmd is missing.", keptText(UpdatePhase.Kept("1.0.2", "/usr/sbin/ocbmd is missing", "1.0.3")))
        assertEquals(
            "The update failed the adapter's start-up self-test, so it put back the version it had.",
            keptText(UpdatePhase.Kept("the version it had", "its start-up self-test failed")),
        )
    }

    @Test
    fun `an update's first of two steps says so and why, before the step's notes, and one in a single step says nothing more`() {
        // The owner, 1 Dec: "say it is step 1 of 2 and why". Made-up packages.
        val stepOne = UpdatePackage("2.7.1", "1.0.1", 3349, notes = "Its notes.")
        val next = UpdatePackage("2.8.0", "2.7.1", 1200)
        val first = UpdateOffer.InPlace(stepOne, UpdateStep(of = 2, last = next, have = "2.6.5"))
        val why = "Step 1 of 2: OCBM 2.8.0 updates OCBM 2.7.1 or newer, and this adapter runs 2.6.5, so it takes OCBM 2.7.1 first."
        assertEquals(why, first.step?.line(stepOne))
        assertEquals("$why Its notes.", updateLine(first, UpdatePhase.Idle))
        assertEquals("OCBM 2.7.1 available", updateTitle(first, UpdatePhase.Idle))
        val short = UpdateOffer.CannotTake(stepOne, "It needs about 3349 KB of flash, and this adapter has 3000 KB free.", first.step)
        assertEquals("$why It needs about 3349 KB of flash, and this adapter has 3000 KB free.", updateLine(short, UpdatePhase.Idle))
        // An offer in a single step says nothing more.
        assertNull(UpdateOffer.InPlace(next).step)
        assertEquals(null, updateLine(UpdateOffer.InPlace(next), UpdatePhase.Idle))
        assertEquals("Its notes.", updateLine(UpdateOffer.InPlace(stepOne), UpdatePhase.Idle))
    }

    @Test
    fun `the second of two steps says so, in the first one's place before its notes`() {
        // The owner, 1 Dec: "Step 2 of 2", so the driver knows it is the second half of the same update. Made-up package.
        val next = UpdatePackage("2.8.0", "2.7.1", 1200, notes = "Its notes.")
        val second = UpdateOffer.InPlace(next, UpdateStep(of = 2, last = next, have = "2.7.1", at = 2))
        val line = "Step 2 of 2: this adapter now runs OCBM 2.7.1, so it can take OCBM 2.8.0."
        assertEquals(line, second.step?.line(next))
        assertEquals("$line Its notes.", updateLine(second, UpdatePhase.Idle))
        assertEquals("OCBM 2.8.0 available", updateTitle(second, UpdatePhase.Idle))
        assertEquals("Its notes.", updateLine(UpdateOffer.InPlace(next), UpdatePhase.Idle))
    }
}
