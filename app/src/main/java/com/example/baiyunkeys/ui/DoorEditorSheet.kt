package com.example.baiyunkeys.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalContext
import com.example.baiyunkeys.core.Haptics
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.baiyunkeys.core.BleProtocol
import com.example.baiyunkeys.core.DoorConfig
import com.example.baiyunkeys.core.Hex
import com.example.baiyunkeys.ui.theme.BaiyunTheme

/**
 * 门禁编辑器。对照 iOS `Features/DoorEditorView.swift` ——
 * 它在那边是一张**盖住整屏的 sheet**，有自己的「取消 / 保存」导航栏，
 * 不是嵌在配置页里的一张卡。
 *
 * 蓝牙名变化时会自动反推 MAC；用户手动改过 MAC 之后就不再覆盖。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DoorEditorSheet(
    config: DoorConfig,
    onSave: (DoorConfig) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = BaiyunTheme.colors
    val context = LocalContext.current

    var name by remember { mutableStateOf(config.name) }
    var mac by remember { mutableStateOf(config.mac) }
    var key by remember { mutableStateOf(config.key) }
    var bluetoothName by remember { mutableStateOf(config.bluetoothName) }
    // 由蓝牙名推出来、并已写进 mac 的值。用户手动改动后清空，之后不再覆盖。
    var autoFilledMac by remember { mutableStateOf<String?>(null) }

    val macValid = Hex.isValidMac(Hex.formatMac(mac))
    val macAutoFilled = autoFilledMac != null && mac == autoFilledMac
    val keyValid = Hex.isValidKey(key)
    val canSave = name.isNotBlank() && macValid && keyValid && bluetoothName.isNotBlank()

    fun updateBluetoothName(value: String) {
        bluetoothName = value

        // MAC 还空着（或还是上次自动填的）才覆盖
        val trimmed = mac.trim()
        val canOverride = trimmed.isEmpty() || (autoFilledMac != null && trimmed == autoFilledMac)
        if (!canOverride) return

        val derived = BleProtocol.macFromBluetoothName(value)
        if (derived != null) {
            mac = derived
            autoFilledMac = derived
        } else if (autoFilledMac != null) {
            // 蓝牙名被清空或改短了，把之前自动填的 MAC 也一并清掉
            mac = ""
            autoFilledMac = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            // 和 FullScreenSheet 一致：Dialog 真正 edge-to-edge，
            // topBar 自己加 statusBarsPadding，避免 Scaffold 重复扣状态栏高度
            // 把底部内容挤出屏幕。
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = colors.background) {
            // 不用 Scaffold：contentWindowInsets(0) 时 topBar 高度没计入内容区，
            // 内容会从顶部开始和标题栏重叠。用 Column 手动分栏，位置可控。
            Column(modifier = Modifier.fillMaxSize()) {
                // 标题栏：外层吃状态栏，内层 56dp 导航栏本体。
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding(),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (config.name.isEmpty()) "新增门禁" else "编辑门禁",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                        )
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp),
                        ) {
                            Text("取消", color = colors.brand)
                        }
                        TextButton(
                            enabled = canSave,
                            onClick = {
                                onSave(
                                    config.copy(
                                        name = name,
                                        mac = Hex.formatMac(mac),
                                        key = Hex.sanitizeKey(key),
                                        bluetoothName = bluetoothName.trim().uppercase(),
                                    )
                                )
                                Haptics.notify(context, true, Haptics.enabled)
                            },
                            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 8.dp),
                        ) {
                            Text(
                                text = "保存",
                                fontWeight = FontWeight.SemiBold,
                                color = if (canSave) colors.brand else colors.textTertiary,
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .navigationBarsPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(
                            horizontal = BaiyunTheme.dimens.pagePadding,
                            vertical = 8.dp,
                        ),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    Card {
                        CardHeader(
                            title = "蓝牙门禁参数",
                            subtitle = "对应官方数据表中的字段",
                            icon = Icons.Filled.VpnKey,
                            // iOS key.fill 钥匙朝下，Material 的 VpnKey 默认朝右，转过来
                            iconRotation = 90f,
                        )

                        FlatField(
                            title = "门禁名称",
                            value = name,
                            onValueChange = { name = it },
                            placeholder = "如 一号楼大门",
                        )

                        FlatField(
                            title = "门禁 MAC",
                            hint = "macNum",
                            value = mac,
                            onValueChange = { value ->
                                // 用户手动改过 MAC 后就不再自动覆盖
                                if (autoFilledMac != null && value != autoFilledMac) {
                                    autoFilledMac = null
                                }
                                mac = value
                            },
                            placeholder = "AA:BB:CC:DD:EE:FF",
                            monospaced = true,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Characters,
                            ),
                        )
                        ValidationHint(
                            ok = macValid,
                            text = if (macValid) {
                                if (macAutoFilled) "已按蓝牙名自动填入，前两段不参与开锁"
                                else "格式正确"
                            } else {
                                "需为 6 组两位十六进制，冒号可省略"
                            },
                        )

                        FlatField(
                            title = "门禁 Key",
                            hint = "productKey",
                            value = key,
                            onValueChange = { key = it },
                            placeholder = "16~32 位十六进制",
                            monospaced = true,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Characters,
                            ),
                        )
                        ValidationHint(
                            ok = keyValid,
                            text = if (keyValid) {
                                "格式正确（" + Hex.sanitizeKey(key).length + " 位）"
                            } else {
                                "需为 16~32 位偶数长度十六进制"
                            },
                        )

                        FlatField(
                            title = "蓝牙名称",
                            hint = "bluetoothName · 跨端必填",
                            value = bluetoothName,
                            onValueChange = { updateBluetoothName(it) },
                            placeholder = "如 BY44C49056B",
                            monospaced = true,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Characters,
                            ),
                        )
                    }

                    Card {
                        CardHeader(
                            title = "蓝牙名称这一项",
                            icon = Icons.Filled.Info,
                            tint = colors.info,
                        )
                        NoteText("安卓拿得到外设的真实 MAC，扫描阶段不靠名字也能认出门锁，所以这一项不填通常也开得了。但 iOS 的 CoreBluetooth 和浏览器的 Web Bluetooth 都读不到 MAC，只能靠广播名定位，对那两端是必填项。另外，如果这里的 MAC 是由蓝牙名反推出来的（前两字节补的 0），安卓也只能靠名字匹配。为了三端互通，建议照填。")
                    }
                }
            }
        }
    }
}
