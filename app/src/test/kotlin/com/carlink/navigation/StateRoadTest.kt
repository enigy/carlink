package com.carlink.navigation

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StateRoadTest {
    private fun resolve(
        cue: String,
        state: String?,
    ) = StateRoad.localize(HudRoad.decide(cue, HudRoad.Hints()), cue, state).artwork

    @Test fun localAndExplicit() {
        for ((name, code) in StateRoad.names) {
            assertEquals("Take $code 92", resolve("Take SR‑92", code))
            assertEquals("$code 92", resolve("$name State Route 92", "GA"))
            assertEquals("$code 92", resolve("$code SR-92", null))
            assertEquals("$code 92", HudRoad.resolve("92", "$code-92"))
        }
        assertEquals("Exit 7 to GA 92 North", resolve("Exit 7 to SR-92 North", "GA"))
        assertNull(resolve("SR-92", null))
        assertNull(resolve("SR-92", "ZZ"))
        assertNull(resolve("SR-92A", "GA"))
        assertNull(resolve("I-575 South", "GA"))
        assertNull(resolve("US 92", "GA"))
        assertNull(resolve("FL-92", "GA"))
        assertNull(resolve("in 500 feet", "IN"))
    }

    @Test fun transitionsOnlyEmitChangesAndRedactDetails() {
        val tracker = HudTransitions()
        val obj = JSONObject()
        val first = HudTransitions.Step(3, "Private Road")
        val second = HudTransitions.Step(5, null)

        fun observe(
            i: Int,
            step: HudTransitions.Step,
        ) = tracker.observe(obj, i, step, "none", "moving")
        assertTrue(observe(0, first)!!.contains("event=start"))
        assertNull(observe(0, first))
        obj.put("currentRoadName", "Private Road").put("roadClass", "secret").put("privateKey", "hidden")
        val advance = requireNotNull(observe(1, second))
        assertTrue(advance.contains("event=advance"))
        assertTrue(advance.contains("priorMatch=same"))
        assertTrue(advance.contains("after=absent"))
        assertTrue(advance.contains("guidanceClass=roadClass"))
        assertFalse(Regex("Private|secret|hidden", RegexOption.IGNORE_CASE).containsMatchIn(advance))
        assertNull(observe(1, second))
        obj.put("currentRoadName", "")
        assertTrue(observe(1, second)!!.contains("current=empty"))
        obj.remove("currentRoadName")
        assertTrue(observe(1, second)!!.contains("current=absent"))
        assertTrue(observe(4, first)!!.contains("event=jump"))
    }
}
