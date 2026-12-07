package com.example.baiyunkeys.ui

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.baiyunkeys.BuildConfig
import com.example.baiyunkeys.R
import com.example.baiyunkeys.core.BlePermissions
import com.example.baiyunkeys.core.DoorConfig
import com.example.baiyunkeys.core.DoorStore
import com.example.baiyunkeys.core.Haptics
import com.example.baiyunkeys.core.PermissionRequester
import com.example.baiyunkeys.core.Prefs
import com.example.baiyunkeys.core.SettingsStore
import com.example.baiyunkeys.core.Theme
import com.example.baiyunkeys.core.UpdateChecker
import com.example.baiyunkeys.core.formatDoorText
import com.example.baiyunkeys.core.parseTransfer
import com.example.baiyunkeys.ui.theme.BaiyunTheme

private const val WEB_VERSION_URL = "https://baiyunkeys-web.pages.dev/"

/**
 * 配置页。卡片顺序逐项对照 iOS `Features/ConfigView.swift`：
 * 门禁列表 → 自动获取（默认藏着）→ 导入 / 导出 → 偏好设置 → 网页版钥匙 → 关于。
 *
 * 门禁编辑是一张盖住整屏的 sheet（[DoorEditorSheet]），不是列表里展开的一张卡 ——
 * 这一点也跟 iOS。
 */
@Composable
fun ConfigScreen(
    doors: DoorStore,
    settings: SettingsStore,
    pendingEditDoorId: String? = null,
    onEditConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val colors = BaiyunTheme.colors
    val prefs = settings.prefs

    // 配置页相机权限（导入弹层切到扫码 tab 时用）走传统 requestPermissions，
    // 不用 ActivityResultLauncher —— FragmentActivity 上 registry 的 requestCode
    // 超过 16 位会崩。授权回来后 tick++ 触发重组，ImportSheet 重读权限状态。
    var cameraPermissionTick by remember { mutableIntStateOf(0) }

    // 从系统设置授权回来时强制重算权限状态：AboutCard 里的 BlePermissions
    // 是直接查系统的，不重组就不会更新。iOS 靠 scenePhase / onAppear 重查。
    var resumeTick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // iOS 配置页的 toast 是 2.2 秒，比首页的 1.8 秒长一点，照搬
    val toast = rememberToastHost(dismissAfterMs = 2200L)

    var editing by remember { mutableStateOf<DoorConfig?>(null) }
    var qrDoor by remember { mutableStateOf<DoorConfig?>(null) }
    var showImportSheet by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var confirmingClearAll by remember { mutableStateOf(false) }

    fun openUrl(url: String) {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    // 从首页「编辑」跳过来时，直接把编辑器打开
    LaunchedEffect(pendingEditDoorId, doors.loaded) {
        val id = pendingEditDoorId ?: return@LaunchedEffect
        doors.doors.firstOrNull { it.id == id }?.let { editing = it }
        onEditConsumed()
    }

    editing?.let { draft ->
        DoorEditorSheet(
            config = draft,
            onSave = { saved ->
                doors.save(saved)
                editing = null
                Haptics.notify(context, true, prefs.haptics)
                toast.show("已保存 " + saved.displayName)
            },
            onDismiss = { editing = null },
        )
    }

    qrDoor?.let { door ->
        DoorQrSheet(door = door, onDismiss = { qrDoor = null })
    }

    // 组合时读一次 tick：相机授权回调后触发重组，ImportSheet 会重读权限状态
    @Suppress("UNUSED_EXPRESSION")
    cameraPermissionTick

    if (showImportSheet) {
        ImportSheet(
            onImport = { text ->
                val parsed = parseTransfer(text)
                if (parsed.isEmpty()) {
                    toast.show("未能从内容识别出门禁参数", isError = true)
                    Haptics.notify(context, false, prefs.haptics)
                    false
                } else {
                    val added = doors.merge(parsed)
                    toast.show("识别 " + parsed.size + " 条，新增 " + added + " 条")
                    Haptics.notify(context, true, prefs.haptics)
                    true
                }
            },
            onRequestCamera = {
                PermissionRequester.request(context, PermissionRequester.RC_CAMERA,
                    arrayOf(Manifest.permission.CAMERA)) { cameraPermissionTick++ }
            },
            onDismiss = { showImportSheet = false },
        )
    }

    if (showExportSheet) {
        ExportSheet(
            text = formatDoorText(doors.doors),
            doorCount = doors.doors.size,
            onCopied = {
                Haptics.notify(context, true, prefs.haptics)
                toast.show("已复制 " + doors.doors.size + " 套门禁参数")
            },
            onDismiss = { showExportSheet = false },
        )
    }

    if (confirmingClearAll) {
        AlertDialog(
            onDismissRequest = { confirmingClearAll = false },
            containerColor = colors.surface,
            title = { Text("清空全部门禁？") },
            text = {
                Text("将删除全部 " + doors.doors.size + " 套门禁参数，此操作不可撤销。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val count = doors.doors.size
                        confirmingClearAll = false
                        for (door in doors.doors.toList()) doors.delete(door.id)
                        Haptics.notify(context, true, prefs.haptics)
                        toast.show("已清空 " + count + " 套门禁")
                    },
                ) {
                    Text("清空", color = colors.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmingClearAll = false }) { Text("取消") }
            },
        )
    }

    PageScaffold(
        title = "参数配置",
        overlay = { ToastOverlay(toast) },
    ) {
        // 安卓独有：Keystore 密钥失效时门禁数据会解不开，得给一条出路。
        // 正常情况下这张卡不存在，不影响和 iOS 的版式对照。
        doors.loadIssue?.let { issue ->
            Card {
                CardHeader(
                    title = "门禁数据读不出来",
                    icon = Icons.Filled.Warning,
                    tint = colors.danger,
                )
                NoteText(text = issue, color = colors.danger)
                QuietButton(
                    title = "清掉旧数据重新开始",
                    tint = colors.danger,
                    onClick = { doors.discardUnreadableData() },
                )
            }
        }

        DoorListCard(
            doors = doors,
            hideSensitive = prefs.hideSensitive,
            onAdd = { editing = DoorConfig() },
            onEdit = { editing = it },
            onCopy = { door ->
                clipboard.setText(AnnotatedString(formatDoorText(door)))
                toast.show("已复制 " + door.displayName)
            },
            onCopyLink = { door ->
                clipboard.setText(AnnotatedString("baiyunkeys://unlock?door=" + door.id))
                toast.show("已复制直达链接")
            },
            onShowQr = { qrDoor = it },
            onDelete = { door ->
                doors.delete(door.id)
                if (editing?.id == door.id) editing = null
            },
            onSelect = { door ->
                doors.select(door.id)
                Haptics.tap(context, prefs.haptics)
            },
        )

        // 默认隐藏，由 RootScreen 的连点入口切换
        AnimatedVisibility(
            visible = prefs.showAutoFetch,
            enter = scaleIn(initialScale = 0.96f) + fadeIn(),
            exit = scaleOut(targetScale = 0.96f) + fadeOut(),
        ) {
            AutoFetchCard(
                doors = doors,
                settings = settings,
                onToast = { text, isError -> toast.show(text, isError) },
            )
        }

        TransferCard(
            onImport = { showImportSheet = true },
            onExport = {
                if (doors.doors.isEmpty()) {
                    toast.show("还没有可导出的门禁", isError = true)
                } else {
                    showExportSheet = true
                }
            },
        )

        PreferenceCard(settings = settings)

        WebVersionCard(onOpen = { openUrl(WEB_VERSION_URL) })

        AboutCard(
            // 读一次 resumeTick，让从系统设置返回时这里的权限状态跟着重算
            refreshKey = resumeTick,
            bluetoothGranted = BlePermissions.allGranted(context),
            // BLE 扫描依赖定位权限 + 定位服务开关，关于页显示就绪状态
            locationGranted = BlePermissions.locationReady(context),
            cameraGranted = BlePermissions.cameraStatus(context) == "已授权",
            // 后台开锁磁贴靠通知告知结果；Android 13+ 没授权的话通知会被系统藏掉
            notificationGranted = (context.getSystemService(NotificationManager::class.java))
                ?.areNotificationsEnabled() ?: true,
            biometricStatus = biometricStatusText(context),
            showExtras = prefs.showAutoFetch,
            // 只有 2 小时内的崩溃才显示复制入口；resumeTick 保证从设置返回时重算
            showCrashLog = com.example.baiyunkeys.core.CrashHandler.hasRecentCrash(
                context, 2 * 60 * 60 * 1000L,
            ),
            onOpenSettings = { BlePermissions.openAppSettings(context) },
            onCopyCrashLog = {
                val log = com.example.baiyunkeys.core.CrashHandler.read(context)
                if (log == null) {
                    toast.show("没有崩溃日志")
                } else {
                    clipboard.setText(androidx.compose.ui.text.AnnotatedString(log))
                    toast.show("崩溃日志已复制，可粘贴到 issue 发送")
                }
            },
            onOpenRepository = { openUrl("https://github.com/" + UpdateChecker.REPOSITORY) },
            onClearAll = {
                if (doors.doors.isEmpty()) {
                    toast.show("没有可清空的门禁", isError = true)
                } else {
                    confirmingClearAll = true
                }
            },
        )
    }
}

// ---- 门禁列表 ----

@Composable
private fun DoorListCard(
    doors: DoorStore,
    hideSensitive: Boolean,
    onAdd: () -> Unit,
    onEdit: (DoorConfig) -> Unit,
    onCopy: (DoorConfig) -> Unit,
    onCopyLink: (DoorConfig) -> Unit,
    onShowQr: (DoorConfig) -> Unit,
    onDelete: (DoorConfig) -> Unit,
    onSelect: (DoorConfig) -> Unit,
) {
    val colors = BaiyunTheme.colors

    Card {
        CardHeader(
            title = "门禁列表",
            subtitle = "共 " + doors.doors.size + " 套参数",
            icon = Icons.Filled.ListAlt,
            tint = colors.info,
        )

        if (doors.doors.isEmpty()) {
            EmptyStateView(
                icon = Icons.Filled.Inbox,
                title = "尚未添加门禁",
                message = "手动新增，或用下方「自动获取」一键导入。",
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (door in doors.doors) {
                    DoorRow(
                        door = door,
                        isCurrent = door.id == doors.current?.id,
                        hideSensitive = hideSensitive,
                        onEdit = { onEdit(door) },
                        onCopy = { onCopy(door) },
                        onCopyLink = { onCopyLink(door) },
                        onShowQr = { onShowQr(door) },
                        onDelete = { onDelete(door) },
                        onSelect = { onSelect(door) },
                    )
                }
            }
        }

        FilledButton(title = "新增门禁", icon = Icons.Filled.Add, onClick = onAdd)
    }
}

/**
 * 一行门禁：左边单选圈、中间名称 + 脱敏 MAC、右边「待补全」标签和操作菜单。
 * 当前选中的那一行底色换成 brandSoft，和 iOS 一致。
 */
@Composable
private fun DoorRow(
    door: DoorConfig,
    isCurrent: Boolean,
    hideSensitive: Boolean,
    onEdit: () -> Unit,
    onCopy: () -> Unit,
    onCopyLink: () -> Unit,
    onShowQr: () -> Unit,
    onDelete: () -> Unit,
    onSelect: () -> Unit,
) {
    val colors = BaiyunTheme.colors
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = if (isCurrent) colors.brandSoft else colors.surfaceAlt,
                shape = RoundedCornerShape(16.dp),
            )
            .noRippleClickable(onClick = onSelect)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = if (isCurrent) Icons.Filled.RadioButtonChecked
            else Icons.Filled.RadioButtonUnchecked,
            contentDescription = if (isCurrent) "当前门禁" else "设为当前门禁",
            tint = if (isCurrent) colors.brand else colors.textTertiary,
            modifier = Modifier.size(20.dp),
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = door.displayName,
                fontSize = 15.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
            )
            Text(
                text = door.maskedMac(hideSensitive),
                fontSize = 12.sp,
                lineHeight = 14.sp,
                fontFamily = FontFamily.Monospace,
                color = colors.textSecondary,
            )
        }

        if (!door.isUsable) {
            Badge("待补全", colors.warn)
        }

        Box {
            Icon(
                imageVector = Icons.Filled.MoreHoriz,
                contentDescription = "更多操作",
                tint = colors.textSecondary,
                modifier = Modifier
                    .size(32.dp)
                    .noRippleClickable { menuOpen = true }
                    .padding(6.dp),
            )

            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("编辑") },
                    leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onEdit()
                    },
                )
                DropdownMenuItem(
                    text = { Text("复制参数") },
                    leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onCopy()
                    },
                )
                // iOS 那边菜单项可以带副标，这里用一行小字说明「仅本机可用」
                MenuItemWithSubtitle(
                    title = "复制直达链接",
                    subtitle = "仅本机可用",
                    icon = Icons.Filled.Link,
                    onClick = {
                        menuOpen = false
                        onCopyLink()
                    },
                )
                DropdownMenuItem(
                    text = { Text("查看二维码") },
                    leadingIcon = { Icon(Icons.Filled.QrCode, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onShowQr()
                    },
                )
                DropdownMenuItem(
                    text = { Text("删除", color = colors.danger) },
                    leadingIcon = {
                        Icon(Icons.Filled.Delete, contentDescription = null, tint = colors.danger)
                    },
                    onClick = {
                        menuOpen = false
                        onDelete()
                    },
                )
            }
        }
    }
}

/** 带副标的菜单项。M3 的 DropdownMenuItem 没有副标槽位，自己拼一个。 */
@Composable
private fun MenuItemWithSubtitle(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    val colors = BaiyunTheme.colors
    DropdownMenuItem(
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title)
                Text(subtitle, fontSize = 11.sp, color = colors.textTertiary)
            }
        },
        leadingIcon = { Icon(icon, contentDescription = null) },
        onClick = onClick,
    )
}

// ---- 导入 / 导出 ----

@Composable
private fun TransferCard(onImport: () -> Unit, onExport: () -> Unit) {
    val colors = BaiyunTheme.colors

    Card {
        CardHeader(
            title = "导入 / 导出",
            subtitle = "在设备之间搬运门禁参数",
            icon = Icons.Filled.SwapHoriz,
        )

        NoteText("导出的内容包含门禁 Key，等同实体钥匙，请勿发到聊天群或公开位置。", size = 12)

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuietButton(
                title = "导入",
                icon = Icons.Filled.Download,
                tint = colors.brand,
                onClick = onImport,
            )
            QuietButton(
                title = "导出",
                icon = Icons.Filled.Upload,
                tint = colors.info,
                onClick = onExport,
            )
            Spacer(Modifier.weight(1f))
        }
    }
}

// ---- 偏好 ----

/**
 * 偏好设置。行的顺序、文案、分组分割线都照 iOS `preferenceCard` 来。
 *
 * 这里**没有**快速模式的开关 —— 它的入口只在首页顶栏那枚闪电（长按 3 秒），
 * iOS 也是这样。快速模式开着时，「打开即开锁 / 切回也开锁」两行会置灰，
 * 因为它们已经被接管了。
 */
@Composable
private fun PreferenceCard(settings: SettingsStore) {
    val colors = BaiyunTheme.colors
    val prefs = settings.prefs
    val quickTaken = prefs.autoUnlockOnForeground

    Card {
        CardHeader(
            title = "偏好设置",
            subtitle = "开锁行为与显示",
            icon = Icons.Filled.Settings,
            tint = colors.textSecondary,
        )

        FlatToggle(
            title = "掩码显示",
            subtitle = "列表与详情里隐藏 MAC 和 Key",
            checked = prefs.hideSensitive,
            onChange = { on -> settings.update { it.copy(hideSensitive = on) } },
        )
        ThinDivider()
        FlatToggle(
            title = "触感反馈",
            subtitle = "开关 / 步进 / 按钮 / 开锁完成时的震动",
            checked = prefs.haptics,
            onChange = { on -> settings.update { it.copy(haptics = on) } },
        )
        ThinDivider()
        FlatToggle(
            title = "打开即开锁",
            subtitle = if (quickTaken) "快速模式已接管，暂时无法调整"
            else "进入首页后自动尝试一次（需已授权过设备）",
            checked = prefs.quickUnlock,
            enabled = !quickTaken,
            onChange = { on -> settings.update { it.copy(quickUnlock = on) } },
        )
        if (prefs.quickUnlock) {
            FlatToggle(
                title = "切回也开锁",
                subtitle = if (quickTaken) "快速模式已接管，暂时无法调整"
                else "从后台切回前台时也自动尝试一次",
                checked = prefs.unlockOnResume,
                enabled = !quickTaken,
                onChange = { on -> settings.update { it.copy(unlockOnResume = on) } },
            )
        }
        ThinDivider()
        FlatToggle(
            title = "失败自动重试",
            subtitle = "连接或握手超时后自动再试",
            checked = prefs.autoRetry,
            onChange = { on -> settings.update { it.copy(autoRetry = on) } },
        )

        if (prefs.autoRetry) {
            StepperRow(
                title = "最大重试次数",
                subtitle = "含首次尝试",
                unit = " 次",
                value = prefs.autoRetryCount,
                range = Prefs.AUTO_RETRY_RANGE,
                onChange = { n -> settings.update { it.copy(autoRetryCount = n) } },
            )
        }
        StepperRow(
            title = "单次连接超时",
            subtitle = "单次连接的等待上限",
            unit = " 秒",
            value = prefs.scanTimeout,
            range = Prefs.SCAN_TIMEOUT_RANGE,
            onChange = { n -> settings.update { it.copy(scanTimeout = n) } },
        )
        FlatToggle(
            title = "保存开锁记录",
            subtitle = "关掉后不再记录新的开锁结果；已有记录保留",
            checked = prefs.saveHistory,
            onChange = { on -> settings.update { it.copy(saveHistory = on) } },
        )

        ThinDivider()
        FlatToggle(
            title = "自动检查更新",
            subtitle = "后台自动检查更新，有新版时首页图标亮红点",
            checked = prefs.autoCheckUpdate,
            onChange = { on -> settings.update { it.copy(autoCheckUpdate = on) } },
        )
        FlatToggle(
            title = "启用生物识别",
            subtitle = "启动 App 时用指纹 / 人脸 / 锁屏密码验证",
            checked = prefs.requireBiometric,
            onChange = { on -> settings.update { it.copy(requireBiometric = on) } },
        )
        PrefMenuRow(
            title = "外观",
            subtitle = "深色模式跟随系统或强制指定",
            current = prefs.theme,
            options = Theme.entries.toList(),
            label = { it.label },
            onPick = { picked -> settings.update { it.copy(theme = picked) } },
        )
    }
}

// ---- 网页版 ----

/**
 * 网页版入口。iOS 那边讲的是「没有开发者证书、p12 签名会掉签」；
 * 安卓现在用固定 debug 签名，已经能覆盖安装，这段文字改成如实说明
 * ——不是「装不上」，而是「万一这版有问题时的备用方案」。卡片本身保留。
 */
@Composable
private fun WebVersionCard(onOpen: () -> Unit) {
    val colors = BaiyunTheme.colors

    Card {
        CardHeader(
            title = "网页版钥匙",
            subtitle = "App 失效时的备用方案",
            icon = Icons.Filled.Language,
            tint = colors.warn,
        )
        NoteText("本 App 没上应用商店，APK 由 GitHub Actions 出，用固定的调试签名，新版本可以直接覆盖安装、保留数据。如果遇到这一版打不开，可以先用网页版开门——三端数据格式互通，导出粘过去即可。")
        FilledButton(title = "访问网页版", icon = Icons.Filled.TravelExplore, onClick = onOpen)
    }
}

// ---- 关于 ----

@Composable
private fun AboutCard(
    @Suppress("UNUSED_PARAMETER")     refreshKey: Int,
    bluetoothGranted: Boolean,
    locationGranted: Boolean,
    cameraGranted: Boolean,
    notificationGranted: Boolean,
    biometricStatus: String,
    showExtras: Boolean,
    showCrashLog: Boolean,
    onOpenSettings: () -> Unit,
    onCopyCrashLog: () -> Unit,
    onOpenRepository: () -> Unit,
    onClearAll: () -> Unit,
) {
    val colors = BaiyunTheme.colors

    Card {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CardHeader(
                title = "关于",
                subtitle = "运行环境与说明",
                icon = Icons.Filled.Info,
                tint = colors.textSecondary,
                modifier = Modifier.weight(1f),
            )
            Icon(
                painter = painterResource(R.drawable.ic_github),
                contentDescription = "在 GitHub 上查看",
                tint = colors.textSecondary,
                modifier = Modifier
                    .size(40.dp)
                    .noRippleClickable(onClick = onOpenRepository)
                    .padding(10.dp),
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AboutRow("App 版本", BuildConfig.VERSION_NAME)
            AboutRow("Android 版本", Build.VERSION.RELEASE + "/" + Build.VERSION.SDK_INT)
            ThinDivider()
            // 通知权限在蓝牙上面：后台开锁磁贴靠通知告知结果，没授权就看不到反馈
            PermissionRow("通知", notificationGranted, onOpenSettings)
            PermissionRow("位置", locationGranted, onOpenSettings)
            PermissionRow("蓝牙", bluetoothGranted, onOpenSettings)
            PermissionRow("相机", cameraGranted, onOpenSettings)
            PermissionRow(
                "生物识别",
                granted = biometricStatus == "可用",
                statusText = biometricStatus,
            )
        }

        NoteText(
            text = "本 App 只在本机复用你已获授权的门禁凭据，不含任何破解或绕过逻辑，也不会把门禁参数上传到任何服务器。",
            size = 12,
        )

        // 只在近期（2 小时内）真的崩过时显示；没有日志或太旧就藏起来，
        // 免得正常使用时老挂着个吓人的按钮。也不藏在访问码后面，闪退时拿得到。
        if (showCrashLog) {
            FilledButton(
                title = "复制崩溃日志",
                icon = Icons.Filled.ContentCopy,
                tint = colors.textSecondary,
                onClick = onCopyCrashLog,
            )
        }

        if (showExtras) {
            FilledButton(
                title = "访问项目仓库",
                tint = colors.textSecondary,
                onClick = onOpenRepository,
            )
            FilledButton(
                title = "清空全部门禁",
                icon = Icons.Filled.Delete,
                tint = colors.danger,
                onClick = onClearAll,
            )
        }
    }
}

/** 生物识别在当前设备是否可用。对齐 iOS 权限行的「可用 / 未启用或设备不支持」。 */
private fun biometricStatusText(context: android.content.Context): String {
    val allowed = androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK or
        androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
    return if (androidx.biometric.BiometricManager.from(context).canAuthenticate(allowed) ==
        androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS
    ) "可用" else "未启用或设备不支持"
}

/**
 * 关于页的权限行，对齐 iOS `permissionRow`：
 * 已授权 → 品牌色文字；未授权且有跳转入口 → 「去设置」按钮；纯展示传 [statusText]。
 */
@Composable
private fun PermissionRow(
    label: String,
    granted: Boolean,
    onOpenSettings: (() -> Unit)? = null,
    statusText: String = if (granted) "已授权" else "未授权",
) {
    val colors = BaiyunTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 13.sp, color = colors.textSecondary)
        if (granted || onOpenSettings == null) {
            Text(
                text = statusText,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = if (granted) colors.brand else colors.textSecondary,
            )
        } else {
            // iOS 那边是 SwiftUI Button（纯文字、无背景无 ripple），
            // 用 TextButton 会显得像个实体按钮，这里改成可点的纯文字。
            Text(
                text = "去设置",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = colors.warn,
                modifier = Modifier.noRippleClickable(onClick = onOpenSettings),
            )
        }
    }
}
