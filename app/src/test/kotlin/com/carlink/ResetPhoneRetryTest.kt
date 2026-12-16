package com.carlink

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResetPhoneRetryTest {
    private val retry = ResetPhoneRetry()
    private val bonds = setOf("phone")

    @Test fun settingsRestartOnlyCarriesThePhoneToItsFirstStart() {
        retry.armFirstStart("phone")
        val previous = checkNotNull(retry.firstStart())
        assertTrue(retry.firstStart() == null)
        assertTrue(retry.take(previous.ticket, previous.mac, bonds, true, true))
        retry.armFirstStart("phone")
        retry.cancel()
        assertFalse(retry.take(checkNotNull(retry.firstStart()).ticket, "phone", bonds, true, true))
    }

    @Test fun reconnectOutcomesAreReportedOnceAndDoNotCarryAcrossResets() {
        val report = ReconnectReport()
        report.begin("settings", 10)
        report.retry()
        val first = checkNotNull(report.finish(35010, "streaming"))
        assertTrue("elapsedMs=35000 retryRequested=true" in first)
        assertTrue(report.finish(35011, "streaming") == null)
        report.begin("reset", 40000)
        assertTrue("retryRequested=false" in checkNotNull(report.finish(40100, "released")))
    }

    @Test fun idleResetRetriesOnlyOnce() {
        val ticket = retry.begin()
        assertTrue(retry.take(ticket, "phone", bonds, true, true))
        assertFalse(retry.take(ticket, "phone", bonds, true, true))
    }

    @Test fun progressAndNewResetsInvalidateOldTimers() {
        val first = retry.begin()
        val second = retry.begin()
        assertFalse(retry.take(first, "phone", bonds, true, true))
        retry.cancel()
        assertFalse(retry.take(second, "phone", bonds, true, true))
    }

    @Test fun neverChooseBetweenPhonesOrRetryDuringPairingOrProjection() {
        for (list in listOf(emptySet(), setOf("other"), bonds + "other")) {
            assertFalse(retry.take(retry.begin(), "phone", list, true, true))
        }
        assertFalse(retry.take(retry.begin(), "phone", bonds, false, true))
        assertFalse(retry.take(retry.begin(), "phone", bonds, true, false))
    }
}
