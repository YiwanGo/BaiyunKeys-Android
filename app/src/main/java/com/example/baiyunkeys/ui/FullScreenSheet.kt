package com.example.baiyunkeys.ui

import android.view.WindowManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.example.baiyunkeys.ui.theme.BaiyunTheme

/**
 * 全屏页样式的弹层，和「新增/编辑门禁」那张一致：
 * 盖住整屏，顶部一条「取消 / 标题 / （可选操作）」导航栏。
 *
 * 蓝牙扫描、导入、导出、单门禁二维码都用它，跟新增门禁统一外观。
 * [actions] 是右上角的槽位（比如导出页的「复制」），不需要就不传。
 *
 * 布局不用 Scaffold：之前用 Scaffold + contentWindowInsets(0) 时，
 * topBar 高度没被计入内容区 top padding，内容从顶部开始、和标题栏重叠。
 * 这里直接用 Column —— 标题栏一块、内容一块（weight 占满剩余），位置完全可控。
 */
@Composable
fun FullScreenSheet(
    title: String,
    onDismiss: () -> Unit,
    actions: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = BaiyunTheme.colors

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            // Dialog 绘制到状态栏后面，自己用 statusBarsPadding 避开
            decorFitsSystemWindows = false,
        ),
    ) {
        // adjustNothing：键盘弹出时 window 不平移，标题栏保持在顶部。
        // 这是上一版验证过「顶部正常」的配置，保留。
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            dialogWindow?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        }

        Surface(modifier = Modifier.fillMaxSize(), color = colors.background) {
            Column(modifier = Modifier.fillMaxSize()) {
                // 标题栏：外层吃状态栏高度，内层才是 56dp 的导航栏本体。
                // iOS NavigationStack inline 标题整屏居中，取消/操作浮在两侧。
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
                            text = title,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                        )
                        Row(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(start = 8.dp),
                        ) {
                            TextButton(onClick = onDismiss) {
                                Text("取消", color = colors.brand)
                            }
                        }
                        Row(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 8.dp),
                        ) {
                            actions()
                        }
                    }
                }

                // 内容区：占满标题栏之下的剩余空间（weight 拿确定高度）。
                // 底部用固定 56dp padding 避开导航栏 —— 不依赖 navigationBarsPadding，
                // 它在 adjustNothing 的 Dialog 里读到 0，导致底部内容被裁。
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .imePadding()
                        .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 56.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    content = content,
                )
            }
        }
    }
}
