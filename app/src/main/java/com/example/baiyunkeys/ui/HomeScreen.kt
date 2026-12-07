package com.example.baiyunkeys.ui

import android.Manifest
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MeetingRoom
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.baiyunkeys.BuildConfig
import com.example.baiyunkeys.core.BlePermissions
import com.example.baiyunkeys.core.DoorConfig
import com.example.baiyunkeys.core.DoorStore
import com.example.baiyunkeys.core.Haptics
import com.example.baiyunkeys.core.PermissionRequester
import com.example.baiyunkeys.core.Prefs
import com.example.baiyunkeys.core.SettingsStore
import com.example.baiyunkeys.core.UnlockRecord
import com.example.baiyunkeys.core.UnlockRequests
import com.example.baiyunkeys.core.UnlockService
import com.example.baiyunkeys.core.UpdateChecker
import com.example.baiyunkeys.core.asText
import com.example.baiyunkeys.core.parseTransfer
import com.example.baiyunkeys.ui.theme.BaiyunTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 首页。结构逐项对照 iOS Features/HomeView.swift：
 *
 * 顶栏左边三个（检查更新 / 蓝牙状态 / 扫码导入，长辈模式下全藏），
 * 右边三个（长辈模式 / 快速模式 / 掩码，前两个都要按住 3 秒才切换）。
 * 正文从上到下：门禁选择器、开锁区、参数卡（或空状态卡）、运行日志、开锁记录。
 */
@Composable
fun HomeScreen(
    doors: DoorStore,
    settings: SettingsStore,
    unlocker: UnlockService,
    requests: UnlockRequests,
    onGoToConfig: () -> Unit,
    onEditDoor: (String) -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val colors = BaiyunTheme.colors
    val scope = rememberCoroutineScope()

    val prefs = settings.prefs
    val current = doors.current
    val toast = rememberToastHost(dismissAfterMs = 1800L)

    var showElderSetup by remember { mutableStateOf(false) }
    var showQuickModeSetup by remember { mutableStateOf(false) }
    var showBluetoothSheet by remember { mutableStateOf(false) }
    var showImportScanSheet by remember { mutableStateOf(false) }
    var checkingUpdate by remember { mutableStateOf(false) }
    var latestRelease by remember { mutableStateOf<UpdateChecker.Release?>(null) }

    // 蓝牙那三道关（权限 / 开关 / 定位服务）的当前状况。
    // iOS 靠 CBManager 的状态回调，安卓这边只能主动查，所以状态一变就重查一次。
    var bluetoothIssue by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(unlocker.phase, showBluetoothSheet) {
        bluetoothIssue = BlePermissions.blockingIssue(context)
    }

    // 权限申请走 PermissionRequester（传统 requestPermissions + 固定小 requestCode），
    // 不用 ActivityResultLauncher —— FragmentActivity 上 registry 分配的 requestCode
    // 超过 16 位，launch() 时会崩（见 PermissionRequester 注释）。
    /** 需要权限才能做的事：没权限就申请，授权后执行 action。 */
    fun withPermissions(requestCode: Int, perms: Array<String>, action: () -> Unit) {
        if (PermissionRequester.allGranted(context, perms)) {
            action()
        } else {
            PermissionRequester.request(context, requestCode, perms) { ok ->
                bluetoothIssue = BlePermissions.blockingIssue(context)
                if (ok) action()
            }
        }
    }

    fun handleBluetoothTap() {
        com.example.baiyunkeys.core.CrashHandler.leaveBreadcrumb("点击蓝牙状态按钮")
        // 扫描页要定位权限（Manifest 未声明 neverForLocation，系统才给门锁广播）
        val perms = BlePermissions.required() + BlePermissions.scanRequired()
        withPermissions(PermissionRequester.RC_SCAN_BLE, perms) {
            showBluetoothSheet = true
        }
    }

    fun handleScanTap() {
        com.example.baiyunkeys.core.CrashHandler.leaveBreadcrumb("点击扫码导入按钮")
        withPermissions(PermissionRequester.RC_CAMERA, arrayOf(Manifest.permission.CAMERA)) {
            showImportScanSheet = true
        }
    }

    fun handleUnlockTap() {
        if (unlocker.phase.isBusy) return
        val door = doors.current
        if (door == null) {
            onGoToConfig()
            return
        }
        Haptics.tap(context, prefs.haptics)
        withPermissions(PermissionRequester.RC_UNLOCK_BLE, BlePermissions.required()) {
            unlocker.unlock(door, doors, settings)
        }
    }

    fun handleElderLongPress() {
        if (prefs.elderMode) {
            settings.update { it.copy(elderMode = false) }
            toast.show("已关闭长辈模式")
        } else {
            showElderSetup = true
            Haptics.tap(context, prefs.haptics)
        }
    }

    fun handleQuickModeLongPress() {
        if (prefs.autoUnlockOnForeground) {
            settings.update { it.copy(autoUnlockOnForeground = false) }
            toast.show("已关闭快速模式")
        } else {
            showQuickModeSetup = true
            Haptics.tap(context, prefs.haptics)
        }
    }

    /** 启动后静默检查：满 6 小时才请求，有新版只亮红点，不弹窗不提示。失败静默。 */
    fun silentCheckForUpdateIfNeeded() {
        if (!prefs.autoCheckUpdate) return
        val now = System.currentTimeMillis()
        if (prefs.lastUpdateCheckAt > 0 &&
            now - prefs.lastUpdateCheckAt < Prefs.UPDATE_CHECK_INTERVAL_MS
        ) return
        settings.update { it.copy(lastUpdateCheckAt = now) }
        scope.launch {
            try {
                val release = UpdateChecker.fetchLatest()
                val hasNew = UpdateChecker.isNewer(release.tag, BuildConfig.VERSION_NAME)
                settings.update { it.copy(updateBadge = hasNew) }
            } catch (_: Exception) {
                // 静默失败：不动 badge，也不提示
            }
        }
    }

    // 冷启动时静默查一次更新（6 小时节流，可关）。放在函数定义之后：
    // Kotlin 局部函数必须先声明后使用。
    LaunchedEffect(Unit) { silentCheckForUpdateIfNeeded() }

    fun checkForUpdate() {
        if (checkingUpdate) return
        scope.launch {
            checkingUpdate = true
            Haptics.tap(context, prefs.haptics)
            try {
                val release = UpdateChecker.fetchLatest()
                settings.update {
                    it.copy(lastUpdateCheckAt = System.currentTimeMillis(), updateBadge = false)
                }
                if (UpdateChecker.isNewer(release.tag, BuildConfig.VERSION_NAME)) {
                    Haptics.notify(context, true, prefs.haptics)
                    latestRelease = release
                } else {
                    toast.show("已是最新版本 v" + BuildConfig.VERSION_NAME)
                }
            } catch (failure: Exception) {
                toast.show("检查更新失败：" + (failure.message ?: "请稍后重试"), isError = true)
            }
            checkingUpdate = false
        }
    }

    // 磁贴 / 直达链接 / 桌面快捷方式拉起来的开锁请求
    LaunchedEffect(requests.pendingDoorId, doors.loaded) {
        if (!doors.loaded) return@LaunchedEffect
        val requested = requests.consume() ?: return@LaunchedEffect

        // 空串或找不到的 id 都回落到当前选中项，与 iOS 一致
        val target = doors.doors.firstOrNull { it.id == requested }
            ?: doors.current
            ?: return@LaunchedEffect

        doors.select(target.id)

        // 关键：consume() 清空 pendingDoorId 会改变上面 LaunchedEffect 的 key，
        // 导致这个协程被取消——delay 和权限回调里的开锁就跟着没了，表现就是
        // 「长按进了 App 却不开锁」。改用独立的 scope.launch，不受 LaunchedEffect
        // 取消影响，一次请求只消费一次、开锁照常跑完。
        scope.launch {
            delay(300)
            // 和手动点开锁走同一条权限路径：没权限就申请，申请通过后开锁。
            withPermissions(PermissionRequester.RC_UNLOCK_BLE, BlePermissions.required()) {
                unlocker.unlock(target, doors, settings)
            }
        }
    }

    if (showElderSetup) {
        ElderSetupSheet(
            initialLockSelector = prefs.elderLocksDoorSelector,
            initialHideLogs = prefs.elderHidesLogs,
            initialHideHistory = prefs.elderHidesHistory,
            onConfirm = { lockSelector, hideLogs, hideHistory ->
                showElderSetup = false
                settings.update {
                    it.copy(
                        elderMode = true,
                        elderLocksDoorSelector = lockSelector,
                        elderHidesLogs = hideLogs,
                        elderHidesHistory = hideHistory,
                    )
                }
                toast.show("已开启长辈模式")
            },
            onDismiss = { showElderSetup = false },
        )
    }

    if (showQuickModeSetup) {
        QuickModeSetupSheet(
            onConfirm = {
                showQuickModeSetup = false
                settings.update { it.copy(autoUnlockOnForeground = true) }
                toast.show("已开启快速模式")
            },
            onDismiss = { showQuickModeSetup = false },
        )
    }

    if (showBluetoothSheet) {
        BluetoothScanSheet(
            fallbackStatus = bluetoothIssue ?: "蓝牙就绪",
            doors = doors.doors,
            onDismiss = { showBluetoothSheet = false },
        )
    }

    if (showImportScanSheet) {
        ImportSheet(
            initialMode = TransferMode.QR,
            onImport = { text ->
                val parsed = parseTransfer(text)
                if (parsed.isEmpty()) {
                    toast.show("未能从内容识别出门禁参数", isError = true)
                    false
                } else {
                    val added = doors.merge(parsed)
                    toast.show("识别 " + parsed.size + " 条，新增 " + added + " 条")
                    true
                }
            },
            onRequestCamera = {
                withPermissions(PermissionRequester.RC_CAMERA, arrayOf(Manifest.permission.CAMERA)) {}
            },
            onDismiss = { showImportScanSheet = false },
        )
    }

    latestRelease?.let { release ->
        UpdateSheet(release = release, onDismiss = { latestRelease = null })
    }

    PageScaffold(
        title = "白云钥匙",
        navigationIcon = {
            // 长辈模式下左边这三个全部藏起来，和 iOS 一样
            if (!prefs.elderMode) {
                Row {
                    ToolbarButton(
                        icon = Icons.Filled.Refresh,
                        label = "检查更新",
                        tint = colors.textSecondary,
                        iconSize = 24.dp, // 刷新图形偏细，放大一点和其它图标视觉齐平
                        enabled = !checkingUpdate,
                        spinning = checkingUpdate,
                        badge = prefs.updateBadge,
                        onClick = { checkForUpdate() },
                    )
                    ToolbarButton(
                        icon = Icons.Filled.Bluetooth,
                        label = "蓝牙状态",
                        tint = colors.textSecondary,
                        onClick = { handleBluetoothTap() },
                    )
                    ToolbarButton(
                        icon = ScanLineIcon,
                        label = "扫码导入",
                        tint = colors.textSecondary,
                        onClick = { handleScanTap() },
                    )
                }
            }
        },
        actions = {
            // 长辈模式：开和关都要按住 3 秒，短按只提示怎么操作
            ToolbarButton(
                icon = Icons.Filled.PanTool,
                label = "长辈模式",
                tint = if (prefs.elderMode) colors.brand else colors.textSecondary,
                // 手掌图形饱满，比其它图标显大，缩一点才视觉齐平
                iconSize = 19.dp,
                modifier = Modifier.holdToTrigger(
                    onTap = { toast.show("长按 3 秒切换长辈模式") },
                    onLongPress = { handleElderLongPress() },
                ),
            )
            // 快速模式：同样按住 3 秒，开启前先弹说明
            ToolbarButton(
                icon = Icons.Filled.Bolt,
                label = "快速模式",
                tint = if (prefs.autoUnlockOnForeground) colors.brand else colors.textSecondary,
                // 闪电图形细长显小，放大一点
                iconSize = 26.dp,
                modifier = Modifier.holdToTrigger(
                    onTap = { toast.show("长按 3 秒切换快速模式") },
                    onLongPress = { handleQuickModeLongPress() },
                ),
            )
            ToolbarButton(
                icon = if (prefs.hideSensitive) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                label = "掩码显示",
                tint = colors.textSecondary,
                onClick = {
                    settings.update { it.copy(hideSensitive = !it.hideSensitive) }
                    Haptics.tap(context, prefs.haptics)
                },
            )
        },
        overlay = { ToastOverlay(toast) },
    ) {
        DoorSelector(
            doors = doors,
            unlocker = unlocker,
            locked = prefs.elderMode && prefs.elderLocksDoorSelector,
            showConfigButton = !prefs.elderMode,
            onGoToConfig = onGoToConfig,
        )

        UnlockSection(
            unlocker = unlocker,
            enabled = current?.canUnlock == true,
            bluetoothIssue = bluetoothIssue,
            onUnlock = { handleUnlockTap() },
        )

        if (current != null) {
            ParameterCard(
                door = current,
                hideSensitive = prefs.hideSensitive,
                elderMode = prefs.elderMode,
                onEdit = { onEditDoor(current.id) },
            )
        } else {
            Card {
                EmptyStateView(
                    icon = KeySlashIcon,
                    title = "尚未配置门禁",
                    message = "到「配置」页新增一套参数，或导入已有配置。",
                )
                FilledButton(
                    title = "去配置",
                    icon = Icons.Filled.ArrowForward,
                    onClick = onGoToConfig,
                )
            }
        }

        if (!(prefs.elderMode && prefs.elderHidesLogs)) {
            LogCard(
                unlocker = unlocker,
                expanded = prefs.showLogsExpanded,
                elderMode = prefs.elderMode,
                onToggle = { on -> settings.update { it.copy(showLogsExpanded = on) } },
                onCopy = {
                    clipboard.setText(AnnotatedString(unlocker.logText))
                    Haptics.notify(context, true, prefs.haptics)
                },
            )
        }

        if (!(prefs.elderMode && prefs.elderHidesHistory)) {
            HistoryCard(
                history = settings.history,
                expanded = prefs.showHistoryExpanded,
                elderMode = prefs.elderMode,
                onToggle = { on -> settings.update { it.copy(showHistoryExpanded = on) } },
                onCopy = {
                    clipboard.setText(AnnotatedString(
                        settings.history.take(HISTORY_SHOWN_LIMIT).asText()
                    ))
                    Haptics.notify(context, true, prefs.haptics)
                },
                onDelete = { id -> settings.deleteUnlock(id) },
                onClear = { settings.clearHistory() },
            )
        }
    }
}

/** 顶栏那种只有图标的按钮。[spinning] 给「检查更新」转圈用。 */
@Composable
private fun ToolbarButton(
    icon: ImageVector,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    spinning: Boolean = false,
    badge: Boolean = false,
    iconSize: androidx.compose.ui.unit.Dp = ToolbarIconSize,
    onClick: (() -> Unit)? = null,
) {
    val angle = if (spinning) {
        val transition = rememberInfiniteTransition(label = "spin")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(1000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "angle",
        )
        value
    } else {
        0f
    }

    Box(
        modifier = modifier
            .size(ToolbarButtonSize)
            .then(
                if (onClick != null) Modifier.clickable(
                    enabled = enabled,
                    interactionSource = androidx.compose.foundation.interaction.MutableInteractionSource(),
                    indication = null,
                    onClick = onClick,
                ) else Modifier
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (enabled) tint else tint.copy(alpha = 0.4f),
            modifier = Modifier
                .size(iconSize)
                .rotate(angle),
        )
        if (badge) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(8.dp)
                    .background(BaiyunTheme.colors.danger, RoundedCornerShape(50)),
            )
        }
    }
}

/**
 * 门禁选择器：一条高 54、圆角 18 的下拉行 + 右边一枚 54x54 的「去配置」方钮。
 * 和 iOS 的 doorSelector 一样 —— 两者是并排的，不是上下叠。
 */
@Composable
private fun DoorSelector(
    doors: DoorStore,
    unlocker: UnlockService,
    locked: Boolean,
    showConfigButton: Boolean,
    onGoToConfig: () -> Unit,
) {
    val colors = BaiyunTheme.colors
    var open by remember { mutableStateOf(false) }
    val current = doors.current

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .background(colors.surface, RoundedCornerShape(18.dp))
                    .border(1.dp, colors.separator, RoundedCornerShape(18.dp))
                    .noRippleClickable(enabled = !locked) { open = true }
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.MeetingRoom,
                    contentDescription = null,
                    tint = colors.brand,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = current?.displayName ?: "未配置门禁",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                // 禁用状态下改用锁形图标，提示不可点击
                Icon(
                    imageVector = if (locked) Icons.Filled.Lock else Icons.Filled.UnfoldMore,
                    contentDescription = null,
                    tint = colors.textTertiary,
                    modifier = Modifier.size(14.dp),
                )
            }

            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                if (doors.doors.isEmpty()) {
                    DropdownMenuItem(
                        text = { Text("暂无门禁", fontSize = 13.sp) },
                        onClick = { open = false },
                        enabled = false,
                    )
                }
                for (door in doors.doors) {
                    DropdownMenuItem(
                        text = { Text(door.displayName) },
                        leadingIcon = {
                            Icon(
                                imageVector = if (door.id == current?.id) Icons.Filled.Check
                                else Icons.Filled.MeetingRoom,
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            open = false
                            doors.select(door.id)
                            unlocker.reset()
                        },
                    )
                }
            }
        }

        if (showConfigButton) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .background(colors.infoSoft, RoundedCornerShape(18.dp))
                    .noRippleClickable(onClick = onGoToConfig),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Tune,
                    contentDescription = "去配置",
                    tint = colors.info,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/** 开锁区：大圆按钮 + 状态文字 + 忙碌时的「中断」+ 蓝牙问题横幅。 */
@Composable
private fun UnlockSection(
    unlocker: UnlockService,
    enabled: Boolean,
    bluetoothIssue: String?,
    onUnlock: () -> Unit,
) {
    val colors = BaiyunTheme.colors
    val statusColor = when (unlocker.phase) {
        UnlockService.Phase.SUCCESS -> colors.brand
        UnlockService.Phase.FAILURE -> colors.danger
        else -> colors.textSecondary
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        UnlockButton(phase = unlocker.phase, enabled = enabled, onClick = onUnlock)

        Text(
            text = unlocker.statusText,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = statusColor,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 40.dp)
                .padding(horizontal = 8.dp),
        )

        if (unlocker.phase.isBusy) {
            QuietButton(
                title = "中断",
                icon = Icons.Filled.Stop,
                tint = colors.danger,
                onClick = { unlocker.cancel() },
            )
        }

        if (bluetoothIssue != null && !unlocker.phase.isBusy) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.warn.copy(alpha = 0.1f), RoundedCornerShape(14.dp))
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = colors.warn,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = bluetoothIssue,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.warn,
                )
            }
        }
    }
}

/** 当前门禁参数卡。MAC 和蓝牙名并排两列，下面是 Key，再下面一行标签 + 编辑。 */
@Composable
private fun ParameterCard(
    door: DoorConfig,
    hideSensitive: Boolean,
    elderMode: Boolean,
    onEdit: () -> Unit,
) {
    val colors = BaiyunTheme.colors

    Card {
        CardHeader(
            title = "当前门禁参数",
            subtitle = if (door.isUsable) "参数完整，可以开锁" else "参数不完整，请补全后再试",
            icon = Icons.Filled.VpnKey,
        )

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            KeyValueRow(
                label = "门禁 MAC",
                value = door.maskedMac(hideSensitive),
                modifier = Modifier.weight(1f),
            )
            KeyValueRow(
                label = "蓝牙名称",
                value = door.bluetoothName.ifEmpty { "未填写" },
                modifier = Modifier.weight(1f),
            )
        }
        KeyValueRow(label = "门禁 Key", value = door.maskedKey(hideSensitive))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Badge("BLE", colors.info)
            if (door.cachedDeviceAddress != null) {
                Badge("已缓存设备", colors.brand)
            }
            if (!door.isUsable) {
                Badge("参数缺失", colors.danger)
            }
            Spacer(Modifier.weight(1f))
            if (!elderMode) {
                QuietButton(
                    title = "编辑",
                    icon = Icons.Filled.Edit,
                    tint = colors.info,
                    onClick = onEdit,
                )
            }
        }
    }
}

/** 运行日志卡。展开后是一个高 240 的内滚动盒子，新日志自动滚到底。 */
@Composable
private fun LogCard(
    unlocker: UnlockService,
    expanded: Boolean,
    elderMode: Boolean,
    onToggle: (Boolean) -> Unit,
    onCopy: () -> Unit,
) {
    val colors = BaiyunTheme.colors
    val innerScroll = rememberScrollState()

    LaunchedEffect(unlocker.logs.size, expanded) {
        if (expanded && unlocker.logs.isNotEmpty()) {
            innerScroll.animateScrollTo(innerScroll.maxValue)
        }
    }

    Card {
        CollapsibleHeader(
            title = "运行日志",
            subtitle = "开锁过程的逐步记录",
            icon = Icons.Filled.Notes,
            tint = colors.info,
            expanded = expanded,
            onToggle = onToggle,
        )

        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (unlocker.logs.isEmpty()) {
                    Text(
                        text = "暂无日志。点击开锁后，过程会实时显示在这里。",
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = colors.textSecondary,
                    )
                } else {
                    // 灰底单独放在 Box 上并裁剪成圆角，滚动只作用在里面的 Column。
                    // 这样背景固定在 240dp 的盒子上，不会被滚动内容顶掉。
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(240.dp)
                            .background(colors.surfaceAlt, RoundedCornerShape(14.dp)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(innerScroll)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            for (line in unlocker.logs) {
                                LogRow(line)
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        QuietButton(
                            title = "复制日志",
                            icon = Icons.Filled.ContentCopy,
                            tint = colors.info,
                            onClick = onCopy,
                        )
                        if (!elderMode) {
                            QuietButton(
                                title = "清空",
                                icon = Icons.Filled.Delete,
                                tint = colors.textSecondary,
                                onClick = { unlocker.clearLogs() },
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 一条日志：第 1 行时间 + 级别（info 绿 / warn 橙 / error 红 / debug 灰），
 * 第 2 行完整消息，独占整行、可换行。和 iOS 的 logRow 一样 ——
 * 挤在一行里消息会被压得看不清。
 */
@Composable
private fun LogRow(line: UnlockService.LogLine) {
    val colors = BaiyunTheme.colors
    val levelColor = when (line.level) {
        UnlockService.LogLevel.INFO -> colors.brand
        UnlockService.LogLevel.WARN -> colors.warn
        UnlockService.LogLevel.ERROR -> colors.danger
        UnlockService.LogLevel.DEBUG -> colors.textTertiary
    }

    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = line.time,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = colors.textTertiary,
            )
            Text(
                text = line.level.name,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = levelColor,
            )
        }
        Text(
            text = line.text,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            fontFamily = FontFamily.Monospace,
            color = colors.textPrimary,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 开锁记录卡。没有记录时整张卡不显示，和 iOS 一样。 */
@Composable
private fun HistoryCard(
    history: List<UnlockRecord>,
    expanded: Boolean,
    elderMode: Boolean,
    onToggle: (Boolean) -> Unit,
    onCopy: () -> Unit,
    onDelete: (String) -> Unit,
    onClear: () -> Unit,
) {
    if (history.isEmpty()) return

    val colors = BaiyunTheme.colors
    val shown = history.take(HISTORY_SHOWN_LIMIT)

    Card {
        CollapsibleHeader(
            title = "开锁记录",
            subtitle = "最近 " + shown.size + " 条",
            icon = Icons.Filled.History,
            tint = colors.textSecondary,
            expanded = expanded,
            onToggle = onToggle,
        )

        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp)
                        .background(colors.surfaceAlt, RoundedCornerShape(14.dp)),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        for (record in shown) {
                            HistoryRow(
                                record = record,
                                elderMode = elderMode,
                                onDelete = { onDelete(record.id) },
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuietButton(
                        title = "复制记录",
                        icon = Icons.Filled.ContentCopy,
                        tint = colors.info,
                        onClick = onCopy,
                    )
                    if (!elderMode) {
                        QuietButton(
                            title = "清空",
                            icon = Icons.Filled.Delete,
                            tint = colors.textSecondary,
                            onClick = onClear,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 一条开锁记录：第 1 行对勾 / 叉 + 门禁名，第 2 行「时间 · 结果消息」，
 * 右边一个删除按钮。无论成败都显示消息 —— 失败的原因才是最该看到的。
 */
@Composable
private fun HistoryRow(record: UnlockRecord, elderMode: Boolean, onDelete: () -> Unit) {
    val colors = BaiyunTheme.colors
    val name = record.doorName.ifEmpty { "门禁" }
    val time = record.formattedTime()
    val detail = if (record.message.isEmpty()) time else time + " · " + record.message

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = if (record.ok) "✓" else "✗",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (record.ok) colors.brand else colors.danger,
                    modifier = Modifier.width(14.dp),
                )
                Text(
                    text = name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                    maxLines = 1,
                )
            }
            Text(
                text = detail,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = colors.textSecondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp),
            )
        }

        if (!elderMode) {
            Icon(
                imageVector = Icons.Filled.Cancel,
                contentDescription = "删除这条记录",
                tint = colors.textTertiary,
                modifier = Modifier
                    .size(18.dp)
                    .noRippleClickable(onClick = onDelete),
            )
        }
    }
}

/** 可收起卡片的标题行：整行可点，右边一枚会翻转的箭头。 */
@Composable
private fun CollapsibleHeader(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    expanded: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    val colors = BaiyunTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .noRippleClickable { onToggle(!expanded) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CardHeader(
            title = title,
            subtitle = subtitle,
            icon = icon,
            tint = tint,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.Filled.ExpandMore,
            contentDescription = if (expanded) "收起" else "展开",
            tint = colors.textTertiary,
            modifier = Modifier
                .size(16.dp)
                .rotate(if (expanded) 180f else 0f),
        )
    }
}

/** 首页记录列表最多展示多少条，和 iOS 的 historyShownLimit 一致。 */
private const val HISTORY_SHOWN_LIMIT = 20
