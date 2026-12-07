package com.example.baiyunkeys.core

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

/**
 * 蓝牙权限分两级：
 * - 直连（有真实 MAC）：只要蓝牙权限 + 蓝牙开关，不需要定位。
 * - 扫描（占位 MAC / 直连失败回退）：还要定位权限 + 定位开关——Manifest 没声明
 *   neverForLocation，系统要求定位权限才给带厂商数据/MAC 的广播，而且
 *   定位服务关着扫描会静默返回空。
 *
 * 所以定位是「可选」的：有真实 MAC 的用户不给定位也能开门；只有需要扫描
 * 时才提示授权定位。
 */
object BlePermissions {

    /** 直连也要的运行时权限（12+ 两个蓝牙权限；11- 无运行时蓝牙权限）。 */
    fun required(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
            )
        } else {
            emptyArray()
        }

    /** 需要扫描时要的额外权限（定位）。 */
    fun scanRequired(): Array<String> = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    fun allGranted(context: Context): Boolean = required().all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    fun scanGranted(context: Context): Boolean = scanRequired().all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    fun adapter(context: Context): BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    /**
     * 挡住直连的原因（蓝牙权限 + 开关）。null 表示可以直连。
     * 不查定位——有真实 MAC 时直连不需要定位。
     */
    fun blockingIssue(context: Context): String? {
        val adapter = adapter(context)
            ?: return "当前设备不支持蓝牙低功耗"
        if (!allGranted(context)) return "需要「附近的设备」权限才能连接门锁"
        if (!adapter.isEnabled) return "蓝牙已关闭，请先打开蓝牙"
        return null
    }

    /** 挡住扫描的原因：在 blockingIssue 基础上还要定位权限 + 定位服务开关。 */
    fun scanIssue(context: Context): String? {
        blockingIssue(context)?.let { return it }
        if (!scanGranted(context)) return "搜索门锁需要定位权限（安卓系统对蓝牙扫描的要求）"
        if (!locationServiceReady(context)) return "系统定位服务未打开，打开后才能搜索门锁"
        return null
    }

    /** 定位是否就绪（权限已给 + 系统定位开关开），关于页显示用。 */
    fun locationReady(context: Context): Boolean =
        scanGranted(context) && locationServiceReady(context)

    /** 相机权限状态（二维码导入用）。返回「已授权 / 未授权」。 */
    fun cameraStatus(context: Context): String =
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) "已授权" else "未授权"

    /** 打开本 App 的系统设置页，用户可在那里授予蓝牙 / 相机权限。 */
    fun openAppSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    /** 所有系统版本都要求定位服务开着（12+ 因未声明 neverForLocation，同样需要）。 */
    private fun locationServiceReady(context: Context): Boolean {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return true
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            manager.isLocationEnabled
        } else {
            manager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }
    }
}
