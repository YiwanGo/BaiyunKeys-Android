package com.example.baiyunkeys

import com.example.baiyunkeys.core.Hex
import com.example.baiyunkeys.core.Sm2
import org.bouncycastle.asn1.gm.GMNamedCurves
import org.bouncycastle.crypto.engines.SM2Engine
import org.bouncycastle.crypto.generators.ECKeyPairGenerator
import org.bouncycastle.crypto.params.ECDomainParameters
import org.bouncycastle.crypto.params.ECKeyGenerationParameters
import org.bouncycastle.crypto.params.ECPrivateKeyParameters
import org.bouncycastle.crypto.params.ECPublicKeyParameters
import org.bouncycastle.crypto.params.ParametersWithRandom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

/**
 * SM2 解密的胶水层。
 *
 * 密码学本身是 BouncyCastle 的，不需要我验；这里验的是**我接线接对没有**：
 * C1C3C2 模式选对了吗、服务器那种不带 04 前缀的密文能不能解、
 * 私钥格式校验有没有漏。做法是用 BC 自己加密，再用生产代码解回来。
 *
 * 密钥都是测试里现生成的，不涉及任何真实门禁。
 */
class Sm2Test {

    private val spec = GMNamedCurves.getByName("sm2p256v1")
    private val domain = ECDomainParameters(spec.curve, spec.g, spec.n, spec.h)

    /** @return (公钥 hex，带 04 前缀) to (私钥 hex，64 位) */
    private fun generateKeyPair(): Pair<String, String> {
        val generator = ECKeyPairGenerator()
        generator.init(ECKeyGenerationParameters(domain, SecureRandom()))
        val pair = generator.generateKeyPair()

        // 不能写 pair.public / pair.private —— public 和 private 是 Kotlin 硬关键字，
        // 这里显式调 Java getter
        val publicHex = Hex.hexFromBytes(
            (pair.getPublic() as ECPublicKeyParameters).q.getEncoded(false)
        )
        val privateHex = (pair.getPrivate() as ECPrivateKeyParameters).d
            .toString(16)
            .padStart(64, '0')
            .uppercase()
        return publicHex to privateHex
    }

    /** 用 BC 加密，产出带 04 前缀的标准 C1C3C2 密文。 */
    private fun encrypt(plainHex: String, publicHex: String): String {
        val point = spec.curve.decodePoint(Hex.bytesFromHex(publicHex))
        val engine = SM2Engine(SM2Engine.Mode.C1C3C2)
        engine.init(true, ParametersWithRandom(ECPublicKeyParameters(point, domain), SecureRandom()))

        val data = Hex.bytesFromHex(plainHex)
        return Hex.hexFromBytes(engine.processBlock(data, 0, data.size))
    }

    /** 门禁 key 就是这个长度，拿它当明文最贴近实际。 */
    private val doorKey = "0123456789ABCDEF"

    @Test
    fun generatedPublicKeyLooksLikeTheServerExpects() {
        val (publicHex, privateHex) = generateKeyPair()

        assertEquals(130, publicHex.length)
        assertTrue(publicHex.startsWith("04"))
        assertEquals(64, privateHex.length)
    }

    @Test
    fun decryptsStandardCipherText() {
        val (publicHex, privateHex) = generateKeyPair()
        val cipher = encrypt(doorKey, publicHex)

        assertEquals(doorKey, Sm2.decryptToHex(cipher, privateHex))
    }

    /**
     * 服务器下发的 C1 不带未压缩点标记 04，BouncyCastle 要。
     * 这条就是在验那个 fallback —— 把 04 剥掉再解，必须也能解开。
     */
    @Test
    fun decryptsCipherTextWithoutUncompressedPrefix() {
        val (publicHex, privateHex) = generateKeyPair()
        val cipher = encrypt(doorKey, publicHex)

        assertTrue("BC 产出的密文应以 04 开头", cipher.startsWith("04"))
        val stripped = cipher.removePrefix("04")

        assertEquals(doorKey, Sm2.decryptToHex(stripped, privateHex))
    }

    @Test
    fun acceptsLowerCaseAndSpacedPrivateKey() {
        val (publicHex, privateHex) = generateKeyPair()
        val cipher = encrypt(doorKey, publicHex)
        val messy = privateHex.lowercase().chunked(8).joinToString(" ")

        assertEquals(doorKey, Sm2.decryptToHex(cipher, messy))
    }

    @Test
    fun wrongPrivateKeyFails() {
        val (publicHex, _) = generateKeyPair()
        val (_, otherPrivate) = generateKeyPair()
        val cipher = encrypt(doorKey, publicHex)

        assertThrows(Sm2.Sm2Exception::class.java) {
            Sm2.decryptToHex(cipher, otherPrivate)
        }
    }

    @Test
    fun rejectsMalformedPrivateKey() {
        assertThrows(Sm2.Sm2Exception::class.java) { Sm2.decryptToHex("AABB", "") }
        assertThrows(Sm2.Sm2Exception::class.java) { Sm2.decryptToHex("AABB", "0123") }
    }

    @Test
    fun rejectsEmptyCipherText() {
        val (_, privateHex) = generateKeyPair()
        assertThrows(Sm2.Sm2Exception::class.java) { Sm2.decryptToHex("", privateHex) }
        assertThrows(Sm2.Sm2Exception::class.java) { Sm2.decryptToHex("not hex at all", privateHex) }
    }

    @Test
    fun cipherTextDiffersEachTime() {
        val (publicHex, privateHex) = generateKeyPair()
        val first = encrypt(doorKey, publicHex)
        val second = encrypt(doorKey, publicHex)

        assertNotEquals(first, second)
        assertEquals(doorKey, Sm2.decryptToHex(first, privateHex))
        assertEquals(doorKey, Sm2.decryptToHex(second, privateHex))
    }

    /** 长一点的明文也要能解，密文长度随明文增长。 */
    @Test
    fun decryptsLongerPlainText() {
        val (publicHex, privateHex) = generateKeyPair()
        val long = "0123456789ABCDEF".repeat(4)
        val cipher = encrypt(long, publicHex)

        assertEquals(long, Sm2.decryptToHex(cipher, privateHex))
    }
}
