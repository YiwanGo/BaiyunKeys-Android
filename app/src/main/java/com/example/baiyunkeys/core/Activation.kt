package com.example.baiyunkeys.core

/**
 * 「手机号 + OpenID + SM2」自动获取：换 token → 送公钥握手 → 拉门禁列表 → 本地按需解密。
 * 对照 web `js/core/activation.js` 与 iOS `Core/Activation.swift`。
 *
 * 服务器按 RSA payload 是否带 xx 字段决定返明文还是密文，两种都兼容：
 * 明文直接当门禁 key 用，密文才走 SM2 解。
 *
 * **这条通道目前用不上**：那个 xx 字段还没扒出来，只传 phone 的话服务器返的是明文，
 * 和老的 OpenID 方式完全等效。所以界面上这个方式的「获取门禁」按钮是永久置灰的，
 * 代码先放着，等字段确认了再放开。
 */
object Activation {

    class ActivationException(message: String) : Exception(message)

    /**
     * 判断服务器返回的 productKey 是明文（可直接用）还是密文（需要 SM2 解）。
     * 判据和 web / iOS 一致：16~32 位偶数长度十六进制就是明文。
     */
    fun isPlainKey(hex: String): Boolean {
        val clean = Hex.onlyHex(hex)
        return clean.length in 16..32 && clean.length % 2 == 0
    }

    /**
     * 一次性走完整套流程。
     *
     * @param decrypt SM2 解密函数，签名 `(密文 hex, 私钥 hex) -> 明文 hex`。
     *   传 null 时遇到密文条目会跳过 —— 和 iOS 的 `Sm2DecryptHook` 一样做成可注入的，
     *   好处是这一层不依赖任何密码学实现，能单独测。
     */
    suspend fun fetchDecryptedGuards(
        phone: String,
        openId: String,
        smPublicKey: String,
        smPrivateKey: String,
        decrypt: ((String, String) -> String)? = { cipher, key -> Sm2.decryptToHex(cipher, key) },
    ): List<DoorConfig> {
        val publicKey = smPublicKey.trim()
        val privateKey = Hex.onlyHex(smPrivateKey).lowercase()

        if (publicKey.length != 130 || !publicKey.startsWith("04")) {
            throw ActivationException("SM2 公钥格式不对（应为 130 字符 hex，04 开头）")
        }
        if (privateKey.length != 64) {
            throw ActivationException("SM2 私钥格式不对（应为 64 字符 hex）")
        }

        val accessToken = BaiyunApi.checkState(openId)
        // login_token 永远传空串，返回的也不保存 —— 服务器不要求我们带上次的
        BaiyunApi.goHomeServiceLogin(
            openId = openId,
            loginToken = "",
            smPublicKey = publicKey,
            accessToken = accessToken,
        )

        val encrypted = BaiyunApi.encryptedEntranceGuards(phone, accessToken)

        val results = ArrayList<DoorConfig>()
        var encryptedCount = 0

        for (item in encrypted) {
            // 明文：直接当门禁 key 用，SM2 用不上
            if (isPlainKey(item.encryptedKey)) {
                results.add(item.toDoorConfig(Hex.sanitizeKey(item.encryptedKey)))
                continue
            }

            // 密文：走 SM2 解密。单条失败先忽略，最后再整体判断
            val decryptFn = decrypt ?: continue
            encryptedCount += 1
            val key = runCatching { Hex.sanitizeKey(decryptFn(item.encryptedKey, privateKey)) }
                .getOrNull()
            if (key.isNullOrEmpty()) continue
            results.add(item.toDoorConfig(key))
        }

        if (encrypted.isNotEmpty() && results.isEmpty()) {
            throw ActivationException(
                if (encryptedCount > 0) "全部密文解密失败，公钥和私钥可能对不上"
                else "获取失败，服务器未返回任何可用门禁"
            )
        }
        return results
    }
}
