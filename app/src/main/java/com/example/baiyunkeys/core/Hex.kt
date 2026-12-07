package com.example.baiyunkeys.core

/**
 * 十六进制 / MAC 工具。逐函数对照 iOS `Core/Hex.swift` 与网页 `js/core/hex.js`，
 * 两边行为一致的地方照搬，不一致的地方以网页版为准（见 [Des] 注释里的说明）。
 */
object Hex {

    private fun Char.isHexChar() = this in '0'..'9' || this in 'A'..'F'

    /** 转大写后只保留十六进制字符。 */
    fun onlyHex(value: String?): String =
        (value ?: "").uppercase().filter { it.isHexChar() }

    /** 去掉非法字符并把奇数长度补成偶数（前补 0）。 */
    fun normalize(hex: String?): String {
        val clean = onlyHex(hex)
        return if (clean.length % 2 == 0) clean else "0$clean"
    }

    fun bytesFromHex(hex: String?): ByteArray {
        val clean = normalize(hex)
        return ByteArray(clean.length / 2) {
            clean.substring(it * 2, it * 2 + 2).toInt(16).toByte()
        }
    }

    fun hexFromBytes(bytes: ByteArray): String =
        bytes.joinToString("") { "%02X".format(it.toInt() and 0xFF) }

    /** 取 [start] 处的一个字节；越界或不是合法十六进制都归零（对齐 hex.js 的 byteAt）。 */
    fun byteAt(text: String?, start: Int): Int {
        val pair = (text ?: "").hexSlice(start, 2)
        if (pair.length != 2 || !pair[0].isHexChar() || !pair[1].isHexChar()) return 0
        return pair.toInt(16)
    }

    /** 每个字符的码点低 8 位转十六进制，用于匹配广播里以 ASCII 出现的蓝牙名。 */
    fun ascii(text: String?): String =
        (text ?: "").map { "%02X".format(it.code and 0xFF) }.joinToString("")

    /** 按字节倒序，用于匹配部分设备反序广播的 MAC。 */
    fun reversedPairs(hex: String?): String {
        val s = hex ?: ""
        val out = StringBuilder()
        var end = s.length
        while (end > 0) {
            out.append(s.substring(maxOf(0, end - 2), end))
            end -= 2
        }
        return out.toString()
    }

    fun sanitizeMacInput(value: String?): String =
        (value ?: "").uppercase().filter { it.isHexChar() || it == ':' }

    fun isValidMac(value: String?): Boolean {
        val parts = (value ?: "").trim().uppercase().split(':')
        if (parts.size != 6) return false
        return parts.all { it.length == 2 && it[0].isHexChar() && it[1].isHexChar() }
    }

    fun sanitizeKey(value: String?): String = onlyHex(value)

    fun isValidKey(value: String?): Boolean {
        val s = sanitizeKey(value)
        return s.length in 16..32 && s.length % 2 == 0
    }

    /** 自动为纯十六进制串补冒号，方便粘贴 `AABBCCDDEEFF` 这类格式。 */
    fun formatMac(value: String?): String {
        val compact = onlyHex(value)
        if (compact.length != 12) return sanitizeMacInput(value)
        return compact.chunked(2).joinToString(":")
    }
}

/**
 * 按十六进制字符位取子串，等价于 JS 的 `hexSlice`：
 * 越界返回空串，长度不够就截到末尾，不抛异常。
 */
fun String.hexSlice(start: Int, length: Int): String {
    if (start < 0 || start >= this.length) return ""
    return substring(start, start + minOf(length, this.length - start))
}
