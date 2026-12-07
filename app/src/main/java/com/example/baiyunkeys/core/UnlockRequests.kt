package com.example.baiyunkeys.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 「从外面拉起来开一次锁」的请求。
 *
 * 三个入口共用它：直达链接（`baiyunkeys://unlock?door=<id>`）、快捷设置磁贴、
 * 桌面图标长按的快捷方式。对应 iOS 的 `pendingUnlockDoorID` —— 那边靠 UserDefaults
 * 传递，安卓这边直接读启动 Intent，不落盘。
 *
 * 空串表示「开当前选中的那个」，与 iOS 一致。
 */
class UnlockRequests {

    var pendingDoorId by mutableStateOf<String?>(null)
        private set

    fun request(doorId: String?) {
        pendingDoorId = doorId
    }

    /** 取出并清空，保证一次请求只触发一次开锁。 */
    fun consume(): String? {
        val pending = pendingDoorId ?: return null
        pendingDoorId = null
        return pending
    }
}
