package com.example.baiyunkeys

import com.example.baiyunkeys.core.Activation
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 明文 / 密文的判别。这一条错了的后果很具体：
 * 把明文当密文会去解密然后整条被丢掉，把密文当明文会存一个用不了的门禁 key。
 *
 * 判据和 web `isPlainKey` / iOS `Activation.isPlainKey` 一致。
 */
class ActivationTest {

    @Test
    fun treatsSixteenToThirtyTwoHexAsPlainKey() {
        assertTrue(Activation.isPlainKey("0123456789ABCDEF"))
        assertTrue(Activation.isPlainKey("0123456789ABCDEF01234567"))
        assertTrue(Activation.isPlainKey("0123456789ABCDEF0123456789ABCDEF"))
    }

    @Test
    fun rejectsTooShortOrTooLong() {
        assertFalse(Activation.isPlainKey("0123456789ABCD"))
        assertFalse(Activation.isPlainKey("0123456789ABCDEF0123456789ABCDEF01"))
        assertFalse(Activation.isPlainKey(""))
    }

    @Test
    fun rejectsOddLength() {
        assertFalse(Activation.isPlainKey("0123456789ABCDEF0"))
    }

    /** 服务器下发的密文远长于 32 位，不会被误判成明文。 */
    @Test
    fun treatsCipherTextAsEncrypted() {
        // C1(64) + C3(32) + C2(16) = 112 字节 = 224 个十六进制字符
        val cipher = "AB".repeat(112)
        assertFalse(Activation.isPlainKey(cipher))
    }

    /** 判别只看十六进制字符，分隔符和大小写都不影响。 */
    @Test
    fun ignoresSeparatorsAndCase() {
        assertTrue(Activation.isPlainKey("0123456789abcdef"))
        assertTrue(Activation.isPlainKey("01:23:45:67:89:AB:CD:EF"))
        assertTrue(Activation.isPlainKey(" 0123456789ABCDEF "))
    }
}
