package com.example.baiyunkeys

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import com.example.baiyunkeys.core.DoorStore
import com.example.baiyunkeys.core.SettingsStore
import com.example.baiyunkeys.core.Theme
import com.example.baiyunkeys.core.UnlockRequests
import com.example.baiyunkeys.ui.BiometricGate
import com.example.baiyunkeys.ui.RootScreen
import com.example.baiyunkeys.ui.theme.BaiyunTheme

/**
 * 继承 [FragmentActivity] 而不是 ComponentActivity：`BiometricPrompt` 要求宿主是
 * FragmentActivity。两者都能用 `setContent` 和 `enableEdgeToEdge`。
 *
 * `launchMode` 是 singleTask（见 Manifest），所以磁贴 / 直达链接重复触发时走的是
 * [onNewIntent] 而不是新建一个实例。
 */
class MainActivity : FragmentActivity() {

    private val requests = UnlockRequests()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        readUnlockRequest(intent)
        setContent { App(requests) }
    }

    /** 权限申请结果转发给 PermissionRequester（传统 requestPermissions 路径）。 */
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        com.example.baiyunkeys.core.PermissionRequester.dispatch(requestCode, grantResults)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readUnlockRequest(intent)
    }

    /**
     * 认两种启动方式：
     * - `baiyunkeys://unlock?door=<id>` —— 贴 NFC 标签、二维码、别的 App 都能触发
     * - 磁贴 / 桌面快捷方式带的 [ACTION_UNLOCK]
     *
     * 不带 door 参数就是「开当前选中的那个」。
     */
    private fun readUnlockRequest(intent: Intent?) {
        if (intent == null) return

        val data = intent.data
        if (data != null && data.scheme?.lowercase() == "baiyunkeys") {
            val isUnlock = data.host?.lowercase() == "unlock" ||
                data.pathSegments.firstOrNull()?.lowercase() == "unlock"
            if (isUnlock) {
                requests.request(data.getQueryParameter("door") ?: "")
                return
            }
        }

        if (intent.action == ACTION_UNLOCK) {
            requests.request(intent.getStringExtra(EXTRA_DOOR_ID) ?: "")
        }
    }

    companion object {
        const val ACTION_UNLOCK = "com.example.baiyunkeys.action.UNLOCK"
        const val EXTRA_DOOR_ID = "door_id"
    }
}

/**
 * 进入正式界面前只有一道可选的闸门，和 iOS 一样：生物识别，只挡冷启动。
 *
 * 网页版那套「访问码加密门禁数据」这里没有 —— iOS 没这个功能，
 * 三端对齐就该跟 iOS。门禁数据在本机由 Keystore 加密，够了。
 */
@Composable
private fun App(requests: UnlockRequests) {
    val context = LocalContext.current

    // 两个 store 提到最外层：外观偏好要在套主题之前读到
    val doors = remember { DoorStore(context.applicationContext) }
    val settings = remember { SettingsStore(context.applicationContext) }

    LaunchedEffect(Unit) { doors.load() }
    LaunchedEffect(Unit) { settings.load() }

    // 本进程内只验一次；切回前台不再弹
    var passedBiometric by remember { mutableStateOf(false) }

    val darkTheme = when (settings.prefs.theme) {
        Theme.AUTO -> isSystemInDarkTheme()
        Theme.LIGHT -> false
        Theme.DARK -> true
    }

    BaiyunTheme(darkTheme = darkTheme) {
        when {
            // 偏好还没读出来之前不要闪一下主界面再弹锁
            !settings.loaded -> Surface(modifier = Modifier.fillMaxSize()) {}

            settings.prefs.requireBiometric && !passedBiometric ->
                BiometricGate(onPass = { passedBiometric = true })

            else -> RootScreen(doors = doors, settings = settings, requests = requests)
        }
    }
}
