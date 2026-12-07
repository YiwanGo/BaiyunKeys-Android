package com.example.baiyunkeys.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.baiyunkeys.core.BlePermissions
import com.example.baiyunkeys.core.NearbyScanner
import com.example.baiyunkeys.ui.theme.BaiyunTheme

/**
 * 顶栏蓝牙按钮点开的弹窗。照 iOS `Features/BluetoothScanSheet.swift`：
 * 现场扫描周围广播，按 RSSI 从强到弱列出来。**不发起连接**、也不干扰开锁流程 ——
 * 它只负责回答「门锁到底在不在广播」。
 */
@Composable
fun BluetoothScanSheet(
    fallbackStatus: String,
    doors: List<com.example.baiyunkeys.core.DoorConfig> = emptyList(),
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = BaiyunTheme.colors
    val scanner = remember { NearbyScanner(context.applicationContext) }

    // 权限已在首页申请好才进到这里，Dialog 内不再碰权限申请
    // （Dialog 是独立 window，在里面 launch 权限请求会在某些机型上崩）。
    LaunchedEffect(Unit) {
        com.example.baiyunkeys.core.CrashHandler.leaveBreadcrumb("蓝牙扫描页 start")
        runCatching { scanner.start() }
    }
    DisposableEffect(Unit) {
        onDispose { scanner.stop() }
    }

    val sorted = scanner.discoveries.sortedByDescending { it.rssi }

    FullScreenSheet(title = "蓝牙扫描", onDismiss = onDismiss) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (scanner.scanning) Icons.Filled.RssFeed
                else Icons.Filled.Bluetooth,
                contentDescription = null,
                tint = if (scanner.scanning) colors.brand else colors.textSecondary,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = if (scanner.scanning) {
                    "扫描中…共 " + scanner.discoveries.size + " 台"
                } else {
                    fallbackStatus
                },
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                color = colors.textSecondary,
            )
        }

        val issue = scanner.issue
        when {
            issue != null -> NoteText(text = issue, color = colors.danger)

            sorted.isEmpty() -> Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 30.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(color = colors.brand, modifier = Modifier.size(28.dp))
                Text(
                    text = "尚未扫描到设备，靠近门锁再看看。",
                    fontSize = 12.sp,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }

            else -> {
                // 撑满剩余高度 + 内部滚动：外层内容区已定高，这里 weight 能正确
                // 分配；列表长时内部滚动，底部 RSSI 说明固定排在下方。
                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    Column(
                        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (device in sorted) {
                            DeviceRow(device, matchingNames(device, doors))
                        }
                    }
                }
                Text(
                    text = "RSSI 越接近 0 越近；小于 -80 dBm 就比较远。\n带勾的是能匹配你已配置门禁的设备。",
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** 这台设备能匹配到的门禁名（可能多套）。 */
private fun matchingNames(
    device: NearbyScanner.Discovery,
    doors: List<com.example.baiyunkeys.core.DoorConfig>,
): List<String> = doors.filter { device.matches(it) }.map { it.displayName }

@Composable
private fun DeviceRow(device: NearbyScanner.Discovery, matchedDoors: List<String> = emptyList()) {
    val colors = BaiyunTheme.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceAlt, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SignalBars(device.rssi)

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = device.displayName,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                    maxLines = 1,
                )
                if (matchedDoors.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "可匹配门禁",
                        tint = colors.brand,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
            // iOS 那边显示 CoreBluetooth 的随机 UUID，安卓直接有真实地址
            Text(
                text = device.address,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                color = colors.textTertiary,
                maxLines = 1,
            )
            if (matchedDoors.isNotEmpty()) {
                Text(
                    text = "可匹配：" + matchedDoors.joinToString("、"),
                    fontSize = 11.sp,
                    color = colors.brand,
                    maxLines = 2,
                )
            }
        }

        Text(
            text = device.rssi.toString() + " dBm",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            color = rssiColor(device.rssi),
        )
    }
}

/** 四格信号条，分档和 iOS 的 signalIcon 一致。 */
@Composable
private fun SignalBars(rssi: Int) {
    val colors = BaiyunTheme.colors
    val level = when {
        rssi >= -55 -> 4
        rssi >= -70 -> 3
        rssi >= -85 -> 2
        else -> 1
    }
    val active = rssiColor(rssi)

    Row(
        modifier = Modifier.width(26.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (index in 1..4) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height((4 + index * 3).dp)
                    .background(
                        color = if (index <= level) active else colors.textTertiary.copy(alpha = 0.3f),
                        shape = RoundedCornerShape(1.5.dp),
                    )
            )
        }
    }
}

@Composable
private fun rssiColor(rssi: Int): Color {
    val colors = BaiyunTheme.colors
    return when {
        rssi >= -55 -> colors.brand
        rssi >= -75 -> colors.info
        rssi >= -90 -> colors.warn
        else -> colors.danger
    }
}
