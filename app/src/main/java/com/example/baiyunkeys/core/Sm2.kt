package com.example.baiyunkeys.core

import org.bouncycastle.asn1.gm.GMNamedCurves
import org.bouncycastle.crypto.engines.SM2Engine
import org.bouncycastle.crypto.params.ECDomainParameters
import org.bouncycastle.crypto.params.ECPrivateKeyParameters
import java.math.BigInteger

/**
 * SM2 解密，只做「用自己的私钥解服务器下发的密文」这一件事。
 *
 * **用 BouncyCastle 而不是手写**：iOS 那边手写了五百多行（自己实现大数、SM3、
 * 椭圆曲线），是因为 Swift 没有现成的 SM2 库；安卓有。而且这块密码学
 * 我没有任何办法验证对不对 —— 没有可信的标准向量、没法跟网页 / iOS 的实现对结果、
 * 按钮还永久置灰执行不到。这种情况下用审计过的实现是唯一负责的选择，
 * 跟之前 DES / RSA / PBKDF2 一律走标准库是同一条理由。
 *
 * 密文结构是 **C1C3C2**（和 web 的 sm-crypto `cipherMode = 1`、iOS 的
 * `doDecrypt(cipherMode: 1)` 一致）。
 */
object Sm2 {

    class Sm2Exception(message: String) : Exception(message)

    private const val CURVE_NAME = "sm2p256v1"

    /** 未压缩点的前缀。服务器下发的密文里 C1 不带它，BouncyCastle 要。 */
    private const val UNCOMPRESSED_PREFIX = "04"

    /**
     * @param cipherHex 服务器下发的密文十六进制。
     * @param privateKeyHex 64 个十六进制字符的私钥。
     * @return 明文的十六进制（门禁 key 本身就是十六进制串）。
     * @throws Sm2Exception 私钥格式不对，或者两种前缀形态都解不开。
     */
    fun decryptToHex(cipherHex: String, privateKeyHex: String): String {
        val priv = Hex.onlyHex(privateKeyHex)
        if (priv.length != 64) throw Sm2Exception("SM2 私钥格式不对（应为 64 字符 hex）")

        val cipher = Hex.onlyHex(cipherHex)
        if (cipher.isEmpty()) throw Sm2Exception("密文为空")

        // 先按原样试；解不开再补 04 前缀重试 —— 服务器下发的 C1 不带未压缩点标记，
        // BouncyCastle 的 SM2Engine 要求带。两种都试过还不行才算真失败。
        decrypt(cipher, priv)?.let { return it }
        decrypt(UNCOMPRESSED_PREFIX + cipher, priv)?.let { return it }

        throw Sm2Exception("SM2 解密失败，公钥和私钥可能对不上")
    }

    private fun decrypt(cipherHex: String, privateKeyHex: String): String? = runCatching {
        val spec = GMNamedCurves.getByName(CURVE_NAME)
        val domain = ECDomainParameters(spec.curve, spec.g, spec.n, spec.h)
        val key = ECPrivateKeyParameters(BigInteger(privateKeyHex, 16), domain)

        val engine = SM2Engine(SM2Engine.Mode.C1C3C2)
        engine.init(false, key)

        val bytes = Hex.bytesFromHex(cipherHex)
        Hex.hexFromBytes(engine.processBlock(bytes, 0, bytes.size))
    }.getOrNull()
}
