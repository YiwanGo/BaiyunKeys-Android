package com.example.baiyunkeys.core

/**
 * 判断一条蓝牙广播是不是目标门锁。
 *
 * 抽成不依赖任何 Android 类的纯函数是为了能单测 —— 这段逻辑最容易写错，
 * 而它一错的表现是「扫不到门锁」，在真机上很难定位。
 *
 * 判据按可靠度排：
 * 1. 广播地址等于门禁 MAC —— 安卓独有，iOS 读不到外设 MAC 所以没这条；
 * 2. 广播名等于蓝牙名；
 * 3. 厂商数据里出现 MAC、反序 MAC、或蓝牙名的 ASCII 编码（对齐 iOS 的 matches）。
 *
 * 第 1 条对「由蓝牙名反推出来的 MAC」无效 —— 那种 MAC 前两字节是补的 0，
 * 跟真实广播地址对不上，这时候要靠第 2、3 条。
 */
fun matchesDoor(
    address: String,
    advertisedName: String,
    manufacturerHex: List<String>,
    door: DoorConfig,
): Boolean {
    if (Hex.isValidMac(door.mac) && address.uppercase() == door.mac.uppercase()) return true

    val wanted = door.bluetoothName.trim().uppercase()
    if (wanted.isNotEmpty() && advertisedName.uppercase() == wanted) return true

    // 注意这两个 isNotEmpty 不能省：Hex.ascii("") 是空串，
    // 而任何字符串都 contains 空串 —— 省掉的话附近每台设备都会被当成门锁。
    val macHex = Hex.onlyHex(door.mac)
    val reversedMac = Hex.reversedPairs(macHex)
    val asciiName = Hex.ascii(wanted)
    return manufacturerHex.any { adv ->
        (macHex.isNotEmpty() && (adv.contains(macHex) || adv.contains(reversedMac))) ||
            (wanted.isNotEmpty() && adv.contains(asciiName))
    }
}

/**
 * 开锁成功后把「由蓝牙名反推的占位 MAC」补成真实地址。
 *
 * 安卓能直接拿到广播地址，比 iOS 从厂商数据里猜可靠得多。但为了不写错，要求：
 * 1. 当前 MAC 确实等于 [BleProtocol.macFromBluetoothName] 推出的占位值；
 * 2. 真实地址合法，且**后 4 字节与占位值一致**（握手帧只认这 4 字节，不一致就是另一台设备）。
 *
 * 不满足任一条件返回 null，调用方保持原 MAC 不变。
 */
fun resolvedRealMac(door: DoorConfig, realAddress: String?): String? {
    if (realAddress.isNullOrBlank() || !Hex.isValidMac(realAddress)) return null
    val placeholder = BleProtocol.macFromBluetoothName(door.bluetoothName) ?: return null
    if (Hex.onlyHex(door.mac) != Hex.onlyHex(placeholder)) return null

    val realCompact = Hex.onlyHex(realAddress)
    val placeholderCompact = Hex.onlyHex(placeholder)
    if (realCompact.length != 12 || realCompact.takeLast(8) != placeholderCompact.takeLast(8)) return null
    return Hex.formatMac(realCompact)
}
