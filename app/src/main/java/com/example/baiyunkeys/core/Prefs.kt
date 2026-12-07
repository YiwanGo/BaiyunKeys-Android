package com.example.baiyunkeys.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 外观：跟随系统（默认）/ 强制浅色 / 强制深色。序列化名与网页 `theme` 一致。 */
@Serializable
enum class Theme {
    @SerialName("auto")
    AUTO,

    @SerialName("light")
    LIGHT,

    @SerialName("dark")
    DARK;

    val label: String
        get() = when (this) {
            AUTO -> "跟随系统"
            LIGHT -> "浅色"
            DARK -> "深色"
        }
}

/** 「自动获取配置」的三条通道。序列化名与网页 `fetchMethod` 一致。 */
@Serializable
enum class FetchMethod {
    @SerialName("idcard")
    IDCARD,

    @SerialName("openid")
    OPENID,

    @SerialName("openid_sm2")
    OPENID_SM2;

    val label: String
        get() = when (this) {
            IDCARD -> "手机号 + 身份证（接口失效）"
            OPENID -> "手机号 + OpenID（免身份证）"
            OPENID_SM2 -> "手机号 + OpenID + SM2（加密版）"
        }
}

/**
 * 全部偏好设置。默认值逐项对照 iOS `AppStore` 的 `bool(_:default:)`
 * 与网页 `DEFAULT_PREFS`，两边一致。
 *
 * 存成一个 JSON 而不是二十几个独立键，跟网页 `baiyun.prefs` 的做法一致，
 * 加一项偏好只用改这个 data class。
 *
 * **不加密**：这里没有任何等同钥匙的东西，而且万一 Keystore 密钥失效，
 * 偏好应该活下来，不该跟着门禁数据一起丢。
 *
 * 网页有几项这里不要：
 * - `directFetch`（是否绕过 Cloudflare 代理直连官方域名）—— 原生 App 没有跨域限制，
 *   永远直连，这个开关没有意义；
 * - `looseScan`（设备列表是否列出全部蓝牙设备）—— 浏览器的设备选择器按 service UUID
 *   过滤，广播不带 UUID 的门锁会被挡掉，所以网页需要这个开关；安卓本来就不按 UUID
 *   过滤，而且 iOS 也没有这一项；
 * - `logCollapsed` / `historyCollapsed` —— 语义和 iOS 的 `showLogsExpanded` 相反，
 *   这里跟 iOS 的正向命名。
 */
@Serializable
data class Prefs(
    /** 列表里掩码显示 MAC 与 Key。 */
    val hideSensitive: Boolean = true,
    /** 触感反馈总开关。 */
    val haptics: Boolean = true,
    /** 打开 App 后自动开锁一次。 */
    val quickUnlock: Boolean = false,
    /** `quickUnlock` 的子开关：从后台切回也静默尝试一次（只走缓存设备直连）。 */
    val unlockOnResume: Boolean = false,
    /** 快速模式：回到前台就扫描附近，命中门禁池里任意一个就开。 */
    val autoUnlockOnForeground: Boolean = false,
    /** 扫描或连接失败后自动重试。 */
    val autoRetry: Boolean = true,
    val autoRetryCount: Int = 5,
    /** 单次扫描超时（秒）。 */
    val scanTimeout: Int = 10,
    val theme: Theme = Theme.AUTO,
    /** 是否把新的开锁结果写进开锁记录。关掉后已有记录保留不动。 */
    val saveHistory: Boolean = true,
    /** 首页「运行日志」卡片是否展开。默认展开。 */
    val showLogsExpanded: Boolean = true,
    /** 首页「开锁记录」卡片是否展开。默认展开。 */
    val showHistoryExpanded: Boolean = true,
    /** 启动 App 时是否需要生物识别。 */
    val requireBiometric: Boolean = false,
    /** 启动后自动静默检查更新（6 小时一次）。默认开。对齐 iOS。 */
    val autoCheckUpdate: Boolean = true,
    /** 上次静默检查更新的时刻（Unix 毫秒），未检查过为 0。 */
    val lastUpdateCheckAt: Long = 0L,
    /** 静默检查发现新版本时为 true，首页更新图标显示红点；手动检查后清除。 */
    val updateBadge: Boolean = false,
    /** 长辈模式：移除配置页、禁用破坏性操作。 */
    val elderMode: Boolean = false,
    val elderLocksDoorSelector: Boolean = false,
    val elderHidesLogs: Boolean = false,
    val elderHidesHistory: Boolean = false,
    /** 「自动获取配置」是否可见。需连点 + 访问码才打开，且最长保留 24 小时。 */
    val showAutoFetch: Boolean = false,
    /** 打开「自动获取配置」的时刻（Unix 毫秒），隐藏时为 0。 */
    val showAutoFetchAt: Long = 0,
    /** 默认走 OpenID：身份证通道官方已停用。对齐 iOS / 网页。 */
    val fetchMethod: FetchMethod = FetchMethod.OPENID,
    /** OpenID 通道用，本机记住免重填。不硬编码任何人的 OpenID。 */
    val openId: String = "",
    /** SM2 通道的本机公钥，130 位十六进制、04 开头。本机记住免重填。 */
    val smPublicKey: String = "",
    /** SM2 通道的本机私钥，64 位十六进制。只用于本地解密，不发给任何人。 */
    val smPrivateKey: String = "",
) {
    /** 把越界的数值夹回合法区间，对齐网页 `_clampPrefs` 与 iOS 的 `clamped`。 */
    fun clamped(): Prefs = copy(
        autoRetryCount = autoRetryCount.coerceIn(AUTO_RETRY_RANGE),
        scanTimeout = scanTimeout.coerceIn(SCAN_TIMEOUT_RANGE),
        showAutoFetchAt = maxOf(0L, showAutoFetchAt),
        lastUpdateCheckAt = maxOf(0L, lastUpdateCheckAt),
        openId = openId.trim(),
        smPublicKey = smPublicKey.trim(),
        smPrivateKey = smPrivateKey.trim(),
    )

    /** 实际生效的最大尝试次数。关掉自动重试就是 1 次。 */
    val maxAttempts: Int
        get() = if (autoRetry) maxOf(1, autoRetryCount) else 1

    val scanTimeoutMs: Long
        get() = scanTimeout * 1000L

    /** 「自动获取配置」显示是否已过期（超过 24 小时）。 */
    fun autoFetchExpired(nowMillis: Long): Boolean =
        showAutoFetch && showAutoFetchAt > 0 && nowMillis - showAutoFetchAt > AUTO_FETCH_TTL_MS

    companion object {
        val AUTO_RETRY_RANGE = 1..20
        val SCAN_TIMEOUT_RANGE = 3..60
        const val AUTO_FETCH_TTL_MS = 24L * 60 * 60 * 1000
        /** 静默检查更新的间隔：6 小时。 */
        const val UPDATE_CHECK_INTERVAL_MS = 6L * 60 * 60 * 1000
    }
}
