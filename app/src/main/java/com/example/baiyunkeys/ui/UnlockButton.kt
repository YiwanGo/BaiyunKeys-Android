package com.example.baiyunkeys.ui

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.StartOffset
// animateFloat 是 InfiniteTransition 的扩展函数，必须单独导；
// 它和下面的 animateFloatAsState 是两个不同的东西，别只导后者
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PriorityHigh
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.baiyunkeys.core.UnlockService
import com.example.baiyunkeys.ui.theme.BaiyunTheme

/**
 * 首页主操作：大号圆形开锁按钮，忙碌时向外扩散三圈涟漪。
 * 尺寸、配色、动画时长逐项对照 iOS `Features/UnlockButton.swift`。
 *
 * 236 的柔光底 + 196 的实心圆 + 208 的涟漪环，整块高 260。
 */
@Composable
fun UnlockButton(
    phase: UnlockService.Phase,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = BaiyunTheme.colors

    val tint = when (phase) {
        UnlockService.Phase.SUCCESS -> colors.brand
        UnlockService.Phase.FAILURE -> colors.danger
        else -> if (enabled) colors.brand else colors.textTertiary
    }

    // 对齐 iOS：成功圆圈勾、失败感叹号、忙碌无线电波、空闲开锁形态
    val icon = when (phase) {
        UnlockService.Phase.SUCCESS -> Icons.Filled.CheckCircle
        UnlockService.Phase.FAILURE -> Icons.Filled.PriorityHigh
        else -> if (phase.isBusy) Icons.Filled.RssFeed else Icons.Filled.LockOpen
    }

    val caption = when (phase) {
        UnlockService.Phase.SUCCESS -> "已开锁"
        UnlockService.Phase.FAILURE -> "重试"
        else -> if (phase.isBusy) "进行中" else "轻点开锁"
    }

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
        label = "press",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(260.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (phase.isBusy) {
            val transition = rememberInfiniteTransition(label = "ripple")
            // 三圈错开 0.7 秒依次扩散，和 iOS 的 delay(index * 0.7) 一致
            for (index in 0 until 3) {
                val progress by transition.animateFloat(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(2100, easing = LinearOutSlowInEasing),
                        repeatMode = RepeatMode.Restart,
                        initialStartOffset = StartOffset(index * 700),
                    ),
                    label = "ripple" + index,
                )
                Box(
                    modifier = Modifier
                        .size(208.dp)
                        .scale(0.85f + progress * 0.6f)
                        .alpha((1f - progress) * 0.9f)
                        .border(2.dp, tint.copy(alpha = 0.35f), CircleShape),
                )
            }
        }

        // 柔光底
        Box(
            modifier = Modifier
                .size(236.dp)
                .background(tint.copy(alpha = 0.10f), CircleShape),
        )

        // 实心主按钮
        Box(
            modifier = Modifier
                .size(196.dp)
                .scale(pressScale)
                .clip(CircleShape)
                .background(tint, CircleShape)
                .clickable(
                    enabled = enabled && !phase.isBusy,
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(54.dp),
                )
                Text(
                    text = caption,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp,
                    color = Color.White,
                )
            }
        }
    }
}
