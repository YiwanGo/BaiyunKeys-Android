package com.example.baiyunkeys.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.baiyunkeys.AppShortcuts
import com.example.baiyunkeys.core.BlePermissions
import com.example.baiyunkeys.core.DoorStore
import com.example.baiyunkeys.core.SettingsStore
import com.example.baiyunkeys.core.UnlockRequests
import com.example.baiyunkeys.core.UnlockService
import com.example.baiyunkeys.ui.theme.BaiyunTheme
import kotlinx.coroutines.delay

private enum class RootTab { HOME, CONFIG }

/**
 * 「自动获取配置」的隐藏入口参数，和 iOS `RootView` 一致。
 *
 * 注：如果你 fork 本项目并计划开源，请不要在 README 里直接说明这里的开启流程
 * （连点次数、访问码等）。默认隐藏的本意就是不把钥匙摆在门口。
 * 对想了解的人，源码本身已经说明了一切。
 *
 * 非对称是有意的：**藏起来要快（连点 5 次，不用码），显示出来要慢（连点 10 次 + 访问码）**。
 * 这个码写死在代码里，和 iOS / 网页版是同一个 —— 它是防误触的门帘，不是安全边界。
 * 真正的门槛在后面：要填你自己的手机号和身份证才拉得到东西。
 */
private const val SECRET_CODE = "123456789"
private const val TAPS_TO_SHOW = 10
private const val TAPS_TO_HIDE = 5
private const val TAP_WINDOW_MS = 1500L

/**
 * 底部两个 Tab：开锁 / 配置。对照 iOS `Features/RootView.swift`。
 *
 * 长辈模式下**直接把配置 Tab 从导航栏移除**，而不是点进去再拦 ——
 * iOS 也是这么做的，比运行时拦截彻底。
 */
@Composable
fun RootScreen(doors: DoorStore, settings: SettingsStore, requests: UnlockRequests) {
    val context = LocalContext.current
    val colors = BaiyunTheme.colors
    val prefs = settings.prefs

    // 开锁流程的状态要跨 Tab 保持，所以提到这一层
    val unlocker = remember { UnlockService(context.applicationContext) }

    var tab by remember { mutableStateOf(RootTab.HOME) }
    // 首页点「编辑」时带过去的门禁 id，配置页消费掉就清空（对齐 iOS pendingEditDoorID）
    var pendingEditDoorId by remember { mutableStateOf<String?>(null) }

    // 开启长辈模式时若正停在配置页，拉回开锁页
    LaunchedEffect(prefs.elderMode) {
        if (prefs.elderMode && tab == RootTab.CONFIG) tab = RootTab.HOME
    }

    // 磁贴 / 直达链接拉起来的开锁请求，先把人带回开锁页
    LaunchedEffect(requests.pendingDoorId) {
        if (requests.pendingDoorId != null) tab = RootTab.HOME
    }

    // 门禁列表变了就刷新桌面长按的快捷方式
    LaunchedEffect(doors.doors) {
        AppShortcuts.sync(context, doors.doors)
    }

    // 冷启动那一次自动开锁（「打开即开锁」/「快速模式」）
    var didColdStartUnlock by remember { mutableStateOf(false) }
    LaunchedEffect(doors.loaded, settings.loaded) {
        if (!doors.loaded || !settings.loaded || didColdStartUnlock) return@LaunchedEffect
        // 磁贴 / 直达链接的请求优先，别跟它抢
        if (requests.pendingDoorId != null) return@LaunchedEffect

        didColdStartUnlock = true
        if (!BlePermissions.allGranted(context)) return@LaunchedEffect

        delay(350)
        when {
            settings.prefs.autoUnlockOnForeground && doors.doors.any { it.canUnlock } ->
                unlocker.unlockAny(doors, settings)

            settings.prefs.quickUnlock ->
                doors.current?.takeIf { it.canUnlock }?.let { unlocker.unlock(it, doors, settings) }
        }
    }

    // 从后台切回前台时的自动开锁
    val lifecycleOwner = LocalLifecycleOwner.current
    var wasStopped by remember { mutableStateOf(false) }
    var lastResumeUnlockAt by remember { mutableStateOf(0L) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> wasStopped = true

                Lifecycle.Event.ON_RESUME -> {
                    if (!wasStopped) return@LifecycleEventObserver
                    wasStopped = false

                    // 3 秒节流：反复切前后台不该反复开门
                    val now = System.currentTimeMillis()
                    if (now - lastResumeUnlockAt <= 3_000L) return@LifecycleEventObserver
                    if (unlocker.phase.isBusy) return@LifecycleEventObserver
                    if (!BlePermissions.allGranted(context)) return@LifecycleEventObserver
                    lastResumeUnlockAt = now

                    when {
                        settings.prefs.autoUnlockOnForeground && doors.doors.any { it.canUnlock } ->
                            unlocker.unlockAny(doors, settings)

                        settings.prefs.quickUnlock && settings.prefs.unlockOnResume ->
                            doors.current?.let { unlocker.unlockIfCached(it, doors, settings) }
                    }
                }

                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 「自动获取配置」的隐藏入口：连点配置 Tab
    var configTaps by remember { mutableStateOf(0) }
    var lastTapAt by remember { mutableStateOf(0L) }
    var askingForCode by remember { mutableStateOf(false) }

    fun registerConfigTap() {
        val now = System.currentTimeMillis()

        // 进配置页时先做一次过期检查：24 小时前打开的自动翻回隐藏（对齐 iOS）
        if (settings.prefs.autoFetchExpired(now)) {
            settings.setAutoFetchVisible(false)
        }

        configTaps = if (now - lastTapAt < TAP_WINDOW_MS) configTaps + 1 else 1
        lastTapAt = now

        // 读 settings.prefs 而不是外层捕获的 prefs：上面那次隐藏要立刻生效
        if (settings.prefs.showAutoFetch) {
            if (configTaps >= TAPS_TO_HIDE) {
                configTaps = 0
                settings.setAutoFetchVisible(false)
            }
        } else {
            if (configTaps >= TAPS_TO_SHOW) {
                configTaps = 0
                askingForCode = true
            }
        }
    }

    if (askingForCode) {
        SecretCodeDialog(
            onConfirm = { code ->
                askingForCode = false
                if (code == SECRET_CODE) {
                    settings.setAutoFetchVisible(true)
                    tab = RootTab.CONFIG
                }
            },
            onDismiss = { askingForCode = false },
        )
    }

    Scaffold(
        containerColor = colors.background,
        bottomBar = {
            // iOS 的 TabView 顶部自带一条细线，安卓 NavigationBar 没有，补一条。
            Column {
                ThinDivider()
                NavigationBar(containerColor = colors.surface) {
                    NavigationBarItem(
                        selected = tab == RootTab.HOME,
                        onClick = {
                            tab = RootTab.HOME
                            configTaps = 0
                        },
                        icon = { Icon(Icons.Filled.Home, contentDescription = null) },
                        label = { Text("首页") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = colors.brand,
                            selectedTextColor = colors.brand,
                            indicatorColor = colors.brandSoft,
                            unselectedIconColor = colors.textTertiary,
                            unselectedTextColor = colors.textTertiary,
                        ),
                    )
                    if (!prefs.elderMode) {
                        NavigationBarItem(
                            selected = tab == RootTab.CONFIG,
                            onClick = {
                                tab = RootTab.CONFIG
                                registerConfigTap()
                            },
                            icon = { Icon(Icons.Filled.Tune, contentDescription = null) },
                            label = { Text("配置") },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = colors.brand,
                                selectedTextColor = colors.brand,
                                indicatorColor = colors.brandSoft,
                                unselectedIconColor = colors.textTertiary,
                                unselectedTextColor = colors.textTertiary,
                            ),
                        )
                    }
                }
            }
        },
    ) { insets ->
        // 只吃底部：顶部状态栏留给两个页面自己的 LargeTopAppBar，
        // 两层都垫的话标题会被压到屏幕中间
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = insets.calculateBottomPadding())
        ) {
            when (tab) {
                RootTab.HOME -> HomeScreen(
                    doors = doors,
                    settings = settings,
                    unlocker = unlocker,
                    requests = requests,
                    onGoToConfig = { if (!prefs.elderMode) tab = RootTab.CONFIG },
                    onEditDoor = { id ->
                        if (!prefs.elderMode) {
                            pendingEditDoorId = id
                            tab = RootTab.CONFIG
                        }
                    },
                )
                RootTab.CONFIG -> ConfigScreen(
                    doors = doors,
                    settings = settings,
                    pendingEditDoorId = pendingEditDoorId,
                    onEditConsumed = { pendingEditDoorId = null },
                )
            }
        }
    }
}
