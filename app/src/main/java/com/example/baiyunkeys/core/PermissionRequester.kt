package com.example.baiyunkeys.core

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/**
 * 权限申请：用传统的 requestPermissions + 固定小 requestCode，
 * **不用 rememberLauncherForActivityResult**。
 *
 * 原因：MainActivity 继承 FragmentActivity（BiometricPrompt 要求）。
 * ActivityResultLauncher 背后是 ActivityResultRegistry，它分配的 requestCode
 * 是大随机数（远超 16 位），而 FragmentActivity.checkForValidRequestCode
 * 只接受低 16 位，launch() 时直接抛
 * IllegalArgumentException「Can only use lower 16 bits for requestCode」闪退。
 * 无论注册几个 launcher、是不是同页面，只要走 registry 申请权限就会崩。
 *
 * 传统 API 的 requestCode 由我们自己给（1001/1002…），永远在低 16 位内，
 * 绕开这个 bug。回调通过 [dispatch] 从 Activity.onRequestPermissionsResult 转进来。
 */
object PermissionRequester {

    const val RC_UNLOCK_BLE = 1001   // 开锁时的蓝牙权限
    const val RC_SCAN_BLE = 1002     // 蓝牙扫描页
    const val RC_CAMERA = 1003       // 扫码导入

    /** requestCode -> 结果回调。同一时刻一般只有一个在途请求。 */
    private val callbacks = mutableMapOf<Int, (Boolean) -> Unit>()

    fun allGranted(context: Context, permissions: Array<String>): Boolean =
        permissions.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }

    fun request(
        context: Context,
        requestCode: Int,
        permissions: Array<String>,
        callback: (Boolean) -> Unit,
    ) {
        val activity = context.findActivity() ?: return
        callbacks[requestCode] = callback
        CrashHandler.leaveBreadcrumb("申请权限 rc=$requestCode perms=${permissions.joinToString()}")
        ActivityCompat.requestPermissions(activity, permissions, requestCode)
    }

    /** 由 MainActivity.onRequestPermissionsResult 转发进来。 */
    fun dispatch(requestCode: Int, grantResults: IntArray) {
        val callback = callbacks.remove(requestCode)
        CrashHandler.leaveBreadcrumb("权限回调 rc=$requestCode results=${grantResults.joinToString()}")
        if (callback == null) return
        val granted = grantResults.isNotEmpty() &&
            grantResults.all { it == PackageManager.PERMISSION_GRANTED }
        callback(granted)
    }

    /** 从 Compose 的 LocalContext 找到宿主 Activity（Dialog 里拿到的是 ContextThemeWrapper）。 */
    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
