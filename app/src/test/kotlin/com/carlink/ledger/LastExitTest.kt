package com.carlink.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Why the process before an app start ended, as the ledger keeps it: a reason code, and the system's words only when plain. */
class LastExitTest {
    @Test
    fun `each reason Android defines has its code, and one it adds later still reads`() {
        assertEquals("unknown", LastExit.reasonCode(0))
        assertEquals("low_memory", LastExit.reasonCode(3))
        assertEquals("crash", LastExit.reasonCode(4))
        assertEquals("anr", LastExit.reasonCode(6))
        assertEquals("user_requested", LastExit.reasonCode(10))
        assertEquals("package_updated", LastExit.reasonCode(16))
        assertEquals("reason_42", LastExit.reasonCode(42))
        assertTrue((0..16).all { LastExit.isReason(LastExit.reasonCode(it)) })
        assertTrue(LastExit.isReason(LastExit.reasonCode(42)))
        assertFalse(LastExit.isReason("Test iPhone"))
    }

    @Test
    fun `the system's own short words are kept on one line`() {
        assertEquals("remove task", LastExit.cleanDescription("remove task"))
        assertEquals("stop com.example.app due to from pid 1234", LastExit.cleanDescription("  stop com.example.app\n due to from pid 1234 "))
        assertNull(LastExit.cleanDescription(null))
        assertNull(LastExit.cleanDescription("   "))
    }

    @Test
    fun `words that could carry a name, an address or a number are left out`() {
        for (bad in listOf(
            "Test iPhone",
            "test@example.com",
            "02:00:00:00:0a:0b",
            "02000000a0b1 left",
            "call 5550100123",
            "x".repeat(LastExit.MAX_DESCRIPTION + 1),
            "\"quoted\"",
        )) {
            assertNull(bad, LastExit.cleanDescription(bad))
        }
    }
}
