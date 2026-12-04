package com.carlink.ocbm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The update's pure rules: OCBM version order, what Settings offers, and the adapter's result lines. */
class AdapterUpdateTest {
    private val pkg = UpdatePackage(version = "1.1.0", fromMin = "1.0.0", needKb = 800)

    private fun trial(version: String? = "1.0.0") = OneFileInstall(InstallMode.TRIAL, version)

    // ---- version order, as ocbm_update.sh `newer` has it --------------------------------------------

    @Test
    fun `versions compare as numbers, part by part`() {
        assertTrue(OcbmVersion.newer("1.1.0", "1.0.0"))
        assertTrue(OcbmVersion.newer("1.10.0", "1.9.0"))
        assertTrue(OcbmVersion.newer("2.0", "1.9.9"))
        assertFalse(OcbmVersion.newer("1.0.0", "1.0.0"))
        assertFalse(OcbmVersion.newer("1.0.0", "1.0.1"))
    }

    @Test
    fun `a pre-release is newer than the version before it, and older than its own release`() {
        // The same three cases tools/ocbm_update_test.sh checks on the adapter's side (enigy/ocbm f8f18c8).
        assertTrue(OcbmVersion.newer("1.1.0-beta.1", "1.0.0"))
        assertFalse(OcbmVersion.newer("1.1.0-beta.2", "1.1.0"))
        assertTrue(OcbmVersion.newer("1.1.0", "1.1.0-beta.2"))
        assertTrue(OcbmVersion.newer("1.1.0-beta.2", "1.1.0-beta.1"))
    }

    // ---- the offer -----------------------------------------------------------------------------

    @Test
    fun `a newer package that fits is offered in place`() {
        assertEquals(UpdateOffer.InPlace(pkg), updateOffer(trial(), takesUpdates = true, pkgs = listOf(pkg), freeKb = 1252))
        assertEquals(UpdateOffer.InPlace(pkg), updateOffer(OneFileInstall(InstallMode.FINAL, "1.0.0"), true, listOf(pkg), 3900))
    }

    @Test
    fun `an adapter that did not say its free flash is offered in place, and checks for itself`() {
        assertEquals(UpdateOffer.InPlace(pkg), updateOffer(trial(), true, listOf(pkg), freeKb = null))
    }

    @Test
    fun `nothing is offered without a package, a newer one, a known version or CAP_UPDATE`() {
        assertEquals(UpdateOffer.None, updateOffer(trial(), true, pkgs = emptyList(), freeKb = 1252))
        assertEquals(UpdateOffer.None, updateOffer(trial("1.1.0"), true, listOf(pkg), 1252))
        assertEquals(UpdateOffer.None, updateOffer(trial("1.2.0"), true, listOf(pkg), 1252))
        assertEquals(UpdateOffer.None, updateOffer(trial(version = null), true, listOf(pkg), 1252))
        assertEquals(UpdateOffer.None, updateOffer(null, true, listOf(pkg), 1252))
        assertEquals(UpdateOffer.None, updateOffer(trial(), takesUpdates = false, pkgs = listOf(pkg), freeKb = 1252))
    }

    @Test
    fun `a trial adapter without room finishes its install first, and is told why`() {
        // Scott, 1 Nov: the truck's trial has 964 KB free, and an update replacing btd and carplayd needs about 2.1 MB.
        val offer = updateOffer(trial(), true, listOf(pkg), freeKb = 700)
        assertEquals(UpdateOffer.FinishFirst(pkg, "It needs about 800 KB of flash, and this adapter has 700 KB free."), offer)
    }

    @Test
    fun `from a build that doesn't send the install confirm, a trial adapter without room can't take it, and says why`() {
        val offer = updateOffer(trial(), true, listOf(pkg), freeKb = 700, canFinish = false)
        assertEquals(UpdateOffer.CannotTake(pkg, "It needs about 800 KB of flash, and this adapter has 700 KB free. $NO_FINISH"), offer)
    }

    @Test
    fun `an adapter older than the package's FROM_MIN can't take it, and finishing wouldn't help`() {
        val reason = "It updates OCBM 1.0.0 or newer, and this adapter runs 0.9.0."
        assertEquals(UpdateOffer.CannotTake(pkg, reason), updateOffer(trial("0.9.0"), true, listOf(pkg), 1252))
        assertEquals(UpdateOffer.CannotTake(pkg, reason), updateOffer(trial("0.9.0"), true, listOf(pkg), freeKb = 700))
    }

    @Test
    fun `a final adapter without room can't take it`() {
        val offer = updateOffer(OneFileInstall(InstallMode.FINAL, "1.0.0"), true, listOf(pkg), freeKb = 500)
        assertEquals(UpdateOffer.CannotTake(pkg, "It needs about 800 KB of flash, and this adapter has 500 KB free."), offer)
    }

    @Test
    fun `the install finishes for an update only after a passed self-test and a CarPlay session`() {
        assertNull(finishBlocked("PASSED in 4 s", carriedCarPlay = true))
        assertTrue(finishBlocked("FAILED after 60 s: no /dev/usb_accessory", carriedCarPlay = true).orEmpty().contains("self-test"))
        assertTrue("unreadable counts as not passed", finishBlocked(null, carriedCarPlay = true).orEmpty().contains("self-test"))
        assertTrue(finishBlocked("PASSED in 4 s", carriedCarPlay = false).orEmpty().contains("CarPlay"))
    }

    @Test
    fun `a confirmed install waits for the drive to end, fitting or not`() {
        assertEquals(UpdateOffer.AfterThisDrive(pkg), updateOffer(OneFileInstall(InstallMode.CONFIRMED, "1.0.0"), true, listOf(pkg), 3900))
        assertEquals(UpdateOffer.AfterThisDrive(pkg), updateOffer(OneFileInstall(InstallMode.CONFIRMED, "1.0.0"), true, listOf(pkg), 100))
    }

    // ---- two-step updates (the owner, 1 Dec) ----------------------------------------------------------

    /** The published 2.7.1 as this build pins it, and a made-up test pin after it, which updates from 2.7.1 only, as the pinned 3.0.0 does. */
    private val published = pinned("2.7.1")
    private val next = UpdatePackage(version = "2.8.0", fromMin = "2.7.1", needKb = 1200, notes = "A made-up next release.")
    private val pins = listOf(next, published)

    /** This build's pin of [version]. */
    private fun pinned(version: String) = AdapterUpdates.PINS.single { it.pkg.version == version }.pkg

    @Test
    fun `this release pins the published 2_7_1 and 3_0_0, so an adapter from 1_0_1 to 2_7_0 takes both in two steps, one on 2_7_1 takes 3_0_0, and a trial fits neither`() {
        val real = AdapterUpdates.PINS.map { it.pkg }
        val newest = pinned("3.0.0")
        assertEquals("pinned in any order", listOf("2.7.1", "3.0.0"), real.map { it.version }.sorted())
        assertEquals("1.0.1", published.fromMin)
        assertEquals("2.7.1", newest.fromMin)
        for (have in listOf("1.0.1", "2.0.0", "2.6.5", "2.7.0")) {
            assertEquals(have, listOf(published, newest), UpdatePlan.steps(have, real))
            val offer = updateOffer(OneFileInstall(InstallMode.FINAL, have), true, real, 9000)
            assertEquals(have, UpdateOffer.InPlace(published, UpdateStep(of = 2, last = newest, have = have)), offer)
        }
        assertEquals(UpdateOffer.InPlace(newest), updateOffer(OneFileInstall(InstallMode.FINAL, "2.7.1"), true, real, 9000))
        assertEquals(UpdateOffer.None, updateOffer(OneFileInstall(InstallMode.FINAL, "3.0.0"), true, real, 9000))
        // A trial has about 1252 KB free (enigy/ocbm's trial_kb): neither fits, so it finishes its install first, by the offered package's own figure.
        assertEquals(
            UpdateOffer.FinishFirst(published, "It needs about 3349 KB of flash, and this adapter has 1252 KB free.", UpdateStep(2, newest, "2.6.5")),
            updateOffer(trial("2.6.5"), true, real, freeKb = 1252),
        )
        assertEquals(
            UpdateOffer.FinishFirst(newest, "It needs about 2002 KB of flash, and this adapter has 1252 KB free."),
            updateOffer(trial("2.7.1"), true, real, freeKb = 1252),
        )
    }

    @Test
    fun `an adapter older than the newest's FROM_MIN is offered the step before it, as step 1 of 2`() {
        val offer = updateOffer(OneFileInstall(InstallMode.FINAL, "2.6.5"), true, pins, freeKb = 9000)
        assertEquals(UpdateOffer.InPlace(published, UpdateStep(of = 2, last = next, have = "2.6.5")), offer)
        assertEquals(listOf(published, next), UpdatePlan.steps("2.6.5", pins))
        assertEquals("the order pins are listed in doesn't matter", offer, updateOffer(OneFileInstall(InstallMode.FINAL, "2.6.5"), true, pins.reversed(), 9000))
    }

    @Test
    fun `an adapter on the step's version, or past it, is offered the newest in one step, and nothing past the newest`() {
        assertEquals(UpdateOffer.InPlace(next), updateOffer(OneFileInstall(InstallMode.FINAL, "2.7.1"), true, pins, 9000))
        assertEquals(UpdateOffer.InPlace(next), updateOffer(OneFileInstall(InstallMode.FINAL, "2.7.2"), true, pins, 9000))
        assertEquals(UpdateOffer.None, updateOffer(OneFileInstall(InstallMode.FINAL, "2.8.0"), true, pins, 9000))
    }

    @Test
    fun `the room checked is the offered package's own figure, not the newest's`() {
        // Step 1 (2.7.1, about 3349 KB) doesn't fit 3000 KB, though the newest (about 1200 KB) would.
        assertEquals(
            UpdateOffer.CannotTake(published, "It needs about 3349 KB of flash, and this adapter has 3000 KB free.", UpdateStep(2, next, "2.6.5")),
            updateOffer(OneFileInstall(InstallMode.FINAL, "2.6.5"), true, pins, freeKb = 3000),
        )
        assertEquals(
            UpdateOffer.FinishFirst(published, "It needs about 3349 KB of flash, and this adapter has 3000 KB free.", UpdateStep(2, next, "2.6.5")),
            updateOffer(OneFileInstall(InstallMode.TRIAL, "2.6.5"), true, pins, freeKb = 3000),
        )
        // On 2.7.1 the newest is offered, and 3000 KB is room enough for it.
        assertEquals(UpdateOffer.InPlace(next), updateOffer(OneFileInstall(InstallMode.FINAL, "2.7.1"), true, pins, freeKb = 3000))
        val big = next.copy(needKb = 5000)
        assertEquals(
            "and the newest's own figure once it is the one offered",
            UpdateOffer.CannotTake(big, "It needs about 5000 KB of flash, and this adapter has 3000 KB free."),
            updateOffer(OneFileInstall(InstallMode.FINAL, "2.7.1"), true, listOf(big, published), freeKb = 3000),
        )
        assertEquals(
            "a step that fits is offered though the newest wouldn't",
            UpdateOffer.InPlace(published, UpdateStep(2, big, "2.6.5")),
            updateOffer(OneFileInstall(InstallMode.FINAL, "2.6.5"), true, listOf(big, published), freeKb = 4000),
        )
    }

    @Test
    fun `an adapter older than every FROM_MIN can't take any, told the oldest it can be, and a confirmed one waits as before`() {
        val reason = "It updates OCBM 1.0.1 or newer, and this adapter runs 1.0.0."
        assertEquals(UpdateOffer.CannotTake(published, reason), updateOffer(OneFileInstall(InstallMode.FINAL, "1.0.0"), true, pins, 9000))
        assertEquals(UpdateOffer.AfterThisDrive(published), updateOffer(OneFileInstall(InstallMode.CONFIRMED, "1.0.0"), true, pins, 9000))
        assertEquals(
            UpdateOffer.AfterThisDrive(published, UpdateStep(2, next, "2.6.5")),
            updateOffer(OneFileInstall(InstallMode.CONFIRMED, "2.6.5"), true, pins, 9000),
        )
    }

    // A first step taken, as the session keeps it ([FirstStep]): for the install it went to (a made-up serial and install
    // id, kept as their hashes), 2.7.1, then 2.8.0.

    private fun finalOn(
        version: String,
        serial: String = "ABC",
        installId: String? = "0123456789abcdef",
    ) = OneFileInstall(InstallMode.FINAL, version, serial = serial, installId = installId)

    private val taken = FirstStep(requireNotNull(finalOn("2.7.1").unit), step1 = "2.7.1", step2 = "2.8.0", sinceMs = 0L)

    @Test
    fun `after its first step, the install on the step's version is offered the newest as step 2 of 2, still its own update`() {
        // The owner, 1 Dec: "Step 2 of 2", so the driver knows it is the second half of the same update.
        val second = UpdateStep(of = 2, last = next, have = "2.7.1", at = 2)
        assertEquals(UpdateOffer.InPlace(next, second), updateOffer(finalOn("2.7.1"), true, pins, 9000, firstStep = taken))
        assertEquals("Step 2 of 2: this adapter now runs OCBM 2.7.1, so it can take OCBM 2.8.0.", second.line(next))
        assertEquals(second, UpdatePlan.secondStep(taken, finalOn("2.7.1"), pins.reversed()))
        // The room checked is its own figure (about 1200 KB), and a confirmed install waits for the drive's end, as before.
        assertEquals(
            UpdateOffer.CannotTake(next, "It needs about 1200 KB of flash, and this adapter has 1000 KB free.", second),
            updateOffer(finalOn("2.7.1"), true, pins, freeKb = 1000, firstStep = taken),
        )
        val confirmed = finalOn("2.7.1").copy(mode = InstallMode.CONFIRMED)
        assertEquals(UpdateOffer.AfterThisDrive(next, second), updateOffer(confirmed, true, pins, 9000, firstStep = taken))
    }

    @Test
    fun `no step 2 but for the install the first step went to, on its version, offered the version kept as the second's`() {
        val plain = UpdateOffer.InPlace(next)
        assertEquals("no first step kept", plain, updateOffer(finalOn("2.7.1"), true, pins, 9000))
        assertEquals("another adapter", plain, updateOffer(finalOn("2.7.1", serial = "XYZ"), true, pins, 9000, firstStep = taken))
        assertEquals("a fresh install", plain, updateOffer(finalOn("2.7.1", installId = "fedcba9876543210"), true, pins, 9000, firstStep = taken))
        assertEquals("its install id not read", plain, updateOffer(finalOn("2.7.1", installId = null), true, pins, 9000, firstStep = taken))
        assertEquals("no identifier", plain, updateOffer(OneFileInstall(InstallMode.FINAL, "2.7.1"), true, pins, 9000, firstStep = taken))
        assertEquals("a version no step installs", plain, updateOffer(finalOn("2.7.2"), true, pins, 9000, firstStep = taken))
        assertEquals("another second step", plain, updateOffer(finalOn("2.7.1"), true, pins, 9000, firstStep = taken.copy(step2 = "2.9.0")))
        assertEquals("nothing past the newest", UpdateOffer.None, updateOffer(finalOn("2.8.0"), true, pins, 9000, firstStep = taken))
        assertEquals(
            "the first step not taken yet: step 1 of 2 again",
            UpdateOffer.InPlace(published, UpdateStep(2, next, "2.6.5")),
            updateOffer(finalOn("2.6.5"), true, pins, 9000, firstStep = taken),
        )
    }

    @Test
    fun `this release's pins say step 1 of 2 from 1_0_1 to 2_7_0, step 2 of 2 on 2_7_1 only after its own first step, and no other, whatever first step is kept`() {
        val real = AdapterUpdates.PINS.map { it.pkg }
        val newest = pinned("3.0.0")
        val ours = taken.copy(step2 = "3.0.0") // the first step a confirm of step 1 keeps with these pins: 2.7.1, then 3.0.0

        fun stepOn(
            have: String,
            firstStep: FirstStep?,
        ): UpdateStep? =
            when (have) {
                "1.0.0", "3.0.0" -> null // older than every FROM_MIN, or on the newest
                "2.7.1" -> UpdateStep(of = 2, last = newest, have = have, at = 2).takeIf { firstStep == ours }
                else -> UpdateStep(of = 2, last = newest, have = have)
            }
        val adapters = listOf("1.0.0", "1.0.1", "2.0.0", "2.6.5", "2.7.0", "2.7.1", "3.0.0").flatMap { v -> InstallMode.entries.map { finalOn(v).copy(mode = it) } }
        val kept = listOf(null, ours, taken, taken.copy(step1 = "2.6.5", step2 = "2.7.1"), taken.copy(step1 = "1.0.1", step2 = "2.7.1"))
        for (install in adapters) {
            for (free in listOf(null, 1000, 9000)) {
                for (firstStep in kept) {
                    val offer = updateOffer(install, true, real, free, firstStep = firstStep)
                    val what = "${install.version}, ${install.mode.wire}, $free KB free, ${firstStep?.step1} then ${firstStep?.step2}: $offer"
                    assertEquals(what, stepOn(requireNotNull(install.version), firstStep), offer.step)
                }
            }
        }
    }

    // ---- the adapter's result lines (enigy/ocbm f8f18c8: ocbm_update.sh and ocbm_dispatch.sh) ---------

    @Test
    fun `a commit names the version it moved to`() {
        val r = UpdateResult.parse("committed 1.1.0 ocbm new (from 1.0.0 ocbm old)")
        assertEquals(UpdateResult(UpdateState.COMMITTED, "1.1.0", "", null), r)
        assertEquals("1.0.1", UpdateResult.parse("committed 1.0.1 ocbm bump (from 1.0.0 ocbm old): no files changed")?.version)
    }

    @Test
    fun `a roll-back gives its reason and the version kept, parentheses in the reason and all`() {
        val r = UpdateResult.parse("rolled_back 1.1.0 ocbm new: its start-up self-test failed (selftest: FAIL ocbmd) (kept 1.0.0 ocbm old)")
        assertEquals(UpdateState.ROLLED_BACK, r?.state)
        assertEquals("1.1.0", r?.version)
        assertEquals("its start-up self-test failed (selftest: FAIL ocbmd)", r?.reason)
        assertEquals("1.0.0", r?.kept)
        val hang = UpdateResult.parse("rolled_back 1.1.0 ocbm new: OCBM 1.1.0 started 2 times in a row without passing its start-up self-test (kept 1.0.0 ocbm old)")
        assertEquals("OCBM 1.1.0 started 2 times in a row without passing its start-up self-test", hang?.reason)
    }

    @Test
    fun `a refusal gives the adapter's reason, also when the package had no version`() {
        val why =
            "Not enough flash: 300 KB free, and the update needs about 9 KB plus 384 KB spare. The files it replaces stay until it " +
                "passes its self-test, so it can always be undone."
        val room = UpdateResult.parse("refused 1.1.0 ocbm new: $why")
        assertEquals(UpdateState.REFUSED, room?.state)
        assertEquals("1.1.0", room?.version)
        assertEquals(why, room?.reason)
        val damaged = UpdateResult.parse("refused ?: The update package could not be unpacked: it is damaged.")
        assertNull(damaged?.version)
        assertEquals("The update package could not be unpacked: it is damaged.", damaged?.reason)
    }

    @Test
    fun `an empty or unknown line is no result`() {
        assertNull(UpdateResult.parse(""))
        assertNull(UpdateResult.parse("garbage here"))
        assertEquals(UpdateState.NONE, UpdateState.of("none"))
        assertEquals(UpdateState.NONE, UpdateState.of(null))
        assertEquals(UpdateState.TRIAL, UpdateState.of("trial"))
    }
}
