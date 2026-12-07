package com.example.baiyunkeys

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * 协议底座的环境自检：确认 JDK 这边确实提供 DES/ECB/NoPadding，且行为符合预期。
 *
 * 注意这跑在 CI 的 JVM 上（SunJCE），**不等于**手机上那个 provider，
 * 两端都要过才算协议底座稳。
 *
 * 向量取自网页版 test/index.html 的「往返一致」用例，全是假 Key，不涉及任何真实门禁。
 */
class CryptoEnvironmentTest {

    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }
        return ByteArray(clean.length / 2) {
            clean.substring(it * 2, it * 2 + 2).toInt(16).toByte()
        }
    }

    private fun bytesToHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02X".format(it.toInt() and 0xFF) }

    /** 协议规定只取 Key 的前 8 字节做 DES 密钥。 */
    private fun des(mode: Int, keyHex: String, data: ByteArray): ByteArray {
        val key = hexToBytes(keyHex).copyOf(8)
        val cipher = Cipher.getInstance("DES/ECB/NoPadding")
        cipher.init(mode, SecretKeySpec(key, "DES"))
        return cipher.doFinal(data)
    }

    @Test
    fun desEcbNoPaddingIsAvailable() {
        val cipher = Cipher.getInstance("DES/ECB/NoPadding")
        assertEquals("DES 的分组大小必须是 8 字节", 8, cipher.blockSize)
    }

    @Test
    fun encryptsSingleBlockToEightBytes() {
        val plain = hexToBytes("DEADBEEFCAFEBABE")
        val out = des(Cipher.ENCRYPT_MODE, "A1B2C3D4E5F60718", plain)

        assertEquals(8, out.size)
        assertNotEquals("密文不该等于明文", bytesToHex(plain), bytesToHex(out))
    }

    @Test
    fun encryptDecryptRoundTrips() {
        val key = "A1B2C3D4E5F60718"
        val plain = hexToBytes("DEADBEEFCAFEBABE")

        val encrypted = des(Cipher.ENCRYPT_MODE, key, plain)
        val decrypted = des(Cipher.DECRYPT_MODE, key, encrypted)

        assertArrayEquals(plain, decrypted)
    }

    @Test
    fun ignoresKeyBytesBeyondTheFirstEight() {
        val plain = hexToBytes("DEADBEEFCAFEBABE")

        val short = des(Cipher.ENCRYPT_MODE, "A1B2C3D4E5F60718", plain)
        val long = des(Cipher.ENCRYPT_MODE, "A1B2C3D4E5F60718FFFFFFFFFFFFFFFF", plain)

        assertArrayEquals("多出来的字节不该影响结果", short, long)
    }

    @Test
    fun hexRoundTripsThroughBytes() {
        val hex = "A5140500112233445566778899AA5A"
        assertEquals(hex, bytesToHex(hexToBytes(hex)))
    }
}
