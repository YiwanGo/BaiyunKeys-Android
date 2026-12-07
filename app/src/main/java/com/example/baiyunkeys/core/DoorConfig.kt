package com.example.baiyunkeys.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * 一套门禁参数。`key`（productKey）与 `mac`（macNum）来自官方 App 下发的门禁信息。
 * 对照 iOS `Core/DoorConfig.swift` 与网页 `js/core/store.js` 的 `newDoor()`。
 */
@Serializable
data class DoorConfig(
    val id: String = newDoorId(),
    val name: String = "",
    val mac: String = "",
    val key: String = "",
    val bluetoothName: String = "",
    /**
     * 上次成功连接的设备地址，用于跳过扫描直连。
     *
     * iOS 存的是 CoreBluetooth 给的随机化 UUID（`cachedPeripheralID`），
     * 网页存的是 Web Bluetooth 的 device.id（`cachedDeviceID`）——
     * 安卓这边直接存真实 MAC，可以 `getRemoteDevice(mac)` 免扫描重连。
     * 三者都是本机私有，导出时一律不带。
     */
    @SerialName("cachedDeviceAddress")
    val cachedDeviceAddress: String? = null,
) {
    val displayName: String
        get() = name.trim().ifEmpty { "未命名门禁" }

    /**
     * 参数是否完整。与 iOS / 网页完全一致：MAC、Key 合法且蓝牙名非空。
     * 用于界面上的「参数完整」提示和跨端搬运的判断，别拿它当开锁的闸门。
     */
    val isUsable: Boolean
        get() = Hex.isValidMac(mac) && Hex.isValidKey(key) && bluetoothName.isNotBlank()

    /**
     * 安卓这边实际开得了锁的条件。握手帧只吃 MAC 后 4 字节 + Key，蓝牙名不参与。
     *
     * iOS / 网页把蓝牙名列为必填，是因为它们读不到外设 MAC，扫描阶段只能靠名字认设备；
     * 安卓直接拿得到广播地址，所以名字缺了也能开 —— 除非这个 MAC 本身是由蓝牙名
     * 反推出来的（前两字节是补的 0），那就还得靠名字匹配。[isUsable] 为 false 时
     * 界面要把这层提醒说清楚。
     */
    val canUnlock: Boolean
        get() = Hex.isValidMac(mac) && Hex.isValidKey(key)

    /** 列表展示用的脱敏 MAC，保留头两段和最后一段。 */
    fun maskedMac(hidden: Boolean): String {
        if (!hidden || !Hex.isValidMac(mac)) return mac.ifEmpty { "未填写" }
        val parts = mac.split(":")
        if (parts.size != 6) return mac
        return listOf(parts[0], parts[1], "＊＊", "＊＊", "＊＊", parts[5]).joinToString(":")
    }

    /** 脱敏 Key，保留首尾各 4 位。 */
    fun maskedKey(hidden: Boolean): String {
        if (key.isEmpty()) return "未填写"
        if (!hidden) return key
        return key.take(4) + "＊".repeat(maxOf(0, key.length - 8)) + key.takeLast(4)
    }

    /** 存盘 / 导出前的统一归一化，对照 iOS AppStore.save 与网页 normalizeDoor。 */
    fun normalized(): DoorConfig = copy(
        name = name.trim(),
        mac = Hex.formatMac(mac),
        key = Hex.sanitizeKey(key),
        bluetoothName = bluetoothName.trim().uppercase(),
    )
}

/** `door_` + 8 位小写十六进制，与 iOS 的 `UUID().uuidString.prefix(8).lowercased()` 同形。 */
fun newDoorId(): String = "door_" + UUID.randomUUID().toString().take(8).lowercase()

/**
 * 门禁列表 + 当前选中项。字段名与 iOS `DoorState` 和网页 localStorage 里
 * `baiyun.doors` 的形状一致（`{version, currentID, items}`），以后要互导也不用转换。
 */
@Serializable
data class DoorState(
    val version: Int = 2,
    val currentID: String? = null,
    val items: List<DoorConfig> = emptyList(),
) {
    val current: DoorConfig?
        get() = items.firstOrNull { it.id == currentID } ?: items.firstOrNull()
}
