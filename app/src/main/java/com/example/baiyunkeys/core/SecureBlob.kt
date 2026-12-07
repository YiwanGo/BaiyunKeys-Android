package com.example.baiyunkeys.core

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 用 Android Keystore 里的密钥把一段字节封成 base64 信封。
 * 这是 iOS `Core/Keychain.swift` 的等价物 —— 门禁 Key 等同实体钥匙，
 * 不能明文躺在 DataStore 里。
 *
 * 密钥生成在 Keystore 内部，**永远不出安全硬件**，App 只拿到句柄。
 * 卸载 App 或恢复出厂会连带销毁密钥，届时旧密文再也解不开 —— 这是设计如此，
 * 不是故障。UI 上要提醒用户导出备份。
 *
 * 没用 androidx.security 的 EncryptedSharedPreferences：那个库已经废弃了。
 *
 * 注意这和网页版的「访问码保护」不是一回事：那套用 PBKDF2 从用户输入派生密钥、
 * 格式要和 `vault.js` 互通；这里是无感的本地静态加密，不需要用户输入，也没有那层信封。
 */
object SecureBlob {

    private const val PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "baiyun.doors.v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_LENGTH = 12
    private const val TAG_BITS = 128

    /** 返回 base64(iv ‖ 密文)。 */
    fun seal(plain: ByteArray): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())

        val iv = cipher.iv
        val cipherText = cipher.doFinal(plain)
        return Base64.getEncoder().encodeToString(iv + cipherText)
    }

    /**
     * 解不开就返回 null —— 密钥被系统销毁、数据被截断、换了设备等等。
     * 调用方要把这种情况当成「数据丢了」处理，不能当成空数据静默覆盖。
     */
    fun open(envelope: String): ByteArray? = runCatching {
        val raw = Base64.getDecoder().decode(envelope)
        if (raw.size <= IV_LENGTH) return null

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            secretKey(),
            GCMParameterSpec(TAG_BITS, raw, 0, IV_LENGTH),
        )
        cipher.doFinal(raw, IV_LENGTH, raw.size - IV_LENGTH)
    }.getOrNull()

    /** 取已有密钥，没有就在 Keystore 里生成一把。 */
    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                // 刻意不要求用户认证：开锁必须随手就能开，
                // 「启动时验生物识别」是独立的一层，不绑在存储密钥上。
                .setUserAuthenticationRequired(false)
                .build()
        )
        return generator.generateKey()
    }
}
