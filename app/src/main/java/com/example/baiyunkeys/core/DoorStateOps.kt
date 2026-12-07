package com.example.baiyunkeys.core

/**
 * [DoorState] 的增删改。全是纯函数，返回新状态，方便单测也方便 Compose 比较。
 * 逐个对照 iOS `AppStore` 的同名方法与网页 `store.js`。
 *
 * 有一处 iOS 与网页不一致，这里跟网页：**改了 MAC 或蓝牙名之后要清掉设备缓存**。
 * 网页的 `save()` 有明确的 else 分支把 `cachedDeviceID` 置空；iOS 的 `save()` 只在
 * 参数没变时赋值，参数变了就沿用编辑器带进来的旧缓存 —— 于是改完参数还会去直连
 * 那台已经不对的设备，白等一次连接超时才回落到扫描。
 */

/** 新增或更新一条门禁，并把它设为当前选中。 */
fun DoorState.save(config: DoorConfig): DoorState {
    val normalized = config.normalized()
    val index = items.indexOfFirst { it.id == normalized.id }
    val next = items.toMutableList()

    if (index >= 0) {
        val previous = items[index]
        val keepCache = previous.mac == normalized.mac &&
            previous.bluetoothName == normalized.bluetoothName
        next[index] = normalized.copy(
            cachedDeviceAddress = if (keepCache) previous.cachedDeviceAddress else null,
        )
    } else {
        next.add(normalized.copy(cachedDeviceAddress = null))
    }

    return copy(items = next, currentID = normalized.id)
}

/** 删一条。删掉的正好是当前选中项时，退回列表第一条。 */
fun DoorState.delete(id: String): DoorState {
    val next = items.filterNot { it.id == id }
    return copy(
        items = next,
        currentID = if (currentID == id) next.firstOrNull()?.id else currentID,
    )
}

/** 切换当前选中项。id 不存在时原样返回。 */
fun DoorState.select(id: String): DoorState =
    if (items.any { it.id == id }) copy(currentID = id) else this

/** 记下这条门禁上次连上的设备地址，下次可以免扫描直连。 */
fun DoorState.cacheDevice(address: String, forId: String): DoorState {
    val index = items.indexOfFirst { it.id == forId }
    if (index < 0 || items[index].cachedDeviceAddress == address) return this

    val next = items.toMutableList()
    next[index] = next[index].copy(cachedDeviceAddress = address)
    return copy(items = next)
}

/** 直连失败时清掉缓存，下次老老实实扫描。 */
fun DoorState.clearDeviceCache(forId: String): DoorState {
    val index = items.indexOfFirst { it.id == forId }
    if (index < 0 || items[index].cachedDeviceAddress == null) return this

    val next = items.toMutableList()
    next[index] = next[index].copy(cachedDeviceAddress = null)
    return copy(items = next)
}

/** 批量入库（导入 / 自动获取），按 MAC + Key 去重。返回新状态和新增条数。 */
fun DoorState.merge(incoming: List<DoorConfig>): Pair<DoorState, Int> {
    val result = mergeDoors(items, incoming)
    return copy(
        items = result.doors,
        currentID = currentID ?: result.doors.firstOrNull()?.id,
    ) to result.added
}
