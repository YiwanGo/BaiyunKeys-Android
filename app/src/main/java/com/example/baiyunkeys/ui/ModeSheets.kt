package com.example.baiyunkeys.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.baiyunkeys.ui.theme.BaiyunTheme

/**
 * 开启长辈模式前的确认单。照 iOS `HomeView.elderSetupSheet`：
 * 一段说明 + 三个可选开关 + 「取消 / 开启长辈模式」。
 *
 * 关闭长辈模式**没有确认单** —— 长按 3 秒就直接关掉，和 iOS 一致。
 * 长按那 3 秒本身就是确认。
 */
@Composable
fun ElderSetupSheet(
    initialLockSelector: Boolean,
    initialHideLogs: Boolean,
    initialHideHistory: Boolean,
    onConfirm: (lockSelector: Boolean, hideLogs: Boolean, hideHistory: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = BaiyunTheme.colors
    var lockSelector by remember { mutableStateOf(initialLockSelector) }
    var hideLogs by remember { mutableStateOf(initialHideLogs) }
    var hideHistory by remember { mutableStateOf(initialHideHistory) }

    BaiyunSheet(title = "开启长辈模式", onDismiss = onDismiss) {
        NoteText("开启后：门禁列表右侧的进入配置按钮、当前门禁参数的编辑按钮、日志和记录的清空 / 单条删除都会隐藏，切「配置」页也会被拦。关闭仍需长按 3 秒。")

        Text(
            text = "可选：进一步隐藏这些卡片",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.textPrimary,
            modifier = Modifier.padding(top = 4.dp),
        )

        FlatToggle(
            title = "禁用门锁选择功能",
            subtitle = "选择器仍显示当前门锁，但不能点开切换",
            checked = lockSelector,
            onChange = { lockSelector = it },
        )
        FlatToggle(title = "隐藏运行日志卡片", checked = hideLogs, onChange = { hideLogs = it })
        FlatToggle(title = "隐藏开锁记录卡片", checked = hideHistory, onChange = { hideHistory = it })

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            QuietButton(
                title = "取消",
                icon = Icons.Filled.Close,
                tint = colors.textSecondary,
                onClick = onDismiss,
            )
            Spacer(Modifier.weight(1f))
            FilledButton(
                title = "开启长辈模式",
                icon = Icons.Filled.PanTool,
                onClick = { onConfirm(lockSelector, hideLogs, hideHistory) },
                modifier = Modifier.widthIn(max = 220.dp),
            )
        }
    }
}

/**
 * 开启快速模式前的确认单。照 iOS `HomeView.quickModeSetupSheet`：
 * 说明 + 「开启后」两条要点 + 单门锁场景的速度警告 + 「取消 / 开启快速模式」。
 *
 * 那条警告别删：只有一扇门时快速模式其实更慢（跳过了缓存直连，每次都要重扫），
 * 不说清楚的话用户会以为开了更快。
 */
@Composable
fun QuickModeSetupSheet(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val colors = BaiyunTheme.colors

    BaiyunSheet(title = "开启快速模式", onDismiss = onDismiss) {
        NoteText("快速模式会自动识别你门锁列表里可开的门。冷启动和从后台切回时都会尝试开锁，谁近开谁——不用手动切当前门锁。")

        Text(
            text = "开启后",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.textPrimary,
            modifier = Modifier.padding(top = 4.dp),
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BulletText("覆盖「打开即开锁」和「切回也开锁」两个偏好，都视为开")
            BulletText("开锁目标从「当前默认门锁」变成「门锁列表里任一近的门」")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = colors.warn,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(14.dp),
                )
                Text(
                    text = "门锁列表里只有一个门锁时，因为跳过了缓存直连、每次都要重新扫描，开锁速度反而会比不开快速模式更慢。",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = colors.textSecondary,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            QuietButton(
                title = "取消",
                icon = Icons.Filled.Close,
                tint = colors.textSecondary,
                onClick = onDismiss,
            )
            Spacer(Modifier.weight(1f))
            FilledButton(
                title = "开启快速模式",
                icon = Icons.Filled.Bolt,
                onClick = onConfirm,
                modifier = Modifier.widthIn(max = 220.dp),
            )
        }
    }
}
