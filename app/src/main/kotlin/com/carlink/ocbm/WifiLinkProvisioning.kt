package com.carlink.ocbm

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * What MGMT_WIFI_LINK carries ([Ocbm.MGMT_WIFI_LINK]), the checks before Carlink sends it, and the adapter's answer.
 * Nothing here knows how the session reached the adapter. Two versions of the body, one per mode, both offered in Settings
 * since round 3 (notes/ocbm.md, "ROUND 3 CONTRACT"; v2 is notes/carlink.md's "ADDENDUM 24 wire proposal"):
 *
 * ```text
 * v1, the hotspot link (the adapter and the head unit both join a hotspot): round 1's bytes
 *   request [MGMT_WIFI_LINK][ver 1][link key 32][ssid_len u8][ssid][psk_len u8][psk]
 *   answer  [MGMT_ACK][MGMT_WIFI_LINK][status]
 * v2, the AP link (the head unit joins the adapter's own Wi-Fi)
 *   request [MGMT_WIFI_LINK][ver 2][link key 32][band u8]                       band 0x02 = 2.4 GHz, 0x05 = 5 GHz
 *   answer  [MGMT_ACK][MGMT_WIFI_LINK][0][ssid_len u8][ssid][pass_len u8][pass] the adapter's own network ([network])
 *           [MGMT_ACK][MGMT_WIFI_LINK][1]                                       refused, nothing changed
 * ```
 *
 * Status 0 = taken; any other = refused, nothing changed on the adapter. 2 ([STATUS_MODE_UNSUPPORTED]) comes only from
 * round 2's firmware, which retired the hotspot mode and answers every v1 so. Either version sent while the adapter holds
 * the other mode replaces its link (hotspot -> ap, ap -> hotspot: the contract's "Mode changes", no other bytes).
 *
 * v1: the phone hotspot's password is hashed here, on the head unit, into the WPA key ([wpaPsk]), and that hash is all
 * the adapter gets, and all the head unit keeps (sealed, to send the set-up again: [keptBody]): the password itself is sent
 * nowhere and kept nowhere. psk = the WPA key as 64 lower-case hex digits;
 * Carlink always names a hotspot (the box's empty-SSID form is not used). v2's answer carries the adapter's own Wi-Fi
 * password, which only ever goes to the head unit: never logged ([ApNetwork] hides it), kept only sealed. The verb with
 * no body clears the adapter's link.
 */
object WifiLinkProvisioning {
    const val BODY_VERSION: Byte = 1

    /** v2: the AP link. An adapter that predates it refuses the version (status 1) and changes nothing. */
    const val AP_BODY_VERSION: Byte = 2

    /** v2's band byte: the adapter's own Wi-Fi on 2.4 GHz or on 5 GHz, the one the driver picked (no default since 28 Nov). */
    const val BAND_2_4: Byte = 0x02
    const val BAND_5: Byte = 0x05

    /** v2's body after the verb: version, key, band. */
    const val AP_BODY_LEN = 1 + OcbwLink.KEY_LEN + 1

    /** An answer's status byte: 0 = taken. */
    const val STATUS_OK = 0

    /**
     * Status 2: this adapter's firmware doesn't take the mode at all. Round 2's firmware answers every v1 so ("the hotspot
     * mode retired": nothing stored, never taken again, so not worth a retry); a round-3 adapter never sends it.
     */
    const val STATUS_MODE_UNSUPPORTED = 2

    /** A raw WPA key in place of a passphrase: 64 hex digits. */
    private const val RAW_PSK_LEN = 64

    /** `[MGMT_ACK][verb][status]`, before v2's network. */
    private const val ACK_HEAD = 3

    /** IEEE 802.11i: a WPA passphrase is 8 to 63 characters; an SSID at most 32 bytes. */
    const val PASSPHRASE_MIN = 8
    const val PASSPHRASE_MAX = 63
    const val SSID_MAX_BYTES = 32

    /** The apostrophe an iPhone's name carries (U+2019), and the one a head unit's keyboard types. */
    private const val CURLY = '\u2019'
    private const val STRAIGHT = '\''

    /**
     * Two hotspot names are one once the two apostrophes count as one: an iPhone names its hotspot with the curly one, a head
     * unit's keyboard types the straight one, and another device's hotspot (the vehicle's own, another make of phone) may
     * carry either (the owner, 30 Nov: try both forms). Nothing else is folded: case, spaces and other quotes count.
     */
    fun sameName(
        a: String,
        b: String,
    ): Boolean = a.replace(CURLY, STRAIGHT) == b.replace(CURLY, STRAIGHT)

    /**
     * The hotspot's name as the adapter is sent it, from the name in the field ([typed]). The adapter's station joins
     * that name byte for byte, and the WPA key is hashed over its bytes ([wpaPsk]): an apostrophe in the other form is a
     * network never joined (bench of 24 Nov 2026: a plain one never joined an iPhone's). The adapter holds one name, so
     * one form is sent, the first of:
     *
     * 0. the network the driver picked from the list ([picked], since 30 Nov) while the field holds its name, apostrophes
     *    aside: the picked one wins, exactly as that network has it;
     * 1. the network the head unit is on ([on]) when its name is the typed one ([sameName]): the head unit has to be on the
     *    hotspot for this link anyway;
     * 2. the one form of it the head unit's last Wi-Fi scan saw ([scanned]); none when it saw both;
     * 3. the hotspot the adapter took last ([kept]), so a send again keeps the form set up;
     * 4. the iPhone's: each straight apostrophe curly, as Carlink sent it before 30 Nov.
     *
     * A typed name with no apostrophe comes back as typed. Android names networks only with fine location granted and
     * location on; without, 4 decides, so an iPhone's hotspot is never sent the straight form.
     */
    fun hotspotName(
        typed: String,
        on: String? = null,
        scanned: Collection<String> = emptyList(),
        kept: String = "",
        picked: String? = null,
    ): String {
        if (picked != null && sameName(picked, typed)) return picked
        if (on != null && sameName(on, typed)) return on
        val seen = scanned.filter { sameName(it, typed) }.distinct()
        if (seen.size == 1) return seen.single()
        if (kept.isNotEmpty() && sameName(kept, typed)) return kept
        return typed.replace(STRAIGHT, CURLY)
    }

    /**
     * The hotspot's name as the set-up reads its field ([field]): while the field holds the network picked from the list
     * ([picked]), that name whole, spaces at either end included, since the adapter joins it byte for byte; otherwise what
     * was typed, without the spaces a keyboard leaves at its ends.
     */
    fun fieldName(
        field: String,
        picked: String?,
    ): String = if (picked != null && field == picked) field else field.trim()

    /** PBKDF2's iterations and output for the WPA key (IEEE 802.11i, H.4). */
    private const val PBKDF2_ITERATIONS = 4096
    private const val PSK_BYTES = 32
    private const val SHA1_BYTES = 20

    /** Why a hotspot can't be sent, in the words Settings shows; null when it can. */
    fun problem(
        ssid: String,
        passphrase: String,
    ): String? {
        val nameBytes = ssid.toByteArray(Charsets.UTF_8).size
        val passBytes = passphrase.toByteArray(Charsets.UTF_8).size
        return when {
            ssid.isEmpty() -> "Enter the hotspot's name."
            nameBytes > SSID_MAX_BYTES -> "That name is too long for a Wi-Fi network."
            ssid.any { it == '\n' || it == '\r' } -> "The name can't contain a line break."
            passBytes !in PASSPHRASE_MIN..PASSPHRASE_MAX -> "Hotspot passwords are 8 to 63 characters."
            passphrase.any { it !in ' '..'~' } ->
                "The password has a character a Wi-Fi password can't contain (a long dash or a curly quote?). " +
                    "Tap the eye to check it."
            else -> null
        }
    }

    /**
     * The hotspot's WPA key as 64 hex digits: PBKDF2-HMAC-SHA1(passphrase, ssid, 4096, 32 B), IEEE 802.11i. Written
     * out over the UTF-8 bytes rather than through `PBKDF2WithHmacSHA1`, whose providers turn a password's chars into
     * bytes differently.
     */
    fun wpaPsk(
        passphrase: String,
        ssid: String,
    ): String {
        val mac = Mac.getInstance("HmacSHA1").apply { init(SecretKeySpec(passphrase.toByteArray(Charsets.UTF_8), "HmacSHA1")) }
        val salt = ssid.toByteArray(Charsets.UTF_8)
        val out = ByteArray(PSK_BYTES)
        var block = 1
        var filled = 0
        while (filled < PSK_BYTES) {
            mac.update(salt)
            var u = mac.doFinal(byteArrayOf(0, 0, 0, block.toByte()))
            val t = u.copyOf()
            repeat(PBKDF2_ITERATIONS - 1) {
                u = mac.doFinal(u)
                for (i in t.indices) t[i] = (t[i].toInt() xor u[i].toInt()).toByte()
            }
            val n = minOf(SHA1_BYTES, PSK_BYTES - filled)
            t.copyInto(out, filled, 0, n)
            filled += n
            block++
        }
        return out.toHex()
    }

    /** The request's argument (after the verb), the WPA key already hashed. Throws when [problem] would refuse it. */
    fun body(
        key: ByteArray,
        ssid: String,
        passphrase: String,
    ): ByteArray {
        require(key.size == OcbwLink.KEY_LEN) { "a 32-byte link key" }
        problem(ssid, passphrase)?.let { throw IllegalArgumentException(it) }
        return keptBody(key, ssid, wpaPsk(passphrase, ssid))
    }

    /**
     * v1 from what a set-up kept ([com.carlink.link.WifiLinkStore]: the hotspot's name and the WPA key its [body] sent, as 64
     * hex digits), byte for byte the request that set it up: how Carlink sends a kept set-up again (the owner, 1 Dec, A3).
     * Throws for a name or key that request could never have carried.
     */
    fun keptBody(
        key: ByteArray,
        ssid: String,
        psk: String,
    ): ByteArray {
        require(psk.length == RAW_PSK_LEN && psk.all { it in '0'..'9' || it in 'a'..'f' }) { "a WPA key of 64 lower-case hex digits" }
        val name = ssid.toByteArray(Charsets.UTF_8)
        require(name.isNotEmpty()) { "a hotspot's name" }
        return hotspotBody(key, name, psk.toByteArray(Charsets.US_ASCII))
    }

    /**
     * v1's layout over the hotspot name's bytes and the psk's ([body] makes both, checked): split out so a test pins it
     * byte for byte against the adapter side's vector, whose psk is not a hash of anything.
     */
    internal fun hotspotBody(
        key: ByteArray,
        name: ByteArray,
        psk: ByteArray,
    ): ByteArray {
        require(key.size == OcbwLink.KEY_LEN) { "a 32-byte link key" }
        require(name.size <= SSID_MAX_BYTES && psk.size <= RAW_PSK_LEN) { "a name of at most 32 bytes and a psk of at most 64" }
        return byteArrayOf(BODY_VERSION) + key + byteArrayOf(name.size.toByte()) + name + byteArrayOf(psk.size.toByte()) + psk
    }

    /** v2's argument (after the verb): the link key and the band of the adapter's own Wi-Fi ([BAND_2_4] or [BAND_5]). */
    fun apBody(
        key: ByteArray,
        band: Byte,
    ): ByteArray {
        require(key.size == OcbwLink.KEY_LEN) { "a 32-byte link key" }
        require(band == BAND_2_4 || band == BAND_5) { "a band of 2.4 or 5 GHz" }
        return byteArrayOf(AP_BODY_VERSION) + key + byteArrayOf(band)
    }

    /** The adapter's answer to MGMT_WIFI_LINK: its [status], and on a v2 it took, its own Wi-Fi ([network], null without). */
    class Answer(
        val status: Int,
        val network: ApNetwork?,
    )

    /**
     * [reply] (MGMT_ACK's payload, from its first byte) as the answer to MGMT_WIFI_LINK; null for any other reply. The
     * network is read only from a status-0 answer, and only when it is whole: a name of 1 to 32 bytes of UTF-8 with no
     * line break or NUL, and a password of 0 (an open network), 8 to 63 printable ASCII, or 64 hex digits, ending the reply.
     */
    fun answer(reply: ByteArray): Answer? {
        if (reply.size < ACK_HEAD || reply[0] != Ocbm.MGMT_ACK || reply[1] != Ocbm.MGMT_WIFI_LINK) return null
        val status = reply[2].toInt() and BYTE_MASK
        return Answer(status, if (status == STATUS_OK) network(reply, ACK_HEAD) else null)
    }

    /** `[ssid_len][ssid][pass_len][pass]` from [at] to the end of [b]; null when absent or not whole. */
    private fun network(
        b: ByteArray,
        at: Int,
    ): ApNetwork? {
        val nameLen = b.getOrNull(at)?.toInt()?.and(BYTE_MASK) ?: return null
        val nameEnd = at + 1 + nameLen
        val passLen = b.getOrNull(nameEnd)?.toInt()?.and(BYTE_MASK) ?: return null
        if (nameLen !in 1..SSID_MAX_BYTES || nameEnd + 1 + passLen != b.size) return null
        val name = strictUtf8(b.copyOfRange(at + 1, nameEnd))?.takeIf { n -> n.none { it == '\n' || it == '\r' || it == '\u0000' } } ?: return null
        val pass = b.copyOfRange(nameEnd + 1, b.size)
        return if (passwordFits(pass)) ApNetwork(name, String(pass, Charsets.US_ASCII)) else null
    }

    /** An access point's WPA2 password as hostapd holds one: none (open), a passphrase, or a raw key in hex. */
    private fun passwordFits(p: ByteArray): Boolean =
        when (p.size) {
            0 -> true
            in PASSPHRASE_MIN..PASSPHRASE_MAX -> p.all { it in PRINTABLE_FIRST..PRINTABLE_LAST }
            RAW_PSK_LEN -> p.all { it.toInt().toChar().let { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' } }
            else -> false
        }

    /** [b] as UTF-8 text, or null when it isn't: no byte replaced. Also how the hotspot picker tells a name Carlink can send. */
    internal fun strictUtf8(b: ByteArray): String? =
        try {
            Charsets.UTF_8
                .newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(b))
                .toString()
        } catch (_: CharacterCodingException) {
            null
        }

    private const val BYTE_MASK = 0xFF
    private const val PRINTABLE_FIRST: Byte = 0x20
    private const val PRINTABLE_LAST: Byte = 0x7E
}

/**
 * The adapter's own Wi-Fi network as its answer to MGMT_WIFI_LINK v2 names it: what the driver joins in the car's Wi-Fi
 * settings. [password] is a secret (empty for an open network): [toString] shows neither, so neither reaches a log by
 * accident, and it is kept only sealed ([com.carlink.link.WifiLinkStore]).
 */
class ApNetwork(
    val ssid: String,
    val password: String,
) {
    override fun equals(other: Any?): Boolean = other is ApNetwork && other.ssid == ssid && other.password == password

    override fun hashCode(): Int = 31 * ssid.hashCode() + password.hashCode()

    override fun toString(): String = "ApNetwork(name and password not shown)"
}
