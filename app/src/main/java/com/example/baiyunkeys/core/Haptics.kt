package com.example.baiyunkeys.core

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * 触感反馈。总开关是偏好里的 `haptics`，调用方自己传进来 ——
 * 这一层不去读 store，免得为了震动一下把依赖绕回去。
 *
 * 震动模式取自网页版 `unlock-service.js` 的 `vibrate()`：
 * 成功是短-停-短的两下，失败是一记长震。iOS 用的是系统的
 * `.success` / `.error` 通知反馈，安卓没有对应的语义化 API，所以照网页的波形。
 */
object Haptics {

    /**
     * 总开关的全局镜像。iOS 的 Haptics 直接同步读 UserDefaults，所以通用组件
     * 内部也能判断开关；安卓偏好存 DataStore 是异步的，组件拿不到，
     * 由 [com.example.baiyunkeys.core.SettingsStore] 在加载/更新时同步到这里。
     */
    @Volatile
    var enabled: Boolean = true

    /** 成功：两下短震，像「咔哒」开锁的手感。 */
    private val SUCCESS_PATTERN = longArrayOf(0, 40, 70, 40)

    /** 失败：一记长震。 */
    private val FAILURE_PATTERN = longArrayOf(0, 180)

    /** 点击反馈的时长与振幅。给足时长和最大振幅，避免部分机型上几乎感觉不到。 */
    private const val TAP_MS = 40L
    private const val AMPLITUDE = 255

    /** 通用组件内部用：从全局镜像读开关。对齐 iOS 组件内置 Haptics.tap(.light)。 */
    fun tap(context: Context) = tap(context, enabled)

    /** 开锁结束时的反馈。 */
    fun notify(context: Context, success: Boolean, enabled: Boolean) {
        if (!enabled) return
        val pattern = if (success) SUCCESS_PATTERN else FAILURE_PATTERN
        // 每段时间用同一个振幅；-1 表示不循环。
        vibrate(context) {
            VibrationEffect.createWaveform(pattern, IntArray(pattern.size) { AMPLITUDE }, -1)
        }
    }

    /** 按钮点击的轻微反馈。 */
    fun tap(context: Context, enabled: Boolean) {
        if (!enabled) return
        vibrate(context) { VibrationEffect.createOneShot(TAP_MS, AMPLITUDE) }
    }

    private inline fun vibrate(context: Context, effect: () -> VibrationEffect) {
        val vibrator = vibrator(context) ?: return
        if (!vibrator.hasVibrator()) return
        // 没有震动马达、系统关了震动、或者厂商 ROM 不讲道理，都不该让 App 崩
        runCatching { vibrator.vibrate(effect()) }
    }

    private fun vibrator(context: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)
                ?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
}
