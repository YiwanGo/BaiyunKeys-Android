package com.example.baiyunkeys.core

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * 一条开锁记录：时间（到秒）+ 门禁 + 成功失败 + 失败原因。
 *
 * `at` 用 Unix 毫秒，与网页 `baiyun.history` 的 `at: Date.now()` 一致。
 * iOS 存的是 `Date` 经 JSONEncoder 编码的参考时间偏移，和网页本来就不通；
 * 开锁记录不参与导入导出，不通也没关系，这里跟网页的表示。
 */
@Serializable
data class UnlockRecord(
    val id: String = UUID.randomUUID().toString(),
    val at: Long,
    val doorId: String,
    val doorName: String,
    val ok: Boolean,
    val message: String,
) {
    /** 展示用的「月-日 时:分:秒」，与 iOS 的记录行格式一致。 */
    fun formattedTime(zone: ZoneId = ZoneId.systemDefault()): String =
        DISPLAY_FORMAT.withZone(zone).format(Instant.ofEpochMilli(at))

    companion object {
        /** 与 iOS / 网页一致，最多留 50 条。 */
        const val LIMIT = 50

        private val DISPLAY_FORMAT = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")
    }
}

/** 记一条，最新在前，超出上限的从尾部丢掉。返回新列表。 */
fun List<UnlockRecord>.adding(record: UnlockRecord): List<UnlockRecord> =
    (listOf(record) + this).take(UnlockRecord.LIMIT)

/** 删一条，找不到就原样返回。 */
fun List<UnlockRecord>.removing(id: String): List<UnlockRecord> =
    if (none { it.id == id }) this else filterNot { it.id == id }

/**
 * 可复制的纯文本，格式照 iOS HomeView 的 `historyText`：
 * 一条一行，`时间 ✓/✗ 门禁名 · 消息`。
 */
fun List<UnlockRecord>.asText(zone: ZoneId = ZoneId.systemDefault()): String =
    joinToString("\n") { record ->
        val mark = if (record.ok) "✓" else "✗"
        val name = record.doorName.ifEmpty { "门禁" }
        val head = record.formattedTime(zone) + " " + mark + " " + name
        if (record.message.isEmpty()) head else head + " · " + record.message
    }
