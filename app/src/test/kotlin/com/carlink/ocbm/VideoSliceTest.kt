// Author: jrs04d (Carlink 4.05 contribution)
package com.carlink.ocbm

import com.carlink.ocbm.seam.SeamCrypto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class VideoSliceTest {
    @Test fun authenticatedSliceWithPrefixAndSuffix() {
        val key = ByteArray(32) { it.toByte() }
        val header = ByteArray(128) { it.toByte() }
        val plain = ByteArray(777) { it.toByte() }
        val cipher = Cipher.getInstance("ChaCha20-Poly1305")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "ChaCha20"), IvParameterSpec(SeamCrypto.videoNonce(7)))
        cipher.updateAAD(header)
        val body = cipher.doFinal(plain)
        val data = ByteArray(9) + header + body + ByteArray(6)

        fun decode() = SeamCrypto.openVideoSlice(key, 7, data, 9, body.size)
        assertArrayEquals(plain, decode())
        data[12]++
        assertNull(decode())
        data[12]--
        data[138]++
        assertNull(decode())
        assertNull(SeamCrypto.openVideoSlice(key, 7, data, 9, Int.MAX_VALUE))
    }
}
