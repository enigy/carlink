package com.carlink.ui.components

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Settings' polls run only while Settings shows (the review of 2 Dec): the page stays composed while closed, and in two panes
 * Adapter Config with it, so its MGMT_INFO poll (every 3 s) and its read of the head unit's Wi-Fi names (every 5 s) ran on
 * for the rest of the process, in every later session.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class WhileSettingsShowsTest {
    @get:Rule
    val compose = createComposeRule()

    private var visible by mutableStateOf(true)
    private var on by mutableStateOf(true)
    private var polls = 0

    private fun show() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalSettingsVisible provides visible) { WhileSettingsShows(on, EVERY_MS) { polls++ } }
        }
        compose.mainClock.advanceTimeByFrame()
    }

    /** [change] Settings' state, then the frame that recomposes for it: Settings opening or closing, a session coming or going. */
    private fun then(change: () -> Unit) {
        compose.runOnIdle {
            change()
            Snapshot.sendApplyNotifications()
        }
        compose.mainClock.advanceTimeByFrame()
    }

    @Test
    fun `open, it polls at once and every period, and closed it stops though the pane stays composed`() {
        show()
        assertEquals("at once", 1, polls)
        compose.mainClock.advanceTimeBy(EVERY_MS)
        assertEquals(2, polls)
        then { visible = false }
        compose.mainClock.advanceTimeBy(EVERY_MS * 20)
        assertEquals("nothing while Settings is closed, however long", 2, polls)
        then { visible = true }
        assertEquals("open again: at once", 3, polls)
        compose.mainClock.advanceTimeBy(EVERY_MS)
        assertEquals(4, polls)
    }

    @Test
    fun `a pane composed under a closed Settings never polls`() {
        visible = false
        show()
        compose.mainClock.advanceTimeBy(EVERY_MS * 20)
        assertEquals(0, polls)
    }

    @Test
    fun `open, it waits for its own condition too, a session by the manager's word`() {
        on = false
        show()
        compose.mainClock.advanceTimeBy(EVERY_MS * 5)
        assertEquals(0, polls)
        then { on = true }
        assertEquals(1, polls)
        then { on = false }
        compose.mainClock.advanceTimeBy(EVERY_MS * 5)
        assertEquals(1, polls)
    }

    private companion object {
        /** Adapter Config's MGMT_INFO poll. */
        const val EVERY_MS = 3_000L
    }
}
