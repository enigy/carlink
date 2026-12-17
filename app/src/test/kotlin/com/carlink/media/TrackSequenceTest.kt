package com.carlink.media

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class TrackSequenceTest {
    private val sequence = TrackSequence()

    private fun push(
        delta: JSONObject,
        time: Long,
    ) = sequence.accept(delta, "Old", 200000, time)

    @Test fun replaySixSplitUpdatesFromTruck() {
        for ((early, title) in listOf(658 to 1242, 672 to 1243, 639 to 1191, 645 to 1192, 673 to 1220, 731 to 1267)) {
            sequence.skip(0)
            val start = early.toLong()
            assertNull(push(JSONObject().put("album", "New album"), start))
            assertNull(push(JSONObject().put("durationMs", 180000).put("playbackStatus", 1), start + 7))
            assertNull(push(JSONObject().put("artworkId", 23), start + 40))
            val result = requireNotNull(push(JSONObject().put("title", "New"), title.toLong()))
            assertEquals("New", result.getString("title"))
            assertEquals("New album", result.getString("album"))
            assertEquals(23, result.getInt("artworkId"))
            assertEquals(180000, result.getInt("durationMs"))
            assertFalse(result.has("playbackStatus"))
            assertNull(sequence.flush())
        }
    }

    @Test fun deadlineNeverSlidesAndFreshSkipsDiscardPendingFields() {
        sequence.skip(0)
        assertNull(push(JSONObject().put("album", "Discard"), 10))
        sequence.skip(25)
        assertNull(push(JSONObject().put("artist", "New artist"), 50))
        assertNull(push(JSONObject().put("elapsedMs", 300), 1049))
        assertNull(push(JSONObject().put("elapsedMs", 301), 1050))
        val result = requireNotNull(push(JSONObject().put("title", "Next"), 1180))
        assertFalse(result.has("album"))
        assertEquals("New artist", result.getString("artist"))
        assertNull(sequence.flush())
    }

    @Test fun replayFourSecondSkipsWithTitleAfterDeadline() {
        for (lag in listOf(181, 180, 148, 131)) {
            sequence.skip(0)
            assertNull(push(JSONObject().put("elapsedMs", 0), 25))
            assertNull(push(JSONObject().put("durationMs", 180000).put("album", "Next album"), 650))
            assertNull(sequence.flush())
            assertNull(push(JSONObject().put("title", "Old"), 1030))
            val next = requireNotNull(push(JSONObject().put("title", "Next"), 1025L + lag))
            assertEquals("Next", next.getString("title"))
            assertEquals("Next album", next.getString("album"))
            assertEquals(180000, next.getInt("durationMs"))
            assertNull(sequence.flush())
        }
    }

    @Test fun failedSkipExpiresWithoutLeakingDeltasAndNaturalTimeoutStillWorks() {
        sequence.skip(0)
        assertNull(push(JSONObject().put("album", "Discard"), 20))
        assertNull(sequence.flush())
        val tick = requireNotNull(push(JSONObject().put("elapsedMs", 5000), 3020))
        assertFalse(tick.has("album"))
        assertNull(push(JSONObject().put("durationMs", 170000).put("elapsedMs", 0), 4000))
        assertEquals(170000, sequence.flush()?.getInt("durationMs"))
    }

    @Test fun elapsedResetAfterSkipWaitsForTitleButOrdinaryProgressDoesNot() {
        sequence.skip(0)
        assertEquals(40000, push(JSONObject().put("elapsedMs", 40000), 10)?.getInt("elapsedMs"))
        assertNull(push(JSONObject().put("elapsedMs", 0), 700))
        val result = requireNotNull(push(JSONObject().put("title", "Next"), 1250))
        assertEquals(0, result.getInt("elapsedMs"))
        assertEquals("Next", result.getString("title"))
    }

    @Test fun completeTitlesAndOrdinaryUpdatesPassImmediately() {
        sequence.skip(0)
        assertEquals("New", push(JSONObject().put("title", "New"), 100)?.getString("title"))
        assertEquals("Album", push(JSONObject().put("album", "Album"), 101)?.getString("album"))
        assertNull(push(JSONObject().put("durationMs", 100000).put("elapsedMs", 500), 120))
        sequence.reset()
        assertNull(sequence.flush())
    }
}
