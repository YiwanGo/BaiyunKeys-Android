package com.example.baiyunkeys.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import android.content.Context
import com.example.baiyunkeys.core.Haptics
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.baiyunkeys.ui.theme.BaiyunTheme
import kotlinx.coroutines.delay

/** 一条顶部提示。对照 iOS ConfigView.swift 末尾的 Toast / ToastView。 */
data class Toast(val text: String, val isError: Boolean = false)

/**
 * 顶部胶囊提示条：图标 + 文字，成功是品牌绿、失败是红。
 * 横向内边距 16、竖向 12，和 iOS 一致。
 */
@Composable
fun ToastView(toast: Toast, modifier: Modifier = Modifier) {
    val colors = BaiyunTheme.colors
    Surface(
        modifier = modifier.padding(horizontal = BaiyunTheme.dimens.pagePadding),
        shape = CircleShape,
        color = if (toast.isError) colors.danger else colors.brand,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (toast.isError) Icons.Filled.Error else Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = toast.text,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White,
                maxLines = 2,
            )
        }
    }
}

/**
 * 提示条的状态 + 自动消失计时。
 *
 * iOS 那边两个页面的计时不一样（首页 1.8 秒、配置页 2.2 秒），这里照搬，
 * 由调用方传 [dismissAfterMs]。**已经在显示时不重启计时**，免得快速连点
 * 把提示条一直续着 —— 这也是 iOS flashHomeToast 的行为。
 */
class ToastHost(
    private val state: MutableState<Toast?>,
    private val dismissAfterMs: Long,
    private val context: Context,
) {
    val current: Toast? get() = state.value
    val dismissAfter: Long get() = dismissAfterMs

    fun show(text: String, isError: Boolean = false) {
        if (state.value != null) return
        // 对齐 iOS flashHomeToast：每次提示带成功/警告触感
        Haptics.notify(context, !isError, Haptics.enabled)
        state.value = Toast(text, isError)
    }

    fun clear() {
        state.value = null
    }
}

@Composable
fun rememberToastHost(dismissAfterMs: Long = 1800L): ToastHost {
    val state = remember { mutableStateOf<Toast?>(null) }
    val context = LocalContext.current
    val host = remember(dismissAfterMs) { ToastHost(state, dismissAfterMs, context) }
    LaunchedEffect(state.value) {
        if (state.value == null) return@LaunchedEffect
        delay(dismissAfterMs)
        state.value = null
    }
    return host
}

/** 顶部对齐的提示条浮层，带上下滑入动画。放在页面最外层的 Box 里。 */
@Composable
fun ToastOverlay(host: ToastHost, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = host.current != null,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
        modifier = modifier,
    ) {
        host.current?.let { ToastView(it) }
    }
}
