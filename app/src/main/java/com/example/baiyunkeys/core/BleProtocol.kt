package com.example.baiyunkeys.core

import java.time.LocalDateTime

/**
 * 门锁私有协议的帧构造与解析。逐字节对照 iOS `Core/BLEProtocol.swift`
 * 与网页 `js/core/ble-protocol.js`，两边一致。
 *
 * 开锁实际只走「握手」这一步：发 [handshakeCommand]，收到 `A5 ?? 04 …` 且长度
 * 大于 12 字节，门就开了。[commKeyCommand] / [timeSyncCommand] / [timeHex]
 * 在 iOS 和网页里都**没有任何调用点**，这里一并移植只为三端对齐。
 */
object BleProtocol {

    class ProtocolException(message: String) : Exception(message)

    data class OpenResult(val code: String, val message: String) {
        val isSuccess: Boolean get() = code == "00" || code == "02"
    }

    // ---- 设备标识 ----

    /** 从蓝牙名称的第 4~11 位解析出 4 字节设备标识。 */
    fun deviceIdParts(bluetoothName: String?): ByteArray {
        val clean = alphanumeric(bluetoothName)
        if (clean.length < 11) throw ProtocolException("蓝牙名称格式不合法，无法解析设备标识")
        return byteArrayOf(
            Hex.byteAt(clean, 3).toByte(),
            Hex.byteAt(clean, 5).toByte(),
            Hex.byteAt(clean, 7).toByte(),
            Hex.byteAt(clean, 9).toByte(),
        )
    }

    /** 取 MAC 的后 4 个字节作为帧头标识。 */
    fun headerFromMac(mac: String?): ByteArray {
        val compact = Hex.onlyHex(mac)
        if (compact.length != 12) throw ProtocolException("MAC 地址格式不合法，无法生成握手标识")
        return Hex.bytesFromHex(compact).copyOfRange(2, 6)
    }

    /**
     * 由蓝牙名称推出一个「够用」的 MAC。握手帧只吃 MAC 的后 4 字节，
     * 而蓝牙名的第 4~11 位正好是这 4 字节；前 2 字节填什么都不影响开锁，
     * 这里补 0 占位。
     */
    fun macFromBluetoothName(name: String?): String? {
        val clean = alphanumeric(name)
        if (clean.length < 11) return null

        val tail = clean.substring(3, 11)
        if (!tail.all { it in '0'..'9' || it in 'A'..'F' }) return null

        val nibbleChar = clean[2]
        val nibble = if (nibbleChar in '0'..'9' || nibbleChar in 'A'..'F') nibbleChar else '0'
        return Hex.formatMac("000$nibble$tail")
    }

    // ---- 指令构造 ----

    /** 握手指令：`A5 14 05 | MAC 后 4 字节 | 00 01 07 | DES(校验块) | 校验和 5A`，共 20 字节。 */
    fun handshakeCommand(random: ByteArray, header: ByteArray, productKey: String): ByteArray {
        if (header.size != 4) throw ProtocolException("握手指令头部需提供 4 个字节")

        val total = sum(random) + sum(Hex.bytesFromHex(Hex.normalize(productKey)))
        val block = byteArrayOf(
            (total and 0xFF).toByte(), ((total shr 8) and 0xFF).toByte(),
            at(random, 0), at(random, 1), at(random, 2), at(random, 3),
            0x00, 0x00,
        )
        val encrypted = Hex.bytesFromHex(Des.encryptHex(productKey, Hex.hexFromBytes(block)))

        return sealed(
            byteArrayOf(0xA5.toByte(), 0x14, 0x05) + header +
                byteArrayOf(0x00, 0x01, 0x07) + encrypted + byteArrayOf(0x00, 0x5A)
        )
    }

    /** 通讯密钥协商指令（type = 0x09）。 */
    fun commKeyCommand(random: ByteArray, bluetoothName: String, productKey: String): ByteArray {
        val ids = deviceIdParts(bluetoothName)
        val pivot = byteArrayOf(at(random, 0), at(random, 1), at(random, 2), at(random, 3), 0, 0, 0, 0)
        val encrypted = Hex.bytesFromHex(Des.encryptHex(productKey, Hex.hexFromBytes(pivot)))
        return payloadFrame(ids, ids + byteArrayOf(0x00, 0x00) + random, 0x09, encrypted)
    }

    /** 时间同步指令（type = 0x06），用协商出的会话密钥加密。 */
    fun timeSyncCommand(timeBytes: ByteArray, bluetoothName: String, sessionKey: String): ByteArray {
        val ids = deviceIdParts(bluetoothName)
        val padded = ByteArray(8)
        timeBytes.copyInto(padded, 0, 0, minOf(8, timeBytes.size))
        val encrypted = Hex.bytesFromHex(Des.encryptHex(sessionKey, Hex.hexFromBytes(padded)))
        return payloadFrame(ids, ids + byteArrayOf(0x00, 0x00) + timeBytes, 0x06, encrypted)
    }

    /** BCD 编码的时间：年 月 日 时 分 秒 星期（星期日为 0）。 */
    fun timeHex(now: LocalDateTime = LocalDateTime.now()): String {
        val year = now.year - 2000
        val yearByte = (((year / 10) shl 4) or (year % 10)) and 0xFF
        // java.time 里周一=1…周日=7，协议里周日=0
        val weekday = now.dayOfWeek.value % 7

        return "%02X".format(yearByte) +
            "%02d".format(now.monthValue) +
            "%02d".format(now.dayOfMonth) +
            "%02d".format(now.hour) +
            "%02d".format(now.minute) +
            "%02d".format(now.second) +
            "%02d".format(weekday)
    }

    // ---- 报文解析 ----

    /** 从设备下发的密钥片段中还原会话密钥，取解密结果的第二块。 */
    fun commKeyFromBody(bodyHex: String, productKey: String): String {
        val decrypted = Des.tryDecryptHex(productKey, bodyHex)
        if (decrypted.length < 32) return ""
        return decrypted.hexSlice(16, 16).uppercase()
    }

    fun decryptBody(bodyHex: String, sessionKey: String): String =
        Des.tryDecryptHex(sessionKey, bodyHex)

    /** 解析开锁回执。 */
    fun openResult(frameHex: String, productKey: String): OpenResult {
        val clean = Hex.normalize(frameHex)
        if (clean.length < 36) {
            return OpenResult("FF", "数据长度不足，无法解析回执")
        }

        val decrypted = Des.tryDecryptHex(productKey, clean.hexSlice(20, 16))
        if (decrypted.length != 16) {
            return OpenResult("FF", "回执解密失败")
        }

        return when (val code = decrypted.hexSlice(4, 2)) {
            "00" -> OpenResult(code, "开门成功")
            "02" -> OpenResult(code, "门已打开")
            else -> OpenResult(code, "开门失败，密码无效")
        }
    }

    // ---- 私有 ----

    /** 大写并只保留数字和字母（注意是 A~Z 全部字母，不止 A~F）。 */
    private fun alphanumeric(value: String?): String =
        (value ?: "").uppercase().filter { it in '0'..'9' || it in 'A'..'Z' }

    private fun sum(bytes: ByteArray): Int {
        var total = 0
        for (b in bytes) total += (b.toInt() and 0xFF)
        return total
    }

    private fun at(bytes: ByteArray, index: Int): Byte =
        if (index in bytes.indices) bytes[index] else 0

    /** 带 sum / xor 校验位的通用负载帧，共 22 字节。 */
    private fun payloadFrame(ids: ByteArray, body: ByteArray, type: Byte, encrypted: ByteArray): ByteArray {
        val sumBody = (sum(body) and 0xFF).toByte()
        var xorBody = at(body, 0)
        for (i in 1 until body.size) {
            xorBody = (xorBody.toInt() xor body[i].toInt()).toByte()
        }

        return sealed(
            byteArrayOf(0xA5.toByte(), 0x16, 0x01) + ids +
                byteArrayOf(0x00, 0x00, sumBody, xorBody, type) + encrypted + byteArrayOf(0x00, 0x5A)
        )
    }

    /**
     * 写入末位校验和：整帧字节和的反码。
     * 不变式——写完之后**整帧字节和的低 8 位恒等于 0xFF**，单测就钉这一条。
     */
    private fun sealed(frame: ByteArray): ByteArray {
        frame[frame.size - 2] = (sum(frame).inv() and 0xFF).toByte()
        return frame
    }
}
