package com.example.baiyunkeys.core

import android.annotation.SuppressLint
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 只看不连的扫描器：把附近广播的设备收集起来给界面展示，不参与开锁流程。
 * 对照 iOS `Core/BluetoothScanner.swift`。
 *
 * 它存在的主要理由是**排障**：开锁失败时，「扫不到门锁」这一种结果背后至少有三种原因
 * —— 门锁没在广播、广播名和填的对不上、或者匹配逻辑有问题。
 * 把附近设备连同「按当前门禁参数能不能匹配上」一起列出来，三者当场就能分开。
 */
@SuppressLint("MissingPermission")
class NearbyScanner(private val context: Context) {

    data class Discovery(
        val address: String,
        val name: String,
        val rssi: Int,
        /** 重建出来的厂商数据十六进制，匹配判断要用。 */
        val manufacturerHex: List<String>,
        val lastSeen: Long,
    ) {
        val displayName: String get() = name.ifEmpty { "(未命名)" }

        /** 这台设备按给定门禁参数能不能被认出来。 */
        fun matches(door: DoorConfig?): Boolean =
            door != null && matchesDoor(address, name, manufacturerHex, door)
    }

    val discoveries = mutableStateListOf<Discovery>()

    var scanning by mutableStateOf(false)
        private set

    /** 扫不了的原因，null 表示正常。 */
    var issue by mutableStateOf<String?>(null)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var callback: ScanCallback? = null

    fun start() {
        if (scanning) return

        val blocking = BlePermissions.scanIssue(context)
        if (blocking != null) {
            issue = blocking
            return
        }
        val scanner = BlePermissions.adapter(context)?.bluetoothLeScanner
        if (scanner == null) {
            issue = "蓝牙扫描器不可用，请确认蓝牙已打开"
            return
        }

        issue = null
        discoveries.clear()

        val handler = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                // 回调在系统线程上，Compose 状态统一切回主线程再改
                val entry = Discovery(
                    address = result.device?.address ?: return,
                    name = BleScanner.advertisedName(result),
                    rssi = result.rssi,
                    manufacturerHex = BleScanner.manufacturerHex(result),
                    lastSeen = System.currentTimeMillis(),
                )
                scope.launch { upsert(entry) }
            }

            override fun onScanFailed(errorCode: Int) {
                scope.launch {
                    issue = "扫描启动失败（错误码 " + errorCode + "）"
                    scanning = false
                }
            }
        }

        callback = handler
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            // 要持续拿到 RSSI 更新，信号强度那一栏才是动的
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .build()

        val started = runCatching { scanner.startScan(null, settings, handler) }
        if (started.isFailure) {
            issue = "无法启动扫描：" + started.exceptionOrNull()?.message
            callback = null
            return
        }
        scanning = true
    }

    fun stop() {
        val handler = callback ?: return
        runCatching { BlePermissions.adapter(context)?.bluetoothLeScanner?.stopScan(handler) }
        callback = null
        scanning = false
    }

    private fun upsert(entry: Discovery) {
        val index = discoveries.indexOfFirst { it.address == entry.address }
        if (index >= 0) {
            discoveries[index] = entry
        } else {
            discoveries.add(entry)
        }
    }
}
