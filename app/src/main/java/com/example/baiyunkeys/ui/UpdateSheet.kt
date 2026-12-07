package com.example.baiyunkeys.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.baiyunkeys.BuildConfig
import com.example.baiyunkeys.core.UpdateChecker
import com.example.baiyunkeys.ui.theme.BaiyunTheme

/**
 * 发现新版本时弹的确认单。照 iOS `HomeView.updateSheet`：
 * 大号新版号 + 当前版本 + 标题 + 发布说明滚动区 + 「稍后再说 / 前往 Release」。
 */
@Composable
fun UpdateSheet(release: UpdateChecker.Release, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val colors = BaiyunTheme.colors

    BaiyunSheet(title = "发现新版本", onDismiss = onDismiss) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = release.tag,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = colors.brand,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "当前 v" + BuildConfig.VERSION_NAME,
                fontSize = 12.sp,
                color = colors.textSecondary,
            )
        }

        if (release.title.isNotEmpty() && release.title != release.tag) {
            Text(
                text = release.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
            )
        }

        if (release.notes.isEmpty()) {
            NoteText("这个版本没写发布说明。")
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .background(colors.surfaceAlt, RoundedCornerShape(14.dp))
                    .verticalScroll(rememberScrollState()),
            ) {
                // iOS 的发布说明可选中复制，且文字贴框边（不留 padding）
                SelectionContainer {
                    Text(
                        text = release.notes,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }

        // 安卓这边多一句背景说明：APK 由 CI 出、可覆盖安装。iOS 无此行。
        NoteText(
            text = "APK 由 GitHub Actions 构建，用固定调试签名，可以直接覆盖安装。",
            size = 12,
            color = colors.textSecondary,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            QuietButton(
                title = "稍后再说",
                icon = Icons.Filled.Close,
                tint = colors.textSecondary,
                onClick = onDismiss,
            )
            Spacer(Modifier.weight(1f))
            FilledButton(
                title = "前往 Release",
                icon = Icons.Filled.Download,
                onClick = {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(release.webUrl))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    onDismiss()
                },
                modifier = Modifier.widthIn(max = 200.dp),
            )
        }
    }
}
