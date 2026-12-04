package com.carlink.ocbm

/**
 * What MGMT_WIFI_SCAN carries ([Ocbm.MGMT_WIFI_SCAN]; enigy/ocbm fa3ac75, docs/carplay/01_OCBM_PROTOCOL.md, "MGMT_WIFI_SCAN
 * (0x0F)", and fed3d56, status 5 BUSY_AP and kind 0x02 FORCE, the owner's "Option B", as c55b93d built them): the networks the
 * adapter's station hears, for the hotspot picker. Only to a box with [Ocbm.CAP_WIFI_SCAN]: one without answers nothing to
 * the verb.
 *
 * ```text
 * request [MGMT_WIFI_SCAN][kind]                     kind 0x00 LAST (never scans), 0x01 FRESH (a scan of both bands),
 *                                                    0x02 FORCE (FRESH; in the BUSY_AP state with CarPlay's AP down for it)
 * answer  [MGMT_ACK][MGMT_WIFI_SCAN][status][age u16 LE][count u8], then count entries of
 *         [name_len u8 1..32][name][freq u16 LE, MHz][signal i8, dBm][security u8][flags u8]
 * ```
 *
 * Status 0 OK; 1 BUSY, a FRESH can't run now; 2 FAILED, the last FRESH's scan failed or didn't end (or a malformed request);
 * 3 NO_RADIO, no station to scan with, for the boot; 4 SCANNING, a FRESH's scan under way, its outcome asked with LAST about
 * once a second; 5 BUSY_AP, refused only because CarPlay's access point holds the station's interface and no Wi-Fi link is
 * stored, where FORCE would scan. With no link that AP is up from Carlink's arrival (about 1.2 s after) to its leaving, phone
 * or no phone (a new owner's first set-up), so a FRESH there meets it for the whole session, a phone's leaving changing
 * nothing: 5, or 1 where another busy reason comes first (a CarPlay start, Carlink's first 40 s). 5 only where a FORCE could
 * scan: an adapter with no station says 3 there. It comes, as 1 and 3 do, as LAST's status after the FRESH (which answers 4
 * at once); every other busy reason stays 1. FORCE is answered as FRESH (4 at once, its outcome asked with LAST; 0 with the
 * last list at once, nothing restarted, when a scan ended under 10 s ago): in the BUSY_AP state the adapter takes the AP
 * down, scans and brings it back, so a phone in CarPlay drops and reconnects by itself (about 14 s without it after a short
 * scan, about 20 s after a long one) and with none nothing is interrupted; anywhere else it is FRESH. During a call or Siri
 * (the head unit's microphone stream to the phone open) the adapter ends a FORCE in 1 and restarts nothing, while a FRESH
 * there still ends in 5; a ringing call opens no such stream, so Carlink offers no FORCE while it shows any call. No
 * capability bit of its own: [Ocbm.CAP_WIFI_SCAN] covers it. Age: seconds since the list's oldest entry was heard,
 * [AGE_NONE] with no list.
 * Security 0 open; 1 a password network the station joins (WPA2-PSK, also mixed WPA/WPA2 and WPA2/WPA3, and WPA-PSK); 2 one
 * it can't (WPA3-only, 802.1X, WEP, OWE). Flags 0x01 the hotspot the link holds, 0x02 heard on 2.4 GHz, 0x04 heard on 5 GHz;
 * other bits ignored. At most 32 entries, one per name, the adapter's strongest first. A name is its bytes on the air, not
 * necessarily UTF-8, and never logged: no [toString] here shows one.
 */
object WifiScan {
    const val KIND_LAST: Byte = 0x00
    const val KIND_FRESH: Byte = 0x01

    /** FRESH, and where the adapter would answer [STATUS_BUSY_AP], with CarPlay's Wi-Fi taken down for the scan: a phone's CarPlay restarts. */
    const val KIND_FORCE: Byte = 0x02

    const val STATUS_OK = 0
    const val STATUS_BUSY = 1
    const val STATUS_FAILED = 2
    const val STATUS_NO_RADIO = 3
    const val STATUS_SCANNING = 4

    /**
     * Busy only because CarPlay's access point holds the station's interface and no Wi-Fi link is stored: [KIND_FORCE] would
     * scan. That AP is up for as long as Carlink is connected, phone or no phone, so a FRESH meets it for the whole session.
     */
    const val STATUS_BUSY_AP = 5

    /** The age with no list: none heard since the adapter's daemon started, or not known. */
    const val AGE_NONE = 0xFFFF

    const val SECURITY_OPEN = 0
    const val SECURITY_PSK = 1
    const val SECURITY_NOT_JOINABLE = 2

    const val FLAG_STORED = 0x01
    const val FLAG_2_4_GHZ = 0x02
    const val FLAG_5_GHZ = 0x04

    /** The most entries an answer carries: the adapter's 32 strongest names. */
    const val MAX_NETWORKS = 32

    /** `[MGMT_ACK][verb][status][age u16][count]`, before the entries. */
    private const val HEAD = 6

    /** An entry after its name: `[freq u16][signal][security][flags]`. */
    private const val TAIL = 5
    private const val BYTE_MASK = 0xFF

    /** The request's argument after the verb: [kind], [KIND_LAST], [KIND_FRESH] or [KIND_FORCE]. */
    fun request(kind: Byte): ByteArray = byteArrayOf(kind)

    /** A request's [kind] for the log: LAST, FRESH, FORCE, or its byte. */
    fun kindName(kind: Byte): String =
        when (kind) {
            KIND_LAST -> "LAST"
            KIND_FRESH -> "FRESH"
            KIND_FORCE -> "FORCE"
            else -> "0x%02x".format(kind.toInt() and BYTE_MASK)
        }

    /** One network as the adapter heard it: its [name]'s bytes, its strongest sighting's [mhz] and [dbm], [security] and [flags]. */
    class Network(
        val name: ByteArray,
        val mhz: Int,
        val dbm: Int,
        val security: Int,
        val flags: Int,
    ) {
        override fun toString(): String = "Network(name not shown, $mhz MHz, $dbm dBm, security $security, flags 0x${flags.toString(16)})"
    }

    /** The adapter's answer: its [status], and its list ([networks], heard [ageSeconds] ago at the oldest; null: no list). */
    class Answer(
        val status: Int,
        val ageSeconds: Int?,
        val networks: List<Network>,
    ) {
        override fun toString(): String = "Answer(status $status, ${networks.size} networks, ${ageSeconds ?: "no list"})"
    }

    /**
     * [reply] (MGMT_ACK's payload from its first byte) as MGMT_WIFI_SCAN's answer; null for any other reply, and for one not
     * whole: a count over [MAX_NETWORKS], a name of 0 or over 32 bytes, an entry cut short, or bytes after the last entry.
     */
    fun answer(reply: ByteArray): Answer? {
        if (reply.size < HEAD || reply[0] != Ocbm.MGMT_ACK || reply[1] != Ocbm.MGMT_WIFI_SCAN) return null
        val count = u8(reply, 5)
        val networks = ArrayList<Network>(count)
        var at = HEAD
        while (count <= MAX_NETWORKS && networks.size < count && at < reply.size) {
            val len = u8(reply, at)
            val end = at + 1 + len
            if (len !in 1..WifiLinkProvisioning.SSID_MAX_BYTES || end + TAIL > reply.size) break
            networks += Network(reply.copyOfRange(at + 1, end), u16le(reply, end), reply[end + 2].toInt(), u8(reply, end + 3), u8(reply, end + 4))
            at = end + TAIL
        }
        if (networks.size != count || at != reply.size) return null
        return Answer(u8(reply, 2), u16le(reply, 3).takeIf { it != AGE_NONE }, networks)
    }

    private fun u8(
        b: ByteArray,
        at: Int,
    ): Int = b[at].toInt() and BYTE_MASK

    private fun u16le(
        b: ByteArray,
        at: Int,
    ): Int = u8(b, at) or (u8(b, at + 1) shl Byte.SIZE_BITS)
}
