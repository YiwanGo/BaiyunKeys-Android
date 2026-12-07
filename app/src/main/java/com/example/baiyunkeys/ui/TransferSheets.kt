package com.example.baiyunkeys.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.baiyunkeys.core.DoorConfig
import com.example.baiyunkeys.core.formatDoorText
import com.example.baiyunkeys.ui.theme.BaiyunTheme

/** 导入 / 导出的两种方式。对照 iOS `TransferMode`。 */
enum class TransferMode(val label: String) {
    TEXT("文本"),
    QR("二维码"),
}

/**
 * 导入弹窗：文本粘贴或扫码。对照 iOS `ImportSheet`。
 *
 * [onImport] 返回 true 表示识别成功、弹窗关闭；false 表示没识别出参数，
 * 弹窗保留让人改内容再试 —— 和 iOS 的约定一致。
 */
@Composable
fun ImportSheet(
    onImport: (String) -> Boolean,
    onDismiss: () -> Unit,
    onRequestCamera: () -> Unit,
    initialMode: TransferMode = TransferMode.TEXT,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val colors = BaiyunTheme.colors

    var mode by remember { mutableStateOf(initialMode) }
    var pasted by remember { mutableStateOf("") }

    // 权限由外部页面（HomeScreen / ConfigScreen）的唯一 launcher 申请，
    // 这里不注册 launcher —— 同页面多个 launcher 在 FragmentActivity 上会
    // 因 requestCode 超过 16 位而崩溃。每次重组直接读系统权限状态即可。
    val cameraGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED

    FullScreenSheet(title = "导入门禁", onDismiss = onDismiss) {
        SegmentedPicker(
            options = TransferMode.entries.toList(),
            current = mode,
            label = { it.label },
            onPick = { picked ->
                mode = picked
                if (picked == TransferMode.QR && !cameraGranted) onRequestCamera()
            },
        )

        when (mode) {
            TransferMode.TEXT -> {
                NoteText("粘贴从本 App 或网页版导出的门禁参数文本。", size = 12)

                // 撑满剩余高度：weight 分配空间（外层内容区已定为全屏高度），
                // BasicTextField 内部自己滚动承载长文本。底部按钮固定排在后面。
                FlatTextArea(
                    value = pasted,
                    onValueChange = { pasted = it },
                    modifier = Modifier.weight(1f),
                    fillHeight = true,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuietButton(
                        title = "从剪贴板粘贴",
                        icon = Icons.Filled.ContentPaste,
                        tint = colors.textSecondary,
                        onClick = {
                            clipboard.getText()?.text?.takeIf { it.isNotEmpty() }?.let { pasted = it }
                        },
                    )
                    Spacer(Modifier.weight(1f))
                }

                FilledButton(
                    title = "导入",
                    icon = Icons.Filled.FileDownload,
                    enabled = pasted.isNotBlank(),
                    onClick = { if (onImport(pasted)) onDismiss() },
                )
            }

            TransferMode.QR -> {
                if (cameraGranted) {
                    // 撑满剩余高度：weight 分配空间，说明文字固定排在下方。
                    Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                        QrScannerView(
                            onScan = { payload -> onImport(payload) },
                            onDismiss = onDismiss,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.Black),
                        )
                    }
                    NoteText("对准另一台设备的导出二维码即可自动识别。", size = 12)
                } else {
                    NoteText(
                        text = "没有相机权限，扫不了码。点下面的按钮授权，或改用文本模式。",
                        color = colors.danger,
                    )
                    QuietButton(
                        title = "授权相机",
                        icon = Icons.Filled.PhotoCamera,
                        tint = colors.info,
                        onClick = onRequestCamera,
                    )
                }
            }
        }
    }
}

/**
 * 导出弹窗：文本预览 + 复制，或者显示二维码给另一台设备扫。
 * 对照 iOS `ExportSheet`。
 */
@Composable
fun ExportSheet(
    text: String,
    doorCount: Int,
    onDismiss: () -> Unit,
    onCopied: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val colors = BaiyunTheme.colors
    var mode by remember { mutableStateOf(TransferMode.TEXT) }

    FullScreenSheet(title = "导出门禁", onDismiss = onDismiss) {
        NoteText(
            text = "共 " + doorCount + " 套门禁参数。含门禁 Key，等同实体钥匙，请勿发到聊天群或公开位置。",
            size = 12,
        )

        SegmentedPicker(
            options = TransferMode.entries.toList(),
            current = mode,
            label = { it.label },
            onPick = { mode = it },
        )

        when (mode) {
            TransferMode.TEXT -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .background(colors.surfaceAlt, RoundedCornerShape(14.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                ) {
                    // iOS 用 .textSelection(.enabled)，这里让导出文本能长按选中复制
                    SelectionContainer {
                        Text(
                            text = text,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            fontFamily = FontFamily.Monospace,
                            color = colors.textPrimary,
                        )
                    }
                }

                FilledButton(
                    title = "复制到剪贴板",
                    icon = Icons.Filled.ContentCopy,
                    tint = colors.info,
                    onClick = {
                        clipboard.setText(AnnotatedString(text))
                        onCopied()
                        onDismiss()
                    },
                )
            }

            TransferMode.QR -> {
                QrImage(payload = text)
                NoteText(
                    text = "让另一台设备用「导入 → 二维码」对准即可。门禁多时二维码会很密，靠近扫。",
                    size = 12,
                )
            }
        }
    }
}

/** 单套门禁的二维码。对照 iOS `DoorQRSheet`。 */
@Composable
fun DoorQrSheet(door: DoorConfig, onDismiss: () -> Unit) {
    val colors = BaiyunTheme.colors
    val payload = remember(door) { formatDoorText(door) }

    FullScreenSheet(title = "二维码", onDismiss = onDismiss) {
        Text(
            text = door.displayName,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        // 和 iOS 一致：标题 → 二维码 → 说明 → Spacer。二维码固定最大宽度、
        // 按内容高度，不留一大块空白撑满屏幕，说明文字紧随其后。
        QrImage(payload = payload, maxWidth = 280.dp)
        NoteText(
            text = "另一台设备用「导入 → 二维码」对准即可拿到这套参数。含门禁 Key，等同实体钥匙。",
            size = 12,
            color = colors.textSecondary,
        )
    }
}

/**
 * 分段选择器。iOS 那边用的是 `.pickerStyle(.segmented)`，M3 的
 * SegmentedButton 视觉上更圆更大，这里自己拼一条贴近 iOS 的。
 */
@Composable
fun <T> SegmentedPicker(
    options: List<T>,
    current: T,
    label: (T) -> String,
    onPick: (T) -> Unit,
) {
    val colors = BaiyunTheme.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceAlt, RoundedCornerShape(10.dp))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (option in options) {
            val selected = option == current
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(32.dp)
                    .background(
                        color = if (selected) colors.surface else Color.Transparent,
                        shape = RoundedCornerShape(8.dp),
                    )
                    .noRippleClickable { onPick(option) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label(option),
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) colors.textPrimary else colors.textSecondary,
                )
            }
        }
    }
}
