package com.example.baiyunkeys

import com.example.baiyunkeys.core.DoorConfig
import com.example.baiyunkeys.core.exportDoorsJson
import com.example.baiyunkeys.core.formatDoorText
import com.example.baiyunkeys.core.mergeDoors
import com.example.baiyunkeys.core.parseDoorText
import com.example.baiyunkeys.core.parseTransfer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/**
 * 导入导出格式的兼容性契约。三端逐字节互通是硬要求，这里是唯一的把关处。
 *
 * 参数全是假的：MAC 和 Key 都取自网页版测试页里那套占位值。
 */
class DoorTransferTest {

    private val door = DoorConfig(
        id = "door_abc12345",
        name = "一号楼大门",
        mac = "AA:BB:CC:DD:EE:FF",
        key = "0123456789ABCDEF",
        bluetoothName = "BY44C49056B",
    )

    /** 和 iOS `exportText(_:)` / 网页 `formatDoorText` 逐字符一致，改动这里就是破坏兼容。 */
    private val doorText = """
        门禁名称：一号楼大门
        门禁 MAC：AA:BB:CC:DD:EE:FF
        门禁 Key：0123456789ABCDEF
        蓝牙名称：BY44C49056B
    """.trimIndent()

    // ---- 文本导出 ----

    @Test
    fun exportsExactTextFormat() {
        assertEquals(doorText, formatDoorText(door))
    }

    @Test
    fun separatesMultipleDoorsWithBlankLine() {
        val other = door.copy(id = "door_def67890", name = "车库", mac = "11:22:33:44:55:66")
        assertEquals(
            formatDoorText(door) + "\n\n" + formatDoorText(other),
            formatDoorText(listOf(door, other)),
        )
    }

    @Test
    fun unnamedDoorExportsFallbackName() {
        assertTrue(formatDoorText(door.copy(name = "")).startsWith("门禁名称：未命名门禁"))
    }

    // ---- 文本导入 ----

    @Test
    fun parsesOwnExport() {
        val parsed = parseDoorText(doorText)

        assertEquals(1, parsed.size)
        assertEquals("一号楼大门", parsed[0].name)
        assertEquals("AA:BB:CC:DD:EE:FF", parsed[0].mac)
        assertEquals("0123456789ABCDEF", parsed[0].key)
        assertEquals("BY44C49056B", parsed[0].bluetoothName)
    }

    @Test
    fun parsesTwoDoorsSeparatedByBlankLine() {
        val text = formatDoorText(listOf(door, door.copy(name = "车库", mac = "11:22:33:44:55:66")))
        val parsed = parseDoorText(text)

        assertEquals(2, parsed.size)
        assertEquals("一号楼大门", parsed[0].name)
        assertEquals("车库", parsed[1].name)
        assertEquals("11:22:33:44:55:66", parsed[1].mac)
    }

    /** iOS 用 .newlines 切行，CRLF 会多切出空行导致每条都残缺。安卓按网页版处理。 */
    @Test
    fun parsesCrlfText() {
        val parsed = parseDoorText(doorText.replace("\n", "\r\n"))

        assertEquals(1, parsed.size)
        assertEquals("0123456789ABCDEF", parsed[0].key)
        assertEquals("BY44C49056B", parsed[0].bluetoothName)
    }

    @Test
    fun parsesHalfWidthColonAndEquals() {
        val text = "门禁名称: 家\n门禁 MAC = aabbccddeeff\n门禁 Key: 0123456789abcdef\n蓝牙名称: by44c49056b"
        val parsed = parseDoorText(text)

        assertEquals(1, parsed.size)
        assertEquals("家", parsed[0].name)
        assertEquals("AA:BB:CC:DD:EE:FF", parsed[0].mac)
        assertEquals("0123456789ABCDEF", parsed[0].key)
        assertEquals("BY44C49056B", parsed[0].bluetoothName)
    }

    /** iOS 要求同时含「名称」和「蓝牙」才认，所以这行在 iOS 上会被整行忽略。 */
    @Test
    fun parsesShortBluetoothLabel() {
        val text = "门禁 MAC：AA:BB:CC:DD:EE:FF\n门禁 Key：0123456789ABCDEF\n蓝牙名：BY44C49056B"
        val parsed = parseDoorText(text)

        assertEquals(1, parsed.size)
        assertEquals("BY44C49056B", parsed[0].bluetoothName)
    }

    @Test
    fun ignoresUnrecognisedLinesWithoutBreakingRecord() {
        val text = "# 从群里复制的\n门禁名称：家\n随便一行没有分隔符\n门禁 MAC：AA:BB:CC:DD:EE:FF\n门禁 Key：0123456789ABCDEF"
        val parsed = parseDoorText(text)

        assertEquals(1, parsed.size)
        assertEquals("家", parsed[0].name)
    }

    @Test
    fun dropsRecordsMissingMacOrKey() {
        assertTrue(parseDoorText("门禁名称：家\n门禁 MAC：AA:BB:CC:DD:EE:FF").isEmpty())
        assertTrue(parseDoorText("门禁名称：家\n门禁 Key：0123456789ABCDEF").isEmpty())
        assertTrue(parseDoorText("").isEmpty())
    }

    @Test
    fun textRoundTrips() {
        val parsed = parseDoorText(formatDoorText(listOf(door)))

        assertEquals(1, parsed.size)
        assertEquals(door.name, parsed[0].name)
        assertEquals(door.mac, parsed[0].mac)
        assertEquals(door.key, parsed[0].key)
        assertEquals(door.bluetoothName, parsed[0].bluetoothName)
    }

    // ---- JSON ----

    @Test
    fun jsonExportKeepsFieldOrderAndDropsLocalCache() {
        val withCache = door.copy(cachedDeviceAddress = "A9:FE:27:CF:BF:5F")
        val json = exportDoorsJson(listOf(withCache), Instant.parse("2026-09-26T00:00:00Z"))

        assertFalse("本机设备缓存不该导出", json.contains("cachedDeviceAddress"))
        assertFalse("缓存地址本身也不该出现", json.contains("A9:FE:27:CF:BF:5F"))

        // 断言不依赖缩进和冒号后的空格，那是序列化库的排版细节，不是格式契约
        val compact = json.filterNot { it.isWhitespace() }
        assertTrue(compact.contains("\"app\":\"BaiyunKeys\""))
        assertTrue(compact.contains("\"version\":2"))
        assertTrue(compact.contains("\"exportedAt\":\"2026-09-26T00:00:00Z\""))

        val doorsAt = compact.indexOf("\"doors\"")
        assertTrue(doorsAt > compact.indexOf("\"exportedAt\""))
        assertTrue(compact.indexOf("\"id\"", doorsAt) < compact.indexOf("\"name\"", doorsAt))
        assertTrue(compact.indexOf("\"mac\"", doorsAt) < compact.indexOf("\"key\"", doorsAt))
        assertTrue(compact.indexOf("\"key\"", doorsAt) < compact.indexOf("\"bluetoothName\"", doorsAt))
    }

    @Test
    fun jsonRoundTripsThroughParseTransfer() {
        val json = exportDoorsJson(listOf(door), Instant.parse("2026-09-26T00:00:00Z"))
        val parsed = parseTransfer(json)

        assertEquals(1, parsed.size)
        assertEquals(door.mac, parsed[0].mac)
        assertEquals(door.key, parsed[0].key)
        assertEquals(door.bluetoothName, parsed[0].bluetoothName)
        assertEquals(door.name, parsed[0].name)
    }

    /** 导入时重新生成 id，不沿用导出方的 —— 与网页 importText 一致。 */
    @Test
    fun jsonImportGeneratesFreshId() {
        val json = exportDoorsJson(listOf(door), Instant.parse("2026-09-26T00:00:00Z"))
        assertFalse(parseTransfer(json)[0].id == door.id)
    }

    @Test
    fun acceptsBareJsonArray() {
        val json = """[{"name":"家","mac":"AA:BB:CC:DD:EE:FF","key":"0123456789ABCDEF","bluetoothName":"BY1"}]"""
        assertEquals(1, parseTransfer(json).size)
    }

    @Test
    fun acceptsItemsWrapper() {
        val json = """{"version":2,"currentID":null,"items":[{"name":"家","mac":"AA:BB:CC:DD:EE:FF","key":"0123456789ABCDEF"}]}"""
        val parsed = parseTransfer(json)

        assertEquals(1, parsed.size)
        assertEquals("家", parsed[0].name)
    }

    @Test
    fun acceptsSingleObject() {
        val json = """{"name":"家","mac":"AA:BB:CC:DD:EE:FF","key":"0123456789ABCDEF"}"""
        assertEquals(1, parseTransfer(json).size)
    }

    /** 官方接口下发的字段名，与 iOS mapGuards / 网页 importText 的别名表一致。 */
    @Test
    fun acceptsOfficialFieldAliases() {
        val json = """[{"address":"一号楼","macNum":"aabbccddeeff","productKey":"0123456789abcdef","bluetoothName":"by44c49056b"}]"""
        val merged = mergeDoors(emptyList(), parseTransfer(json))

        assertEquals(1, merged.added)
        assertEquals("一号楼", merged.doors[0].name)
        assertEquals("AA:BB:CC:DD:EE:FF", merged.doors[0].mac)
        assertEquals("0123456789ABCDEF", merged.doors[0].key)
        assertEquals("BY44C49056B", merged.doors[0].bluetoothName)
    }

    @Test
    fun fallsBackToTextWhenNotJson() {
        assertEquals(1, parseTransfer(doorText).size)
        assertTrue(parseTransfer("123").isEmpty())
        assertTrue(parseTransfer("   ").isEmpty())
    }

    // ---- 合并 ----

    @Test
    fun mergeDeduplicatesByMacAndKey() {
        val first = mergeDoors(emptyList(), listOf(door))
        val second = mergeDoors(first.doors, listOf(door.copy(id = "door_other", name = "改过的名字")))

        assertEquals(1, first.added)
        assertEquals(0, second.added)
        assertEquals(1, second.doors.size)
        assertEquals("一号楼大门", second.doors[0].name)
    }

    @Test
    fun mergeFillsMissingFieldsOnly() {
        val bare = door.copy(name = "", bluetoothName = "")
        val existing = mergeDoors(emptyList(), listOf(bare)).doors
        val merged = mergeDoors(existing, listOf(door))

        assertEquals(0, merged.added)
        assertEquals("一号楼大门", merged.doors[0].name)
        assertEquals("BY44C49056B", merged.doors[0].bluetoothName)
    }

    @Test
    fun mergeRejectsInvalidEntries() {
        val incoming = listOf(
            door.copy(mac = "not-a-mac"),
            door.copy(key = "0123"),
            door.copy(mac = "", key = ""),
        )
        assertEquals(0, mergeDoors(emptyList(), incoming).added)
    }

    @Test
    fun mergeNormalisesBeforeStoring() {
        val messy = DoorConfig(
            name = "  家  ",
            mac = "aabbccddeeff",
            key = "0123456789abcdef",
            bluetoothName = "  by1234567890  ",
        )
        val merged = mergeDoors(emptyList(), listOf(messy))

        assertEquals("家", merged.doors[0].name)
        assertEquals("AA:BB:CC:DD:EE:FF", merged.doors[0].mac)
        assertEquals("0123456789ABCDEF", merged.doors[0].key)
        assertEquals("BY1234567890", merged.doors[0].bluetoothName)
    }
}
