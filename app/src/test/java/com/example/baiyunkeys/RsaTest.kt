package com.example.baiyunkeys

import com.example.baiyunkeys.core.Hex
import com.example.baiyunkeys.core.Rsa
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.util.Base64
import javax.crypto.Cipher

/**
 * 分块 + 分隔符这套约定是服务端定的，错一点就换不到门禁列表。
 * 测试自己生成一对密钥，用私钥把密文解回去逐字节比对 —— 不碰任何真实公钥或手机号。
 *
 * 格式是 `hex(块1) + 分隔符 + hex(块2) + 分隔符 + …`，**每块后面都有一个**。
 * 之前这里写的是「只在末尾加一个」，和服务端的 strtok 切法不符；
 * web `e3244bf` 和 iOS `c9e6e19` 先后修掉，这组断言跟着改正。
 */
class RsaTest {

    companion object {
        private lateinit var keyPair: KeyPair
        private lateinit var pem: String

        /** 生成 2048 位密钥有点慢，整个类只做一次。 */
        @BeforeClass
        @JvmStatic
        fun generateKey() {
            keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            pem = "-----BEGIN PUBLIC KEY-----\n" +
                Base64.getMimeEncoder(64, byteArrayOf('\n'.code.toByte()))
                    .encodeToString(keyPair.public.encoded) +
                "\n-----END PUBLIC KEY-----\n"
        }
    }

    /** 2048 位密钥，每块密文 256 字节 = 512 个十六进制字符。 */
    private val hexPerChunk = 512

    /** 按分隔符切出每块密文的十六进制。 */
    private fun blocks(encoded: String): List<String> {
        if (encoded.isEmpty()) return emptyList()
        assertTrue("非空输出必须以分隔符结尾", encoded.endsWith(Rsa.SUFFIX))
        return encoded.split(Rsa.SUFFIX).filter { it.isNotEmpty() }
    }

    private fun chunkCount(encoded: String): Int = blocks(encoded).size

    private fun decryptAll(encoded: String): String {
        // 先把所有块的明文字节拼起来再整体解码 —— 分块是按字节切的，
        // 一个多字节字符可能跨在两块之间，逐块 decode 会得到乱码。
        val out = ByteArrayOutputStream()
        for (block in blocks(encoded)) {
            assertEquals("每块密文都该是整块长度", hexPerChunk, block.length)
            val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
            cipher.init(Cipher.DECRYPT_MODE, keyPair.private)
            out.write(cipher.doFinal(Hex.bytesFromHex(block)))
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }

    // ---- 格式 ----

    @Test
    fun appendsSeparatorAfterEveryBlock() {
        val one = Rsa.encrypt("a".repeat(30), pem)
        val three = Rsa.encrypt("a".repeat(61), pem)

        assertTrue(one.endsWith(Rsa.SUFFIX))
        assertTrue(three.endsWith(Rsa.SUFFIX))
        // 关键：三块就要有三个分隔符，不是一个
        assertEquals(1, one.windowed(Rsa.SUFFIX.length).count { it == Rsa.SUFFIX })
        assertEquals(3, three.windowed(Rsa.SUFFIX.length).count { it == Rsa.SUFFIX })
    }

    @Test
    fun separatorIsTheExpectedToken() {
        assertEquals("RSA_STRTOK@@@", Rsa.SUFFIX)
    }

    /** 实际请求里就是这一种载荷，一块装得下。 */
    @Test
    fun encryptsPhonePayloadInOneChunk() {
        val payload = "{\"phone\":\"13800138000\"}"
        val encoded = Rsa.encrypt(payload, pem)

        assertEquals(1, chunkCount(encoded))
        assertEquals(payload, decryptAll(encoded))
        // 单块时「每块后加」和「只末尾加」输出一样 —— 所以这个 bug 一直没暴露
        assertEquals(hexPerChunk + Rsa.SUFFIX.length, encoded.length)
    }

    @Test
    fun splitsAtThirtyBytes() {
        assertEquals(1, chunkCount(Rsa.encrypt("a".repeat(30), pem)))
        assertEquals(2, chunkCount(Rsa.encrypt("a".repeat(31), pem)))
        assertEquals(2, chunkCount(Rsa.encrypt("a".repeat(60), pem)))
        assertEquals(3, chunkCount(Rsa.encrypt("a".repeat(61), pem)))
    }

    @Test
    fun multiChunkRoundTrips() {
        // 90 + 3 = 93 字节，按 30 字节切成 30 / 30 / 30 / 3 共四块
        val long = "0123456789".repeat(9) + "END"
        assertEquals(93, long.toByteArray(Charsets.UTF_8).size)
        assertEquals(4, chunkCount(Rsa.encrypt(long, pem)))
        assertEquals(long, decryptAll(Rsa.encrypt(long, pem)))
    }

    /** 按 UTF-8 字节切块，不是按字符 —— 中文一个字三字节。 */
    @Test
    fun chunksByUtf8BytesNotCharacters() {
        val eleven = "一二三四五六七八九十一"
        assertEquals(33, eleven.toByteArray(Charsets.UTF_8).size)
        assertEquals(2, chunkCount(Rsa.encrypt(eleven, pem)))
        assertEquals(eleven, decryptAll(Rsa.encrypt(eleven, pem)))
    }

    /**
     * 30 字节的切点落在一个汉字中间。服务端是把所有块的字节拼起来再解码的，
     * 所以这样也必须能完整还原 —— 这条是整个分块逻辑最容易写错的地方。
     */
    @Test
    fun survivesSplitInsideMultiByteCharacter() {
        val mixed = "ab" + "一二三四五六七八九十"
        assertEquals(32, mixed.toByteArray(Charsets.UTF_8).size)
        assertEquals(2, chunkCount(Rsa.encrypt(mixed, pem)))
        assertEquals(mixed, decryptAll(Rsa.encrypt(mixed, pem)))
    }

    /** 同一明文两次加密的密文不同 —— PKCS#1 v1.5 每次用新的随机填充。 */
    @Test
    fun producesDifferentCipherTextEachTime() {
        val a = Rsa.encrypt("hello", pem)
        val b = Rsa.encrypt("hello", pem)

        assertTrue(a != b)
        assertEquals("hello", decryptAll(a))
        assertEquals("hello", decryptAll(b))
    }

    /** 空明文一块都没有，所以连分隔符也没有 —— 和 web / iOS 的循环结构一致。 */
    @Test
    fun emptyPlaintextProducesEmptyOutput() {
        assertEquals("", Rsa.encrypt("", pem))
    }

    @Test
    fun outputIsUpperCaseHex() {
        val block = blocks(Rsa.encrypt("hello", pem)).single()
        assertEquals(block.uppercase(), block)
    }

    @Test
    fun parsesPemWithoutHeadersOrNewlines() {
        val bare = Base64.getEncoder().encodeToString(keyPair.public.encoded)
        assertEquals("hello", decryptAll(Rsa.encrypt("hello", bare)))
    }

    @Test
    fun rejectsGarbagePem() {
        assertThrows(Rsa.RsaException::class.java) { Rsa.encrypt("hello", "") }
        assertThrows(Rsa.RsaException::class.java) {
            Rsa.encrypt("hello", "-----BEGIN PUBLIC KEY-----\nbm90IGEga2V5\n-----END PUBLIC KEY-----")
        }
    }
}
