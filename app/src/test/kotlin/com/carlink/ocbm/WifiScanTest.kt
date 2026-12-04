package com.carlink.ocbm

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MGMT_WIFI_SCAN's bytes ([WifiScan]) against the contract: enigy/ocbm fa3ac75, docs/carplay/01_OCBM_PROTOCOL.md,
 * "MGMT_WIFI_SCAN (0x0F)", whose example vector (the test vector of ocbmd's scan.rs) is pinned here byte for byte, with
 * fed3d56's addition to it (status 5 BUSY_AP, kind 0x02 FORCE, no capability bit of its own: LAST's BUSY_AP with no list
 * and the FORCE request); then the malformed and the missing, each turned away whole.
 */
class WifiScanTest {
    /** Bytes from hex pairs, as the protocol doc writes them: spaces and line breaks between. */
    private fun hex(s: String): ByteArray {
        val pairs = s.split(' ', '\n').filter { it.isNotEmpty() }
        return ByteArray(pairs.size) { pairs[it].toInt(16).toByte() }
    }

    @Test
    fun `the request is the verb and its kind, two bytes, on a box with the bit, named in the log`() {
        assertEquals(0x0F.toByte(), Ocbm.MGMT_WIFI_SCAN)
        assertEquals(0x1000, Ocbm.CAP_WIFI_SCAN)
        assertArrayEquals(byteArrayOf(0x00), WifiScan.request(WifiScan.KIND_LAST))
        assertArrayEquals(byteArrayOf(0x01), WifiScan.request(WifiScan.KIND_FRESH))
        assertArrayEquals(byteArrayOf(0x02), WifiScan.request(WifiScan.KIND_FORCE))
        assertArrayEquals("as OcbmClient.mgmtAnswer sends it", hex("0f 01"), byteArrayOf(Ocbm.MGMT_WIFI_SCAN) + WifiScan.request(WifiScan.KIND_FRESH))
        assertArrayEquals("the forced scan, as sent", hex("0f 02"), byteArrayOf(Ocbm.MGMT_WIFI_SCAN) + WifiScan.request(WifiScan.KIND_FORCE))
        assertEquals(listOf("LAST", "FRESH", "FORCE", "0x03"), (0..3).map { WifiScan.kindName(it.toByte()) })
        // The protocol's caps for a wifi-link box from 30 Nov: 0x00001fd1. FORCE adds no bit.
        assertEquals("CONSOLE|FILE|PHONE_POLICY|PAIR_WINDOW|INSTALL|UPDATE|PHONE_SWITCH|WIFI_LINK|WIFI_SCAN", Ocbm.capsString(0x00001fd1))
    }

    @Test
    fun `BUSY_AP - the scan refused because CarPlay's access point holds the radio and no link is stored, with no list`() {
        val a = WifiScan.answer(hex(BUSY_AP))!!
        assertEquals(5, WifiScan.STATUS_BUSY_AP)
        assertEquals(WifiScan.STATUS_BUSY_AP, a.status)
        assertNull("0xFFFF: no list", a.ageSeconds)
        assertTrue(a.networks.isEmpty())
        // As it may come with the last FRESH's list, however old: read whole, the status kept.
        val withList = WifiScan.answer(hex("82 0f 05 78 00 01  04 54 65 73 74 85 09 c4 01 02"))!!
        assertEquals(WifiScan.STATUS_BUSY_AP, withList.status)
        assertEquals(120, withList.ageSeconds)
        assertEquals(1, withList.networks.size)
        // Plain BUSY, any other busy reason, stays 1.
        assertEquals(WifiScan.STATUS_BUSY, WifiScan.answer(hex("82 0f 01 ff ff 00"))!!.status)
    }

    @Test
    fun `the contract's example - LAST with two networks 3 s old, and a FRESH just started with nothing known`() {
        val a = WifiScan.answer(hex(LAST_TWO))!!
        assertEquals(WifiScan.STATUS_OK, a.status)
        assertEquals(3, a.ageSeconds)
        assertEquals(2, a.networks.size)
        val (net, cafe) = a.networks
        assertArrayEquals("Example Net".toByteArray(Charsets.US_ASCII), net.name)
        assertEquals("channel 6", 2437, net.mhz)
        assertEquals(-40, net.dbm)
        assertEquals(WifiScan.SECURITY_PSK, net.security)
        assertEquals("the hotspot the link holds, heard on 2.4 GHz", WifiScan.FLAG_STORED or WifiScan.FLAG_2_4_GHZ, net.flags)
        assertArrayEquals("not UTF-8, carried as it is", byteArrayOf(0x43, 0x61, 0x66, 0xE9.toByte()), cafe.name)
        assertEquals("channel 36", 5180, cafe.mhz)
        assertEquals(-71, cafe.dbm)
        assertEquals(WifiScan.SECURITY_OPEN, cafe.security)
        assertEquals(WifiScan.FLAG_5_GHZ, cafe.flags)

        val started = WifiScan.answer(hex(FRESH_STARTED))!!
        assertEquals(WifiScan.STATUS_SCANNING, started.status)
        assertNull("0xFFFF: no list", started.ageSeconds)
        assertTrue(started.networks.isEmpty())
        // No name in either answer's words, for a log line written by mistake.
        for (s in listOf(a.toString(), a.networks.toString(), started.toString())) assertFalse(s, s.contains("Example") || s.contains("Caf"))
    }

    @Test
    fun `each status and the age's range are read as they come`() {
        for (status in 0..5) {
            val a = WifiScan.answer(hex("82 0f 0$status fe ff 00"))!!
            assertEquals(status, a.status)
            assertEquals("the oldest it says", 0xFFFE, a.ageSeconds)
        }
        assertEquals(0, WifiScan.answer(hex("82 0f 00 00 00 00"))!!.ageSeconds)
        // A signal of -128 and of 127 (clamped on the box), and a security and flags this Carlink doesn't know: read, not refused.
        val edge = WifiScan.answer(hex("82 0f 00 01 00 02  01 41 6c 09 80 07 ff  01 42 85 09 7f 01 02"))!!
        assertEquals(listOf(-128, 127), edge.networks.map { it.dbm })
        assertEquals(listOf(7, 1), edge.networks.map { it.security })
        assertEquals(0xff, edge.networks.first().flags)
    }

    @Test
    fun `a name of 32 bytes and 32 networks are the most, read whole`() {
        val name32 = ByteArray(32) { 0x41 }
        val entry = byteArrayOf(32) + name32 + hex("85 09 c4 01 02")
        val full = hex("82 0f 00 05 00 20") + (1..32).fold(ByteArray(0)) { acc, _ -> acc + entry }
        val a = WifiScan.answer(full)
        assertNotNull("6 + 32 x 38 = 1222 B, the contract's worst case", a)
        assertEquals(1222, full.size)
        assertEquals(32, a!!.networks.size)
        assertArrayEquals(name32, a.networks.last().name)
    }

    @Test
    fun `the malformed and the missing are turned away whole`() {
        val good = hex(LAST_TWO)
        assertNull("another verb's ACK", WifiScan.answer(hex("82 0e 00 03 00 00")))
        assertNull("not an ACK", WifiScan.answer(hex("81 0f 00 03 00 00")))
        assertNull("cut in its head", WifiScan.answer(hex("82 0f 00 03 00")))
        assertNull("empty", WifiScan.answer(ByteArray(0)))
        assertNull("an entry cut short", WifiScan.answer(good.copyOf(good.size - 1)))
        assertNull("bytes after the last entry", WifiScan.answer(good + 0x00))
        assertNull("one entry fewer than counted", WifiScan.answer(hex("82 0f 00 03 00 03") + good.copyOfRange(6, good.size)))
        assertNull("a name of no bytes", WifiScan.answer(hex("82 0f 00 03 00 01  00 85 09 d8 01 03")))
        assertNull("a name of 33 bytes", WifiScan.answer(hex("82 0f 00 03 00 01  21") + ByteArray(33) { 0x41 } + hex("85 09 d8 01 03")))
        assertNull("more than 32 networks", WifiScan.answer(hex("82 0f 00 03 00 21")))
    }

    private companion object {
        /** The contract's example, verbatim: `Example Net` (ch 6, -40 dBm, PSK, the link's hotspot) and `43 61 66 e9` (ch 36, -71 dBm, open). */
        const val LAST_TWO = """82 0f 00 03 00 02
0b 45 78 61 6d 70 6c 65 20 4e 65 74 85 09 d8 01 03
04 43 61 66 e9 3c 14 b9 00 04"""

        /** The contract's second example: a FRESH just started with nothing known. */
        const val FRESH_STARTED = "82 0f 04 ff ff 00"

        /** The contract's third example (fed3d56): with no link and the CarPlay AP up, LAST after that FRESH, BUSY_AP with no list. */
        const val BUSY_AP = "82 0f 05 ff ff 00"
    }
}
