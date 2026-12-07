package com.example.baiyunkeys

import com.example.baiyunkeys.core.Des
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** 全部用假 Key，不涉及任何真实门禁参数。 */
class DesTest {

    private val key = "A1B2C3D4E5F60718"

    @Test
    fun encryptDecryptRoundTrips() {
        assertEquals(
            "DEADBEEFCAFEBABE",
            Des.decryptHex(key, Des.encryptHex(key, "DEADBEEFCAFEBABE")),
        )
    }

    @Test
    fun cipherTextDiffersFromPlainText() {
        assertNotEquals("DEADBEEFCAFEBABE", Des.encryptHex(key, "DEADBEEFCAFEBABE"))
    }

    /** commKeyFromBody 会丢两块进来，必须支持 8 字节整数倍。 */
    @Test
    fun handlesMultipleBlocks() {
        val plain = "00000000000000005566778899AABBCC"
        val encrypted = Des.encryptHex(key, plain)

        assertEquals(32, encrypted.length)
        assertEquals(plain, Des.decryptHex(key, encrypted))
    }

    @Test
    fun ecbEncryptsEachBlockIndependently() {
        val one = Des.encryptHex(key, "DEADBEEFCAFEBABE")
        val two = Des.encryptHex(key, "DEADBEEFCAFEBABEDEADBEEFCAFEBABE")

        assertEquals(one + one, two)
    }

    @Test
    fun ignoresKeyBytesBeyondTheFirstEight() {
        assertEquals(
            Des.encryptHex(key, "DEADBEEFCAFEBABE"),
            Des.encryptHex(key + "FFFFFFFFFFFFFFFF", "DEADBEEFCAFEBABE"),
        )
    }

    @Test
    fun rejectsEmptyKey() {
        assertThrows(Des.DesException::class.java) { Des.encryptHex("", "DEADBEEFCAFEBABE") }
    }

    @Test
    fun rejectsShortKey() {
        assertThrows(Des.DesException::class.java) { Des.encryptHex("A1B2C3D4", "DEADBEEFCAFEBABE") }
    }

    @Test
    fun rejectsDataThatIsNotWholeBlocks() {
        assertThrows(Des.DesException::class.java) { Des.encryptHex(key, "DEADBEEF") }
    }

    @Test
    fun tryDecryptSwallowsErrors() {
        assertEquals("", Des.tryDecryptHex(key, "DEADBEEF"))
        assertEquals("", Des.tryDecryptHex("", "DEADBEEFCAFEBABE"))
    }
}
