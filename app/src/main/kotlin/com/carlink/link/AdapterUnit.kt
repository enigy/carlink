package com.carlink.link

import com.carlink.ocbm.toHex
import org.json.JSONObject
import java.security.MessageDigest

/**
 * Which adapter a Wi-Fi set-up belongs to, from MGMT_INFO's `serial`, `wifi_mac` and `bt_mac` (the owner, 1 Dec, A3: the
 * set-up Carlink keeps while USB is chosen goes back only to the adapter its link was removed from; another adapter is never
 * sent it, nor has its own link removed, without the driver's tap, as with the link key, which only a set-up the driver
 * starts sends). Each identifier is kept only as a short hash ([marks]): nothing stored or compared names a serial or an
 * address, and nothing here is logged.
 */
data class AdapterUnit(
    /** The hash of each identifier the adapter gave, by its MGMT_INFO name; one it gave empty (or all zeros) is left out. */
    val marks: Map<String, String>,
) {
    /**
     * Whether [other] is this adapter: true when they share at least one identifier and every one they share is the same,
     * false when one they share differs, null when they share none (nothing to tell them apart by). A difference wins, so a
     * shared serial can't make two adapters with different addresses one.
     */
    fun sameAs(other: AdapterUnit): Boolean? {
        val shared = marks.keys.intersect(other.marks.keys)
        if (shared.isEmpty()) return null
        return shared.all { marks[it] == other.marks[it] }
    }

    /** For preferences ([decode] reads it back): `name=hash` pairs, one per line. */
    fun encode(): String = marks.entries.sortedBy { it.key }.joinToString("\n") { "${it.key}=${it.value}" }

    /** No identifier and no hash in a log line by accident. */
    override fun toString(): String = "AdapterUnit(${marks.keys.sorted().joinToString()})"

    companion object {
        /** MGMT_INFO's identifiers, as ocbmd's box_info_json names them. */
        private val FIELDS = listOf("serial", "wifi_mac", "bt_mac")

        /** Hex digits of each hash kept: 64 bits, plenty to tell a handful of adapters apart. */
        private const val MARK_HEX = 16

        /** The adapter an MGMT_INFO document speaks for; null when it gives none of the identifiers. */
        fun from(info: JSONObject): AdapterUnit? = of(FIELDS.associateWith { info.optString(it) })

        /** From identifiers by name ([from]'s, or a test's); null when none is given. */
        fun of(ids: Map<String, String>): AdapterUnit? {
            val marks = ids.mapNotNull { (name, value) -> mark(value)?.let { name to it } }.toMap()
            return marks.takeIf { it.isNotEmpty() }?.let(::AdapterUnit)
        }

        /** [encode]'s text back; null for none, or text that isn't one. */
        fun decode(text: String?): AdapterUnit? {
            val marks =
                text
                    .orEmpty()
                    .lines()
                    .mapNotNull { line -> line.split('=', limit = 2).takeIf { it.size == 2 && it[0].isNotEmpty() && it[1].isNotEmpty() } }
                    .associate { it[0] to it[1] }
            return marks.takeIf { it.isNotEmpty() }?.let(::AdapterUnit)
        }

        /** An identifier's hash; null for one not given: empty, or an address of all zeros (an interface not up). */
        private fun mark(value: String): String? {
            val v = value.trim().lowercase()
            if (v.isEmpty() || v.all { it == '0' || it == ':' }) return null
            return MessageDigest
                .getInstance("SHA-256")
                .digest(v.toByteArray(Charsets.UTF_8))
                .toHex()
                .take(MARK_HEX)
        }
    }
}
