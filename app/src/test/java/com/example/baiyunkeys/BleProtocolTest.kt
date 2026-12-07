package com.example.baiyunkeys

import com.example.baiyunkeys.core.BleProtocol
import com.example.baiyunkeys.core.Des
import com.example.baiyunkeys.core.Hex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/**
 * 断言逐条取自网页版 test/index.html 的「协议帧构造 / 蓝牙名推 MAC / 协议帧解析 / 时间编码」四组。
 * 全部是假参数：KEY 与 MAC 都是测试页里那套占位值，不涉及任何真实门禁。
 */
class BleProtocolTest {

    private val key = "0123456789ABCDEF"
    private val mac = "AA:BB:CC:DD:EE:FF"
    private val bluetoothName = "BY1234567890"
    private val seed = byteArrayOf(0x11, 0x22, 0x33, 0x44)

    private fun checksumLowByte(frame: ByteArray): Int {
        var total = 0
        for (b in frame) total += (b.toInt() and 0xFF)
        return total and 0xFF
    }

    // ---- 帧构造 ----

    @Test
    fun headerFromMacTakesLastFourBytes() {
        assertEquals("CCDDEEFF", Hex.hexFromBytes(BleProtocol.headerFromMac(mac)))
    }

    @Test
    fun headerFromMacRejectsMalformedInput() {
        assertThrows(BleProtocol.ProtocolException::class.java) {
            BleProtocol.headerFromMac("AA:BB:CC")
        }
    }

    @Test
    fun handshakeFrameIsTwentyBytes() {
        assertEquals(20, BleProtocol.handshakeCommand(seed, BleProtocol.headerFromMac(mac), key).size)
    }

    @Test
    fun handshakeFrameHasFixedSegments() {
        val hex = Hex.hexFromBytes(BleProtocol.handshakeCommand(seed, BleProtocol.headerFromMac(mac), key))

        assertEquals("A51405", hex.substring(0, 6))
        assertEquals("CCDDEEFF", hex.substring(6, 14))
        assertEquals("000107", hex.substring(14, 20))
        assertEquals("5A", hex.substring(38, 40))
    }

    /** 核心不变式：写完校验位之后，整帧字节和的低 8 位恒等于 0xFF。 */
    @Test
    fun handshakeChecksumIsSelfConsistent() {
        val frame = BleProtocol.handshakeCommand(seed, BleProtocol.headerFromMac(mac), key)
        assertEquals(0xFF, checksumLowByte(frame))
    }

    /**
     * 校验块 = [和的低字节, 和的高字节, 随机数 x4, 00, 00]，
     * 和 = Σ随机数 + ΣKey 字节 = 170 + 960 = 1130 = 0x046A。
     * 这个 6A04 是手算出来的，用来钉住求和与字节序，不是自洽断言。
     */
    @Test
    fun handshakePayloadEncryptsSumThenSeed() {
        val hex = Hex.hexFromBytes(BleProtocol.handshakeCommand(seed, BleProtocol.headerFromMac(mac), key))
        assertEquals(Des.encryptHex(key, "6A04112233440000"), hex.substring(20, 36))
    }

    @Test
    fun handshakeRejectsWrongHeaderSize() {
        assertThrows(BleProtocol.ProtocolException::class.java) {
            BleProtocol.handshakeCommand(seed, byteArrayOf(0x01, 0x02), key)
        }
    }

    @Test
    fun deviceIdPartsTakesCharsFourToEleven() {
        assertEquals("23456789", Hex.hexFromBytes(BleProtocol.deviceIdParts(bluetoothName)))
    }

    @Test
    fun deviceIdPartsRejectsShortName() {
        assertThrows(BleProtocol.ProtocolException::class.java) {
            BleProtocol.deviceIdParts("BY123")
        }
    }

    @Test
    fun commKeyFrameIsTwentyTwoBytesAndSelfConsistent() {
        val frame = BleProtocol.commKeyCommand(seed, bluetoothName, key)

        assertEquals(22, frame.size)
        assertEquals("A51601", Hex.hexFromBytes(frame).substring(0, 6))
        assertEquals(0xFF, checksumLowByte(frame))
    }

    @Test
    fun timeSyncFrameIsTwentyTwoBytesAndSelfConsistent() {
        val timeBytes = Hex.bytesFromHex(BleProtocol.timeHex(LocalDateTime.of(2026, 9, 11, 7, 5, 3)))
        val frame = BleProtocol.timeSyncCommand(timeBytes, bluetoothName, key)

        assertEquals(22, frame.size)
        assertEquals("A51601", Hex.hexFromBytes(frame).substring(0, 6))
        assertEquals(0xFF, checksumLowByte(frame))
    }

    // ---- 蓝牙名推 MAC ----

    @Test
    fun derivesMacFromBluetoothName() {
        assertEquals("00:04:4C:49:05:6B", BleProtocol.macFromBluetoothName("BY44C49056B"))
        assertEquals("00:0E:27:CF:BF:5F", BleProtocol.macFromBluetoothName("BYE27CFBF5F"))
    }

    @Test
    fun deriveMacIgnoresCase() {
        assertEquals("00:0E:27:CF:BF:5F", BleProtocol.macFromBluetoothName("bye27cfbf5f"))
    }

    @Test
    fun deriveMacReturnsNullOnUnusableInput() {
        assertNull(BleProtocol.macFromBluetoothName("BY123"))
        assertNull(BleProtocol.macFromBluetoothName(""))
        assertNull(BleProtocol.macFromBluetoothName(null))
        assertNull(BleProtocol.macFromBluetoothName("BYXZZZZZZZZ"))
    }

    /** 握手帧只吃 MAC 的后 4 字节，推出来的 MAC 和真 MAC 必须产出一模一样的帧。 */
    @Test
    fun derivedMacProducesIdenticalHandshake() {
        val realMac = "A9:FE:27:CF:BF:5F"
        val derived = BleProtocol.macFromBluetoothName("BYE27CFBF5F")!!
        val otherSeed = byteArrayOf(0xDE.toByte(), 0xAD.toByte(), 0xBE.toByte(), 0xEF.toByte())

        assertEquals(
            Hex.hexFromBytes(BleProtocol.handshakeCommand(otherSeed, BleProtocol.headerFromMac(realMac), key)),
            Hex.hexFromBytes(BleProtocol.handshakeCommand(otherSeed, BleProtocol.headerFromMac(derived), key)),
        )
    }

    @Test
    fun leadingMacBytesDoNotAffectHandshake() {
        val otherSeed = byteArrayOf(0xDE.toByte(), 0xAD.toByte(), 0xBE.toByte(), 0xEF.toByte())

        assertEquals(
            Hex.hexFromBytes(BleProtocol.handshakeCommand(otherSeed, BleProtocol.headerFromMac("A9:FE:27:CF:BF:5F"), key)),
            Hex.hexFromBytes(BleProtocol.handshakeCommand(otherSeed, BleProtocol.headerFromMac("00:00:27:CF:BF:5F"), key)),
        )
    }

    // ---- 报文解析 ----

    private fun receipt(plain: String) = "00000000000000000000" + Des.encryptHex(key, plain)

    @Test
    fun openResultTreatsZeroZeroAsSuccess() {
        val result = BleProtocol.openResult(receipt("AABB00CCDDEEFF11"), key)

        assertEquals("00", result.code)
        assertTrue(result.isSuccess)
    }

    @Test
    fun openResultTreatsZeroTwoAsSuccess() {
        assertTrue(BleProtocol.openResult(receipt("AABB02CCDDEEFF11"), key).isSuccess)
    }

    @Test
    fun openResultTreatsOtherCodesAsFailure() {
        val result = BleProtocol.openResult(receipt("AABB09CCDDEEFF11"), key)

        assertEquals("09", result.code)
        assertFalse(result.isSuccess)
    }

    @Test
    fun openResultRejectsShortFrame() {
        assertEquals("FF", BleProtocol.openResult("A5140", key).code)
    }

    @Test
    fun commKeyFromBodyTakesSecondBlock() {
        val session = "FEDCBA9876543210"
        val body = Des.encryptHex(key, "0000000000000000$session")

        assertEquals(session, BleProtocol.commKeyFromBody(body, key))
    }

    // ---- 时间编码 ----

    @Test
    fun timeHexIsBcdWithWeekday() {
        // 2026-09-11 07:05:03 是星期五，协议里星期五 = 05
        assertEquals("26091107050305", BleProtocol.timeHex(LocalDateTime.of(2026, 9, 11, 7, 5, 3)))
    }
}
