package com.example.baiyunkeys.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 「按住 N 秒才算」的手势。
 *
 * Compose 自带的 `detectTapGestures(onLongPress = …)` 用的是系统长按时长
 * （约 0.5 秒），改不了。长辈模式和快速模式这两个开关要的是 iOS 那边
 * `LongPressGesture(minimumDuration: 3)` 的效果 —— **按住整整 3 秒**，
 * 防的就是口袋里误触。所以这里自己数时间。
 *
 * 行为：
 * - 3 秒内松手 → 走 [onTap]（iOS 那边是弹一条「长按 3 秒切换…」的提示）
 * - 按满 3 秒 → 当场触发 [onLongPress]，不等松手；之后把这一轮手势吞掉，
 *   松手不会再触发 tap
 * - 手势被取消（手指划走、被上层消费）→ 什么都不做
 */
@Composable
fun Modifier.holdToTrigger(
    durationMs: Long = 3_000L,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
): Modifier {
    // pointerInput 的 key 是 durationMs（固定值），重组时不会重启协程，
    // 所以必须用 rememberUpdatedState 拿到最新的 lambda —— 否则开关状态变了之后，
    // 回调里捕获的还是旧值（长辈/快速模式开了就关不掉，就是这个原因）。
    val currentOnTap = rememberUpdatedState(onTap)
    val currentOnLongPress = rememberUpdatedState(onLongPress)

    return pointerInput(durationMs) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)

            // withTimeoutOrNull 返回 null 有两种可能：超时，或者手势被取消。
            // 用这个标记把两者分开 —— 取消不该当成长按。
            var canceled = false
            val up = withTimeoutOrNull(durationMs) {
                waitForUpOrCancellation().also { if (it == null) canceled = true }
            }

            when {
                up != null -> currentOnTap.value()
                canceled -> Unit
                else -> {
                    currentOnLongPress.value()
                    // 时间到就立刻生效，剩下的抬手事件直接丢掉
                    waitForUpOrCancellation()
                }
            }
        }
    }
}
