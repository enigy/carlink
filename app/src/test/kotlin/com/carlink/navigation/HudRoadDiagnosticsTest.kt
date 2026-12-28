package com.carlink.navigation

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HudRoadDiagnosticsTest {
    private val context = HudRoadContext()
    private val step = Iap2ManeuverData(4, 3, "Merge onto 575\u00a0South", "", 0, "", 0, 0, 0, emptyList(), null)
    private val choice = HudRoad.decide(step.instructionText, HudRoad.Hints())

    @Test
    fun missingNullAndEmptyAreDifferentAndValuesStayPrivate() {
        context.guidance(JSONObject(), 4)
        val data = JSONObject().put("roadClass", "private value").put("otherPrivateName", "address")

        fun sample(): String {
            context.record(step, null, data)
            return requireNotNull(context.diagnostics.sample(step, emptyMap(), choice, false))
        }

        val report = sample()
        assertTrue(report.contains("afterField=missing priorStep=pending classFields=roadClass regionKnown=false"))
        assertFalse(report.contains("575") || report.contains("private", true) || report.contains("address"))
        assertNull(context.diagnostics.sample(step, emptyMap(), choice, false))
        data.put("afterManeuverRoadName", JSONObject.NULL)
        assertTrue(sample().contains("afterField=null"))
        data.put("afterManeuverRoadName", " ")
        assertTrue(sample().contains("afterField=empty"))
    }

    @Test
    fun excludedExitAndLateResolutionAreReportedOnce() {
        val exit = step.copy(index = 3, cpManeuverType = 8)
        context.record(exit, null, JSONObject())
        context.record(step, null, JSONObject())
        context.guidance(JSONObject(), 4)
        val report = context.diagnostics.sample(step, mapOf(3 to exit), choice, false)!!
        assertTrue(report.contains("priorStep=excluded_exit"))
        val signed = HudRoad.decide(step.instructionText, HudRoad.Hints(prior = "I-575 S"))
        assertTrue(context.diagnostics.sample(step, emptyMap(), signed, false)!!.endsWith("resolved=true"))
        assertNull(context.diagnostics.sample(step, emptyMap(), signed, false))
        context.diagnostics.sample(step, emptyMap(), choice, false)
        context.guidance(JSONObject(), 5)
        assertFalse(context.diagnostics.sample(step.copy(index = 5), emptyMap(), signed, false)!!.contains("resolved"))
    }

    @Test
    fun sameIndexRerouteClearsOldEvidence() {
        context.guidance(JSONObject().put("maneuverTotalCount", 9), 4)
        context.record(step, null, JSONObject().put("afterManeuverRoadName", JSONObject.NULL))
        context.guidance(JSONObject(), 4)
        context.diagnostics.sample(step, emptyMap(), choice, false)
        assertTrue(context.guidance(JSONObject().put("maneuverTotalCount", 8), 4))
        assertTrue(context.diagnostics.sample(step, emptyMap(), choice, false)!!.contains("afterField=pending"))
        context.clear()
        assertTrue(context.diagnostics.sample(step, emptyMap(), choice, false)!!.contains("update=false"))
    }

    @Test
    fun repeatedAdjacentInstructionIsOnlyDiagnosticEvidence() {
        val turn = step.copy(cpManeuverType = 2, instructionText = "92\u00a0South")
        val next = turn.copy(index = 5, instructionText = "92 South", postManeuverRoadName = "SR-92 S")
        assertEquals("match_SR", HudRoad.repeatEvidence(turn, next))
        assertEquals("opposite", HudRoad.repeatEvidence(turn, next.copy(postManeuverRoadName = "SR-92 N")))
        assertEquals("direction_missing", HudRoad.repeatEvidence(turn, next.copy(postManeuverRoadName = "SR-92")))
        assertEquals("different", HudRoad.repeatEvidence(turn, next.copy(postManeuverRoadName = "GA-400 S")))
        assertEquals("unknown", HudRoad.repeatEvidence(turn, next.copy(index = 6)))
        assertEquals("different_type", HudRoad.repeatEvidence(turn, next.copy(cpManeuverType = 1)))
        assertEquals("different_cue", HudRoad.repeatEvidence(turn, next.copy(instructionText = "92 North")))
        assertEquals("exit", HudRoad.repeatEvidence(turn, next.copy(exitInfo = "7")))
        context.record(turn, null, JSONObject())
        context.guidance(JSONObject(), turn.index)
        val route = mapOf(4 to turn, 5 to next)
        val unsigned = HudRoad.decide(turn.instructionText, HudRoad.Hints())
        assertTrue(context.diagnostics.sample(turn, route, unsigned, false)!!.endsWith("nextRepeat=unknown"))
        context.record(next, null, JSONObject().put("afterManeuverRoadName", "SR-92 S"))
        assertTrue(context.diagnostics.sample(turn, route, unsigned, false)!!.endsWith("nextRepeat=match_SR"))
        assertEquals("Hwy 92 South", context.artwork(turn, route))
    }

    @Test
    fun eligibilityAndConflictsAreExplainableWithoutChangingArtwork() {
        fun reason(hints: HudRoad.Hints) = HudRoad.decide(step.instructionText, hints).ambiguity?.substringAfter("reason=")
        assertEquals("merge_excludes_current", reason(HudRoad.Hints(current = "I-575 South")))
        assertEquals("prior_number", reason(HudRoad.Hints(prior = "I-75 S")))
        assertEquals("prior_direction_missing", reason(HudRoad.Hints(prior = "I-575")))
        assertEquals("prior_direction_conflict", reason(HudRoad.Hints(prior = "I-575 N")))
        assertEquals("after_conflict", reason(HudRoad.Hints(after = "I-575 N")))
        assertEquals("no_signed_evidence", reason(HudRoad.Hints()))
        assertEquals("Merge onto Hwy 575 South", choice.artwork)
        assertNull(reason(HudRoad.Hints(prior = "I-575 S")))
        assertEquals("context=turn reason=turn_requires_after", HudRoad.decide("92 South", HudRoad.Hints(prior = "GA-92 S")).ambiguity)
        assertEquals("context=turn reason=after_unclassified", HudRoad.decide("92 South", HudRoad.Hints(after = "A private street")).ambiguity)
    }
}
