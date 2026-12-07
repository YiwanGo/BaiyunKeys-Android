package com.example.baiyunkeys

import com.example.baiyunkeys.core.UnlockRecord
import com.example.baiyunkeys.core.adding
import com.example.baiyunkeys.core.asText
import com.example.baiyunkeys.core.removing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class UnlockRecordTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    private fun record(
        id: String,
        at: Long = 0L,
        ok: Boolean = true,
        name: String = "家",
        message: String = "",
    ) = UnlockRecord(id = id, at = at, doorId = "door_home", doorName = name, ok = ok, message = message)

    @Test
    fun addingPutsNewestFirst() {
        val list = emptyList<UnlockRecord>()
            .adding(record("a"))
            .adding(record("b"))
            .adding(record("c"))

        assertEquals(listOf("c", "b", "a"), list.map { it.id })
    }

    @Test
    fun addingCapsAtLimit() {
        var list = emptyList<UnlockRecord>()
        repeat(UnlockRecord.LIMIT + 20) { index ->
            list = list.adding(record("r" + index))
        }

        assertEquals(UnlockRecord.LIMIT, list.size)
        // 最新的在最前面，最老的被挤掉
        assertEquals("r" + (UnlockRecord.LIMIT + 19), list.first().id)
        assertEquals("r20", list.last().id)
    }

    @Test
    fun removingDropsOnlyThatRecord() {
        val list = emptyList<UnlockRecord>().adding(record("a")).adding(record("b"))
        val after = list.removing("a")

        assertEquals(listOf("b"), after.map { it.id })
    }

    @Test
    fun removingUnknownIdReturnsSameInstance() {
        val list = emptyList<UnlockRecord>().adding(record("a"))
        assertSame(list, list.removing("nope"))
    }

    @Test
    fun formatsTimeInGivenZone() {
        val at = Instant.parse("2026-09-26T04:05:06Z").toEpochMilli()
        assertEquals("09-26 12:05:06", record("a", at = at).formattedTime(zone))
    }

    @Test
    fun asTextIncludesResultAndDoorName() {
        val at = Instant.parse("2026-09-26T04:05:06Z").toEpochMilli()
        val text = listOf(
            record("a", at = at, ok = true, name = "家"),
            record("b", at = at, ok = false, name = "公司", message = "等待门锁回执超时"),
        ).asText(zone)

        val lines = text.split("\n")
        assertEquals(2, lines.size)
        // 格式和 iOS HomeView.historyText 一致：时间 对勾/叉 门禁名 · 消息
        assertTrue(lines[0].contains("✓"))
        assertTrue(lines[0].contains("家"))
        assertTrue(lines[1].contains("✗"))
        assertTrue(lines[1].contains("等待门锁回执超时"))
    }

    @Test
    fun asTextOmitsEmptyMessage() {
        val at = Instant.parse("2026-09-26T04:05:06Z").toEpochMilli()
        assertEquals("09-26 12:05:06 ✓ 家", listOf(record("a", at = at)).asText(zone))
    }

    @Test
    fun limitMatchesOtherPlatforms() {
        assertEquals(50, UnlockRecord.LIMIT)
    }
}
