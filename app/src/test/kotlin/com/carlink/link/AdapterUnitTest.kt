package com.carlink.link

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Which adapter a Wi-Fi set-up belongs to (the owner, 1 Dec, A3): told from MGMT_INFO's identifiers, kept only as hashes,
 * and a difference in any identifier both give makes two adapters. Made-up identifiers throughout.
 */
@RunWith(RobolectricTestRunner::class)
class AdapterUnitTest {
    private fun info(
        serial: String = "EXAMPLE-SERIAL-1",
        wifi: String = "02:ab:cd:00:00:01",
        bt: String = "02:00:00:00:00:02",
    ) = JSONObject("""{"name":"CarLink-0000","serial":"$serial","wifi_mac":"$wifi","bt_mac":"$bt","wifi_link":{"mode":"off","state":"off"}}""")

    @Test
    fun `MGMT_INFO names the adapter, and only by hashes`() {
        val unit = AdapterUnit.from(info())!!
        assertEquals(setOf("serial", "wifi_mac", "bt_mac"), unit.marks.keys)
        val kept = unit.encode()
        for (raw in listOf("EXAMPLE-SERIAL-1", "02:ab:cd:00:00:01", "02:00:00:00:00:02")) {
            assertFalse("no identifier is kept as such: $raw", kept.contains(raw, ignoreCase = true))
            assertFalse(unit.toString().contains(raw, ignoreCase = true))
        }
        assertEquals("the kept text reads back as the same adapter", unit, AdapterUnit.decode(kept))
        assertNull(AdapterUnit.decode(null))
        assertNull(AdapterUnit.decode("not a unit"))
    }

    @Test
    fun `the same adapter is the same whatever the case of its addresses, and an identifier it didn't give is no difference`() {
        val unit = AdapterUnit.from(info())!!
        assertEquals(true, unit.sameAs(AdapterUnit.from(info(wifi = "02:AB:CD:00:00:01"))!!))
        // Bluetooth down (hci0 gone: an empty address, or all zeros) leaves the others to tell it by.
        assertEquals(true, unit.sameAs(AdapterUnit.from(info(bt = ""))!!))
        assertEquals(true, unit.sameAs(AdapterUnit.from(info(bt = "00:00:00:00:00:00"))!!))
        assertEquals(setOf("serial", "wifi_mac"), AdapterUnit.from(info(bt = "00:00:00:00:00:00"))!!.marks.keys)
    }

    @Test
    fun `another adapter differs in an identifier both give, a shared serial or not`() {
        val unit = AdapterUnit.from(info())!!
        assertEquals(false, unit.sameAs(AdapterUnit.from(info(serial = "EXAMPLE-SERIAL-2", wifi = "02:00:00:00:00:03", bt = "02:00:00:00:00:04"))!!))
        assertEquals("one serial for two adapters doesn't make them one", false, unit.sameAs(AdapterUnit.from(info(wifi = "02:00:00:00:00:03"))!!))
    }

    @Test
    fun `with nothing in common there is nothing to tell them by, and an adapter that gives nothing is none`() {
        val serialOnly = AdapterUnit.of(mapOf("serial" to "EXAMPLE-SERIAL-1"))!!
        val addressOnly = AdapterUnit.of(mapOf("wifi_mac" to "02:ab:cd:00:00:01"))!!
        assertNull(serialOnly.sameAs(addressOnly))
        assertNull(AdapterUnit.from(JSONObject("""{"name":"CarLink-0000"}""")))
        assertNull(AdapterUnit.from(info(serial = "", wifi = "", bt = "")))
        assertTrue(AdapterUnit.from(info())!!.sameAs(AdapterUnit.from(info())!!)!!)
    }
}
