package com.carlink.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.carlink.ocbm.UpdateOffer
import com.carlink.ocbm.UpdatePackage
import com.carlink.ocbm.UpdateStep
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The update's question: a step of more than one says where it stands before the notes (the owner, 1 Dec). On the truck's panel. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1920dp-h768dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UpdateDialogTest {
    @get:Rule
    val compose = createComposeRule()

    /** A made-up next release, which updates from 2.7.1 only. */
    private val next = UpdatePackage("2.8.0", "2.7.1", 1200, notes = "Its notes.")
    private var updates = 0

    private fun show(offer: UpdateOffer.InPlace) {
        compose.setContent { MaterialTheme { UpdateDialog(offer, have = "2.7.1", onUpdate = { updates++ }, onDismiss = {}) } }
    }

    @Test
    fun `the second of two steps asks with its line first, and goes only on Update`() {
        show(UpdateOffer.InPlace(next, UpdateStep(of = 2, last = next, have = "2.7.1", at = 2)))
        compose.onNodeWithText("Update the adapter to OCBM 2.8.0?").assertIsDisplayed()
        compose
            .onNodeWithText("Step 2 of 2: this adapter now runs OCBM 2.7.1, so it can take OCBM 2.8.0.\n\nIts notes.\n\nCarPlay goes away", substring = true)
            .assertIsDisplayed()
        assertEquals(0, updates)
        compose.onNodeWithText("Update").performClick()
        assertEquals(1, updates)
    }

    @Test
    fun `an update in one step asks without a step's line`() {
        show(UpdateOffer.InPlace(next))
        compose.onNodeWithText("Its notes.\n\nCarPlay goes away", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Step", substring = true).assertDoesNotExist()
    }
}
