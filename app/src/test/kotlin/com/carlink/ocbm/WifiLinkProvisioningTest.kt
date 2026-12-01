package com.carlink.ocbm

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MGMT_WIFI_LINK's body, laid out as ocbmd parses it, and the WPA key pinned by IEEE 802.11i's test vectors; v1 (the hotspot
 * link) byte for byte the adapter side's round-3 vectors (notes/ocbm.md, ROUND 3 CONTRACT); v2 (the AP link) and its
 * answer, pinned by the ADDENDUM 24 wire proposal's vectors.
 */
class WifiLinkProvisioningTest {
    private val key = ByteArray(32) { 0x11 }

    // ---- v1, the hotspot link: round 1's bytes, restored in round 3 ----

    @Test
    fun `v1's layout is byte for byte the adapter side's round 3 vector`() {
        // key 0x11 x32, ssid "example-hotspot", psk the 64 characters "0123456789abcdef" x4: 115 bytes with the verb.
        val expected = hex("0e01" + "11".repeat(32) + "0f6578616d706c652d686f7473706f7440" + "30313233343536373839616263646566".repeat(4))
        val sent =
            byteArrayOf(Ocbm.MGMT_WIFI_LINK) +
                WifiLinkProvisioning.hotspotBody(key, "example-hotspot".toByteArray(), "0123456789abcdef".repeat(4).toByteArray())
        assertEquals(115, sent.size)
        assertArrayEquals(expected, sent)
        // The key-only form (the bench's "key, no hotspot", 36 bytes): the same layout with both lengths 0. Carlink never sends it.
        assertArrayEquals(
            hex("0e01" + "11".repeat(32) + "0000"),
            byteArrayOf(Ocbm.MGMT_WIFI_LINK) + WifiLinkProvisioning.hotspotBody(key, ByteArray(0), ByteArray(0)),
        )
    }

    @Test
    fun `v1 as Carlink sends it, the password hashed on the head unit, byte for byte`() {
        // Python's hashlib.pbkdf2_hmac("sha1", b"example-pass", b"example-hotspot", 4096, 32), as 64 lower-case hex digits.
        val psk = "be4cbfcacec4b51114dc535b98afb2ca9a6e97c2d6f29af8d82e2f5769b06cac"
        assertEquals(psk, WifiLinkProvisioning.wpaPsk("example-pass", "example-hotspot"))
        val expected = hex("0e01" + "11".repeat(32) + "0f6578616d706c652d686f7473706f7440" + psk.toByteArray().toHex())
        val sent = byteArrayOf(Ocbm.MGMT_WIFI_LINK) + WifiLinkProvisioning.body(key, "example-hotspot", "example-pass")
        assertArrayEquals(expected, sent)
        assertFalse("the password itself is never in the request", String(sent, Charsets.ISO_8859_1).contains("example-pass"))
    }

    @Test
    fun `v1 sent again from what a set-up kept is byte for byte the request that set it up, and needs a whole WPA key`() {
        // The owner, 1 Dec (A3): the name and the WPA key a set-up sent are what is kept, never the password.
        val psk = WifiLinkProvisioning.wpaPsk("example-pass", "example-hotspot")
        assertArrayEquals(WifiLinkProvisioning.body(key, "example-hotspot", "example-pass"), WifiLinkProvisioning.keptBody(key, "example-hotspot", psk))
        assertArrayEquals(
            "an iPhone's apostrophe, in UTF-8 as sent",
            WifiLinkProvisioning.body(key, "Sam’s iPhone", "correct horse 9!"),
            WifiLinkProvisioning.keptBody(key, "Sam’s iPhone", WifiLinkProvisioning.wpaPsk("correct horse 9!", "Sam’s iPhone")),
        )
        for (bad in listOf(psk.take(63), psk.uppercase(), "example-pass")) {
            assertTrue(bad, runCatching { WifiLinkProvisioning.keptBody(key, "example-hotspot", bad) }.isFailure)
        }
        assertTrue("no name, no request", runCatching { WifiLinkProvisioning.keptBody(key, "", psk) }.isFailure)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `v1's layout refuses a name longer than a Wi-Fi network's`() {
        WifiLinkProvisioning.hotspotBody(key, ByteArray(33), ByteArray(64))
    }

    @Test
    fun `the WPA key matches IEEE 802_11i's test vectors`() {
        assertEquals("f42c6fc52df0ebef9ebb4b90b38a5f902e83fe1b135a70e23aed762e9710a12e", WifiLinkProvisioning.wpaPsk("password", "IEEE"))
        assertEquals("0dc0d6eb90555ed6419756b9a15ec3e3209b63df707dd508d14581f8982721af", WifiLinkProvisioning.wpaPsk("ThisIsAPassword", "ThisIsASSID"))
        assertEquals("becb93866bb8c3832cb777c2f559807c8c59afcb6eae734885001300a981cc62", WifiLinkProvisioning.wpaPsk("a".repeat(32), "Z".repeat(32)))
        // A name with the iPhone's curly apostrophe (3 UTF-8 bytes); the value is Python's hashlib.pbkdf2_hmac.
        assertEquals("5d4c12cad9e8f86d6f2ee86ad184545bc82853ad25fc6a6032c24452ee2c6203", WifiLinkProvisioning.wpaPsk("correct horse 9!", "Sam\u2019s iPhone"))
    }

    @Test
    fun `the body is version, key, the name and the hashed key, each with its length`() {
        val body = WifiLinkProvisioning.body(key, "MyCar", "password")
        assertEquals(1, body[0].toInt())
        assertArrayEquals(key, body.copyOfRange(1, 33))
        assertEquals(5, body[33].toInt())
        assertEquals("MyCar", String(body, 34, 5))
        assertEquals(64, body[39].toInt())
        assertEquals(WifiLinkProvisioning.wpaPsk("password", "MyCar"), String(body, 40, 64))
        assertEquals(104, body.size)
        // A 32-byte name, the longest, in UTF-8.
        val long = "é".repeat(16)
        assertEquals(32, WifiLinkProvisioning.body(key, long, "password")[33].toInt())
    }

    @Test
    fun `what can't be sent is refused in plain words`() {
        assertNull(WifiLinkProvisioning.problem("MyCar", "password"))
        assertNotNull(WifiLinkProvisioning.problem("", "password"))
        assertNotNull(WifiLinkProvisioning.problem("x".repeat(33), "password"))
        assertNotNull(WifiLinkProvisioning.problem("é".repeat(17), "password"))
        assertNotNull(WifiLinkProvisioning.problem("My\nCar", "password"))
        // A Wi-Fi password is printable ASCII: a keyboard's long dash or curly quote would make another key.
        assertNull(WifiLinkProvisioning.problem("MyCar", "abcd-efgh-1234 ~!"))
        assertNotNull(WifiLinkProvisioning.problem("MyCar", "abcd\u2013efgh"))
        assertNotNull(WifiLinkProvisioning.problem("MyCar", "abcd\u2019efgh"))
        assertNotNull(WifiLinkProvisioning.problem("MyCar", "abcd\tefgh"))
        assertNotNull(WifiLinkProvisioning.problem("MyCar", "short"))
        assertNotNull(WifiLinkProvisioning.problem("MyCar", "x".repeat(64)))
        assertNull(WifiLinkProvisioning.problem("MyCar", "x".repeat(63)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a body is never built for a refused password`() {
        WifiLinkProvisioning.body(key, "MyCar", "short")
    }

    // ---- the hotspot's name: an apostrophe in either form (the owner, 30 Nov: try both) ----

    @Test
    fun `the two apostrophes are one name, and nothing else is folded`() {
        assertTrue(WifiLinkProvisioning.sameName(STRAIGHT, CURLY))
        assertTrue(WifiLinkProvisioning.sameName(CURLY, STRAIGHT))
        assertTrue(WifiLinkProvisioning.sameName(CURLY, CURLY))
        assertFalse("case counts", WifiLinkProvisioning.sameName(STRAIGHT, "test's hotspot"))
        assertFalse(WifiLinkProvisioning.sameName(STRAIGHT, "Tests Hotspot"))
        assertFalse("a left quote is not an apostrophe", WifiLinkProvisioning.sameName(STRAIGHT, "Test‘s Hotspot"))
        // Why one form must be picked: the adapter is sent the name's bytes, one form or the other, and the WPA key is hashed
        // over them, so each form has its own key too.
        assertEquals(14, WifiLinkProvisioning.body(key, STRAIGHT, "example-pass")[33].toInt())
        assertEquals(16, WifiLinkProvisioning.body(key, CURLY, "example-pass")[33].toInt())
        assertNotEquals(WifiLinkProvisioning.wpaPsk("example-pass", STRAIGHT), WifiLinkProvisioning.wpaPsk("example-pass", CURLY))
    }

    @Test
    fun `the form sent is the network the head unit is on, else the one form its scan saw, else the one set up, else an iPhone's`() {
        // 1. On the hotspot: its own form, whichever was typed; another network says nothing.
        assertEquals(STRAIGHT, WifiLinkProvisioning.hotspotName(STRAIGHT, on = STRAIGHT))
        assertEquals(STRAIGHT, WifiLinkProvisioning.hotspotName(CURLY, on = STRAIGHT))
        assertEquals(CURLY, WifiLinkProvisioning.hotspotName(STRAIGHT, on = CURLY))
        assertEquals(CURLY, WifiLinkProvisioning.hotspotName(STRAIGHT, on = "Other Network"))
        assertEquals("before the scan and the one set up", STRAIGHT, WifiLinkProvisioning.hotspotName(CURLY, on = STRAIGHT, scanned = listOf(CURLY), kept = CURLY))
        // 2. Not on it: the one form the last scan saw, however many access points carry it; both seen decide nothing.
        assertEquals(STRAIGHT, WifiLinkProvisioning.hotspotName(CURLY, scanned = listOf("Other Network", STRAIGHT, STRAIGHT)))
        assertEquals(CURLY, WifiLinkProvisioning.hotspotName(STRAIGHT, scanned = listOf(CURLY)))
        assertEquals("both seen: an iPhone's", CURLY, WifiLinkProvisioning.hotspotName(STRAIGHT, scanned = listOf(STRAIGHT, CURLY)))
        assertEquals("both seen: the one set up", STRAIGHT, WifiLinkProvisioning.hotspotName(CURLY, scanned = listOf(STRAIGHT, CURLY), kept = STRAIGHT))
        assertEquals("before the one set up", CURLY, WifiLinkProvisioning.hotspotName(STRAIGHT, scanned = listOf(CURLY), kept = STRAIGHT))
        // 3. Seen nowhere: the form the adapter took last, so sending it again keeps it.
        assertEquals(STRAIGHT, WifiLinkProvisioning.hotspotName(CURLY, kept = STRAIGHT))
        assertEquals(CURLY, WifiLinkProvisioning.hotspotName(STRAIGHT, kept = "Another Hotspot"))
        // 4. Nothing to go by: an iPhone's, as before 30 Nov.
        assertEquals(CURLY, WifiLinkProvisioning.hotspotName(STRAIGHT))
        assertEquals(CURLY, WifiLinkProvisioning.hotspotName(CURLY))
        // Each apostrophe as the network has it; a name without one is never changed.
        assertEquals("Al's & Bo’s", WifiLinkProvisioning.hotspotName("Al’s & Bo's", on = "Al's & Bo’s"))
        assertEquals("MyCar", WifiLinkProvisioning.hotspotName("MyCar", on = "Other Network", scanned = listOf("MyCar 5G"), kept = "Another Hotspot"))
    }

    @Test
    fun `an iPhone's hotspot keeps the curly form whenever it is the one in sight, and with nothing read`() {
        val iphone = "Test’s iPhone"
        val typed = "Test's iPhone"
        for (kept in listOf("", iphone, typed)) {
            assertEquals("on it, kept \"$kept\"", iphone, WifiLinkProvisioning.hotspotName(typed, on = iphone, scanned = listOf(typed), kept = kept))
            assertEquals("seen alone, kept \"$kept\"", iphone, WifiLinkProvisioning.hotspotName(typed, on = "Other Network", scanned = listOf(iphone), kept = kept))
        }
        for (kept in listOf("", iphone)) {
            assertEquals("nothing read, kept \"$kept\"", iphone, WifiLinkProvisioning.hotspotName(typed, kept = kept))
            assertEquals("both forms seen, kept \"$kept\"", iphone, WifiLinkProvisioning.hotspotName(typed, scanned = listOf(typed, iphone), kept = kept))
        }
    }

    @Test
    fun `a network picked from the list wins while the field holds its name, apostrophes aside, and keeps its spaces`() {
        val phone = "Test’s Phone"
        val typed = "Test's Phone"
        // Picked, and the field holds it: sent as the network has it, whatever the head unit is on or saw, or the adapter took.
        assertEquals(phone, WifiLinkProvisioning.hotspotName(phone, on = typed, scanned = listOf(typed), kept = typed, picked = phone))
        // The driver typed its apostrophe again, straight: still the picked network's.
        assertEquals(phone, WifiLinkProvisioning.hotspotName(typed, on = typed, kept = typed, picked = phone))
        // A straight one picked (a car's hotspot) is never made an iPhone's.
        assertEquals("Test's Car", WifiLinkProvisioning.hotspotName("Test's Car", picked = "Test's Car"))
        // Another name in the field: the pick is over, and the typed name's rules decide, an iPhone's form the last of them.
        assertEquals("Test Hotspot", WifiLinkProvisioning.hotspotName("Test Hotspot", picked = phone))
        assertEquals("Test’s Car", WifiLinkProvisioning.hotspotName("Test's Car", picked = phone))
        assertEquals(typed, WifiLinkProvisioning.hotspotName(phone, on = typed, picked = "Test's Car"))
        // The field read: a picked name whole, spaces at its ends too (the adapter joins it byte for byte); a typed one trimmed.
        assertEquals("Test Hotspot ", WifiLinkProvisioning.fieldName("Test Hotspot ", picked = "Test Hotspot "))
        assertEquals("Test Hotspot", WifiLinkProvisioning.fieldName("Test Hotspot ", picked = null))
        assertEquals("edited after the pick", "Test Hotspot", WifiLinkProvisioning.fieldName(" Test Hotspot ", picked = "Test Hotspot "))
        val sent = WifiLinkProvisioning.hotspotName(WifiLinkProvisioning.fieldName("Test Hotspot ", "Test Hotspot "), picked = "Test Hotspot ")
        assertEquals("the space sent too", 13, WifiLinkProvisioning.body(key, sent, "example-pass")[33].toInt())
    }

    // ---- v2, the AP link (notes/carlink.md, "ADDENDUM 24 wire proposal"): the vectors both sides pin ----

    private fun hex(s: String): ByteArray = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun `v2 is the version, the key and the band, byte for byte the proposal's vectors`() {
        val verb = byteArrayOf(Ocbm.MGMT_WIFI_LINK)
        assertArrayEquals(
            hex("0e02111111111111111111111111111111111111111111111111111111111111111102"),
            verb + WifiLinkProvisioning.apBody(key, WifiLinkProvisioning.BAND_2_4),
        )
        assertArrayEquals(
            hex("0e02111111111111111111111111111111111111111111111111111111111111111105"),
            verb + WifiLinkProvisioning.apBody(key, WifiLinkProvisioning.BAND_5),
        )
        assertEquals(WifiLinkProvisioning.AP_BODY_LEN, WifiLinkProvisioning.apBody(key, WifiLinkProvisioning.BAND_5).size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `v2 is never built for a band the adapter doesn't name`() {
        WifiLinkProvisioning.apBody(key, 0x06)
    }

    @Test
    fun `v2's answer gives the adapter's network, byte for byte the proposal's vector`() {
        val a = WifiLinkProvisioning.answer(hex("820e000c4361724c696e6b2d303030300c6578616d706c652d70617373"))!!
        assertEquals(0, a.status)
        assertEquals(ApNetwork("CarLink-0000", "example-pass"), a.network)
        assertFalse("the password never shows in a log line", a.network.toString().contains("example-pass"))
        assertFalse(a.network.toString().contains("CarLink-0000"))
    }

    @Test
    fun `a refusal, a bare ACK and another verb's ACK carry no network`() {
        val refused = WifiLinkProvisioning.answer(byteArrayOf(Ocbm.MGMT_ACK, Ocbm.MGMT_WIFI_LINK, 1))!!
        assertEquals(1, refused.status)
        assertNull(refused.network)
        // Round 2's firmware answers a v1 with status 2 (its hotspot mode retired): read as such, with no network.
        val retired = WifiLinkProvisioning.answer(hex("820e02"))!!
        assertEquals(WifiLinkProvisioning.STATUS_MODE_UNSUPPORTED, retired.status)
        assertNull(retired.network)
        // A refusal with a tail is still a refusal, and its tail is not read.
        assertNull(WifiLinkProvisioning.answer(ack(1, "CarLink-0000", "example-pass"))!!.network)
        val bare = WifiLinkProvisioning.answer(byteArrayOf(Ocbm.MGMT_ACK, Ocbm.MGMT_WIFI_LINK, 0))!!
        assertEquals(0, bare.status)
        assertNull("v1's ACK, or an adapter that names nothing", bare.network)
        assertNull(WifiLinkProvisioning.answer(byteArrayOf(Ocbm.MGMT_ACK, Ocbm.MGMT_UPDATE, 0)))
        assertNull(WifiLinkProvisioning.answer(byteArrayOf(Ocbm.MGMT_INFO, '{'.code.toByte())))
        assertNull(WifiLinkProvisioning.answer(byteArrayOf(Ocbm.MGMT_ACK, Ocbm.MGMT_WIFI_LINK)))
    }

    @Test
    fun `a network is taken only whole, as hostapd can hold it`() {
        assertEquals("an open network", "", WifiLinkProvisioning.answer(ack(0, "CarLink-0000", ""))!!.network!!.password)
        assertNotNull(WifiLinkProvisioning.answer(ack(0, "x".repeat(32), "p".repeat(63)))!!.network)
        assertNotNull("a raw key", WifiLinkProvisioning.answer(ack(0, "CarLink-0000", "0123456789abcdefABCDEF".padEnd(64, '0')))!!.network)
        assertNotNull(WifiLinkProvisioning.answer(ack(0, "Café", "example-pass"))!!.network)
        val broken =
            listOf(
                ack(0, "", "example-pass"), // no name
                ack(0, "x".repeat(33), "example-pass"), // too long a name
                ack(0, "Car\nLink", "example-pass"), // a line break
                ack(0, "CarLink-0000", "short"), // 5 characters
                ack(0, "CarLink-0000", "p".repeat(65)),
                ack(0, "CarLink-0000", "g".repeat(64)), // 64, not hex
                ack(0, "CarLink-0000", "example\u0001pass"), // not printable
                ack(0, "CarLink-0000", "example-pass") + byteArrayOf(0), // a byte past the end
                ack(0, "CarLink-0000", "example-pass").dropLast(1).toByteArray(), // one short
                byteArrayOf(Ocbm.MGMT_ACK, Ocbm.MGMT_WIFI_LINK, 0, 2, 0xC3.toByte(), 0x28, 8) + "password".toByteArray(), // not UTF-8
            )
        for (b in broken) {
            val a = WifiLinkProvisioning.answer(b)!!
            assertEquals(0, a.status)
            assertNull(b.joinToString(" ") { "%02x".format(it) }, a.network)
        }
    }

    private fun ack(
        status: Int,
        name: String,
        password: String,
    ): ByteArray {
        val n = name.toByteArray(Charsets.UTF_8)
        val p = password.toByteArray(Charsets.ISO_8859_1)
        return byteArrayOf(Ocbm.MGMT_ACK, Ocbm.MGMT_WIFI_LINK, status.toByte(), n.size.toByte()) + n + byteArrayOf(p.size.toByte()) + p
    }

    private companion object {
        /** A made-up hotspot's name, its apostrophe straight (another device's, or typed) and curly (an iPhone's). */
        const val STRAIGHT = "Test's Hotspot"
        const val CURLY = "Test’s Hotspot"
    }
}
