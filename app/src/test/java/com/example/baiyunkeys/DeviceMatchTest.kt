package com.example.baiyunkeys

import com.example.baiyunkeys.core.DoorConfig
import com.example.baiyunkeys.core.Hex
import com.example.baiyunkeys.core.matchesDoor
import com.example.baiyunkeys.core.resolvedRealMac
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 设备匹配的边界。这段逻辑错了的表现是「扫不到门锁」，在真机上极难定位，
 * 所以在这里钉死。参数全是假的。
 */
class DeviceMatchTest {

    private val door = DoorConfig(
        name = "测试门禁",
        mac = "AA:BB:CC:DD:EE:FF",
        key = "0123456789ABCDEF",
        bluetoothName = "BY44C49056B",
    )

    private fun match(
        address: String = "11:22:33:44:55:66",
        name: String = "OTHER",
        manufacturer: List<String> = emptyList(),
        target: DoorConfig = door,
    ) = matchesDoor(address, name, manufacturer, target)

    @Test
    fun matchesOnExactAddress() {
        assertTrue(match(address = "AA:BB:CC:DD:EE:FF"))
    }

    @Test
    fun addressMatchIgnoresCase() {
        assertTrue(match(address = "aa:bb:cc:dd:ee:ff"))
    }

    @Test
    fun matchesOnAdvertisedName() {
        assertTrue(match(name = "BY44C49056B"))
        assertTrue(match(name = "by44c49056b"))
    }

    @Test
    fun matchesOnMacInsideManufacturerData() {
        assertTrue(match(manufacturer = listOf("FFFFAABBCCDDEEFF00")))
    }

    /** 部分设备把 MAC 反序放进广播，iOS 也做了这层兜底。 */
    @Test
    fun matchesOnReversedMacInsideManufacturerData() {
        assertTrue(match(manufacturer = listOf("FFFF" + Hex.reversedPairs("AABBCCDDEEFF") + "00")))
    }

    @Test
    fun matchesOnAsciiNameInsideManufacturerData() {
        assertTrue(match(manufacturer = listOf("FFFF" + Hex.ascii("BY44C49056B") + "00")))
    }

    @Test
    fun rejectsUnrelatedDevice() {
        assertFalse(match(manufacturer = listOf("0102030405060708")))
    }

    /**
     * 关键边界：Hex.ascii("") 是空串，而任何字符串都 contains 空串。
     * 如果不挡住空蓝牙名，任何一台带厂商数据的设备都会被当成门锁。
     */
    @Test
    fun emptyBluetoothNameDoesNotMatchEverything() {
        val noName = door.copy(bluetoothName = "")
        assertFalse(match(manufacturer = listOf("0102030405060708"), target = noName))
    }

    /** 同理：MAC 为空时也不能靠空串误命中。 */
    @Test
    fun emptyMacDoesNotMatchEverything() {
        val bare = DoorConfig(mac = "", key = "0123456789ABCDEF", bluetoothName = "")
        assertFalse(match(manufacturer = listOf("0102030405060708"), target = bare))
    }

    /** 由蓝牙名反推的 MAC 前两字节是补的 0，跟真实广播地址对不上，只能靠名字命中。 */
    @Test
    fun derivedMacFallsBackToNameMatching() {
        val derived = DoorConfig(
            mac = "00:04:4C:49:05:6B",
            key = "0123456789ABCDEF",
            bluetoothName = "BY44C49056B",
        )
        assertFalse(match(address = "A9:FE:4C:49:05:6B", target = derived))
        assertTrue(match(address = "A9:FE:4C:49:05:6B", name = "BY44C49056B", target = derived))
    }

    @Test
    fun canUnlockNeedsMacAndKeyOnly() {
        assertTrue(door.canUnlock)
        assertFalse(door.copy(mac = "").canUnlock)
        assertFalse(door.copy(key = "").canUnlock)
        assertFalse(door.copy(key = "0123").canUnlock)
        // 蓝牙名在安卓上不挡开锁
        assertTrue(door.copy(bluetoothName = "").canUnlock)
    }

    /** isUsable 跟 iOS / 网页保持一致：蓝牙名是必填项。 */
    @Test
    fun isUsableStillRequiresBluetoothName() {
        assertTrue(door.isUsable)
        assertFalse(door.copy(bluetoothName = "").isUsable)
    }

    @Test
    fun displayNameFallsBackWhenBlank() {
        assertEquals("测试门禁", door.displayName)
        assertEquals("未命名门禁", door.copy(name = "   ").displayName)
    }

    // ---- 占位 MAC 补位 ----

    /** BY44C49056B 推出来的占位 MAC 是 00:04:4C:49:05:6B。 */
    private val placeholderDoor = door.copy(mac = "00:04:4C:49:05:6B")

    @Test
    fun resolvesPlaceholderMacWithRealAddress() {
        assertEquals("14:14:4C:49:05:6B", resolvedRealMac(placeholderDoor, "14:14:4C:49:05:6B"))
    }

    @Test
    fun keepsRealMacUnchanged() {
        assertNull(resolvedRealMac(door, "14:14:4C:49:05:6B"))
    }

    @Test
    fun rejectsAddressWithDifferentTail() {
        assertNull(resolvedRealMac(placeholderDoor, "14:14:AA:BB:CC:DD"))
    }

    @Test
    fun rejectsBlankOrInvalidAddress() {
        assertNull(resolvedRealMac(placeholderDoor, null))
        assertNull(resolvedRealMac(placeholderDoor, ""))
        assertNull(resolvedRealMac(placeholderDoor, "14:14:4C:49:05"))
    }
}
