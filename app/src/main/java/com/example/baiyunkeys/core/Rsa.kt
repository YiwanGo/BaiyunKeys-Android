package com.example.baiyunkeys.core

import java.security.KeyFactory
import java.security.PublicKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher

/**
 * 「自动获取配置」的 OpenID 通道里，服务端要求手机号这样加密：
 *
 * - 明文按 **30 字节**分块（`{"phone":"..."}` 只有一块，但分块逻辑要保留）；
 * - 每块 RSA/PKCS#1 v1.5 加密，密文转十六进制拼接；
 * - 末尾追加固定串 `RSA_STRTOK@@@` 才是服务端要的 `key` 字段值。
 *
 * 直接用标准库，**不手搓 BigInteger**：网页版当年手搓是因为 Web Crypto 不提供
 * PKCS#1 v1.5 加密，只有 OAEP。安卓有完整实现。
 *
 * 两处细节：
 * - 服务端 `get_rsa_public_key` 下发的是 X.509/SPKI 格式 PEM，Java 的
 *   [X509EncodedKeySpec] 直接吃。iOS 那边要手剥 SPKI 外层是因为
 *   `SecKeyCreateWithData` 只认裸 PKCS#1，不是服务端格式的问题。
 * - **iOS 输出大写十六进制，网页输出小写**，两边都在生产里跑着，
 *   说明服务端不区分大小写。这里跟 iOS 用大写。
 */
object Rsa {

    /**
     * 分隔符，**每一块密文后面都要加一个**，包括最后一块。
     *
     * 名字里的 STRTOK 就是提示：服务端是拿它当 `strtok` 的分隔符去切块的，
     * 不是「结束标记」。只在末尾加一个的话，多块载荷服务端会解不开 ——
     * web 和 iOS 都先踩过这个坑（web `e3244bf` / iOS `c9e6e19` 修的）。
     *
     * 实际用到的载荷 `{"phone":"..."}` 只有一块，两种写法输出一样，
     * 所以这个 bug 在生产里一直没暴露。
     */
    const val SUFFIX = "RSA_STRTOK@@@"

    const val CHUNK_SIZE = 30

    class RsaException(message: String) : Exception(message)

    /** 返回 `hex(块1) + 分隔符 + hex(块2) + 分隔符 + …`。 */
    fun encrypt(plaintext: String, pem: String): String {
        val key = parsePublicKey(pem)
        val maxChunk = maxChunkSize(key)
        if (CHUNK_SIZE > maxChunk) {
            throw RsaException("RSA 公钥太短，装不下 " + CHUNK_SIZE + " 字节明文块")
        }

        val bytes = plaintext.toByteArray(Charsets.UTF_8)
        val out = StringBuilder()
        var index = 0
        while (index < bytes.size) {
            val length = minOf(CHUNK_SIZE, bytes.size - index)
            val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            out.append(Hex.hexFromBytes(cipher.doFinal(bytes, index, length)))
            out.append(SUFFIX)
            index += length
        }
        return out.toString()
    }

    fun parsePublicKey(pem: String): PublicKey {
        val base64 = pem
            .replace(PEM_MARKER, "")
            .filterNot { it.isWhitespace() }
        if (base64.isEmpty()) throw RsaException("官方公钥格式无法解析")

        val der = runCatching { Base64.getDecoder().decode(base64) }.getOrNull()
            ?: throw RsaException("官方公钥格式无法解析")

        return runCatching {
            KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(der))
        }.getOrElse { throw RsaException("无法导入 RSA 公钥") }
    }

    /** PKCS#1 v1.5 的上限是密钥字节数减 11。 */
    private fun maxChunkSize(key: PublicKey): Int {
        val modulusBytes = (key as? RSAPublicKey)?.modulus?.bitLength()?.let { (it + 7) / 8 } ?: 0
        return modulusBytes - 11
    }

    private val PEM_MARKER = Regex("-----[^-]*-----")
}
