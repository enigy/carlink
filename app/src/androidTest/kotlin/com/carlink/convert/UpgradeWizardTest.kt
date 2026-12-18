package com.carlink.convert

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.carlink.ocbm.AdapterUpdates
import com.carlink.ocbm.InstallMode
import com.carlink.ocbm.OneFileInstall
import com.carlink.ocbm.UpdateOffer
import com.carlink.ocbm.updateOffer
import com.carlink.ui.components.OverlayPanel
import com.carlink.ui.components.conversionPanel
import com.carlink.ui.settings.installGuide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

@RunWith(AndroidJUnit4::class)
internal class UpgradeWizardTest : ConversionHarness(InstallerImageStore(context, bench = false)) {
    @get:Rule val compose = createComposeRule()

    @Test
    fun directThenVerifiedFallback() {
        // Seed both release files in the debug app cache before running this offline test.
        val direct = requireNotNull(InstallerImage.PINNED)
        val small = InstallerImage.FALLBACK
        for (pin in listOf(direct, small)) {
            assumeTrue(File(context.cacheDir, "ocbm/" + pin.sha256 + ".img").isFile)
        }
        val stick = toInstalling()
        val fs = fat32(stick)
        assertEquals(direct.sha256, InstallerImage.sha256Hex(read(fs, StickFiles.IMAGE)))
        requireNotNull(fs.rootDirectory.search(StickFiles.IMAGE)).name = StickFiles.IMAGE + ".refused"
        put(fs, StickFiles.RESULT, flashRefusal.toByteArray())
        put(fs, "OCBM_BACKUP", byteArrayOf(42))
        plugStick(stick, AGAIN)
        val ready = awaitPhase<ConversionPhase.StickReady>(15000)
        assertEquals(68, ready.shortKb)
        assertFalse(ready.retry)
        conversion.writeStick()
        assertEquals(ready, conversion.phase.value)
        val panel = requireNotNull(conversionPanel(ready, conversion) {})
        compose.setContent { OverlayPanel(panel) }
        compose.onNodeWithText("68 KB", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Install 2.7.1").assertIsDisplayed().performClick()
        awaitPhase<ConversionPhase.ReplugAdapter>(20000)
        val after = fat32(stick)
        assertEquals(small.sha256, InstallerImage.sha256Hex(read(after, StickFiles.IMAGE)))
        assertEquals(42, read(after, "OCBM_BACKUP").single().toInt())
        assertFalse(StickFiles.RETRY in names(after))
    }

    @Test
    fun trialToFinalThenUpgrade() {
        val trial = OneFileInstall(InstallMode.TRIAL, "2.7.1")
        val pkgs = AdapterUpdates.PINS.map { it.pkg }
        val offer = updateOffer(trial, true, pkgs, 1000)
        assertTrue(offer is UpdateOffer.FinishFirst)
        assertTrue(installGuide(trial, offer).first.contains("Make room"))
        assertTrue(installGuide(trial.copy(mode = InstallMode.CONFIRMED), UpdateOffer.None).first.contains("Waiting"))
        val final = trial.copy(mode = InstallMode.FINAL)
        assertEquals("3.0.0", (updateOffer(final, true, pkgs, 6000) as UpdateOffer.InPlace).pkg.version)
        assertTrue(updateOffer(final, true, pkgs, 100) is UpdateOffer.CannotTake)
        assertEquals("2.7.1", (updateOffer(final.copy(version = "2.7.0"), true, pkgs, 6000) as UpdateOffer.InPlace).pkg.version)
        val current = trial.copy(version = "3.0.0")
        assertEquals("OCBM setup complete", installGuide(current, updateOffer(current, true, pkgs, 6000)).first)
    }

    @Test
    fun refusalGuardrails() {
        for (wrong in listOf("STOPPED", "BACK TO STOCK", "INSTALLED")) {
            assertEquals(null, FlashFallback.shortage(StickReport.parse(flashRefusal.replace("REFUSED", wrong))))
        }
        assertEquals(null, FlashFallback.shortage(StickReport.parse(flashRefusal.replace("3.0.0", "2.7.1"))))
        assertEquals(null, FlashFallback.shortage(StickReport.parse(Reports.wrongFirmware)))
    }
}
