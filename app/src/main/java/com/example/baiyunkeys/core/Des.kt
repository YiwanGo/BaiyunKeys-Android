package com.example.baiyunkeys.core

import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * DES/ECB/NoPadding。密钥固定取门禁 Key 的**前 8 字节**。
 *
 * 直接用标准库，不手搓：网页版当年手写 DES 是被浏览器 API 限制，
 * 安卓有完整实现，而且网页那套 PC1/PC2/IP/FP/E/P/SBOX 就是教科书 DES，
 * 标准库必然等价。
 *
 * **一处 iOS 与网页不一致，这里跟网页**：
 * iOS 的 `DES.decryptBlock` 限死输入必须是 16 个十六进制字符（单块），
 * 但 `BLEProtocol.commKey(fromBody:)` 传进去的是 32 个字符（两块）——
 * 也就是说 iOS 上通讯密钥协商其实**永远返回空串**，那条日志从来没真正打印过。
 * 因为开锁在握手回执那步就结束了，这个 bug 不影响开门，所以一直没被发现。
 * 网页版的 `des.js` 支持 8 字节整数倍，是对的，这里按网页来。
 */
object Des {

    class DesException(message: String) : Exception(message)

    fun encryptHex(keyHex: String, dataHex: String): String =
        crypt(Cipher.ENCRYPT_MODE, keyHex, dataHex)

    fun decryptHex(keyHex: String, dataHex: String): String =
        crypt(Cipher.DECRYPT_MODE, keyHex, dataHex)

    /** 解不开就返回空串，调用方按空串处理。对应 js 的 `tryDecryptHex`。 */
    fun tryDecryptHex(keyHex: String, dataHex: String): String =
        runCatching { decryptHex(keyHex, dataHex) }.getOrDefault("")

    private fun normalizedKey(keyHex: String): ByteArray {
        val clean = Hex.onlyHex(keyHex)
        if (clean.isEmpty()) throw DesException("缺少 DES 密钥")
        if (clean.length < 16) throw DesException("密钥长度不足 8 字节")
        return Hex.bytesFromHex(clean.substring(0, 16))
    }

    private fun crypt(mode: Int, keyHex: String, dataHex: String): String {
        val key = normalizedKey(keyHex)
        val clean = Hex.onlyHex(dataHex)
        if (clean.isEmpty() || clean.length % 16 != 0) {
            throw DesException("DES 数据必须是 8 字节的整数倍（16 个十六进制字符一组）")
        }

        val cipher = Cipher.getInstance("DES/ECB/NoPadding")
        cipher.init(mode, SecretKeySpec(key, "DES"))
        return Hex.hexFromBytes(cipher.doFinal(Hex.bytesFromHex(clean)))
    }
}
