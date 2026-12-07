package com.example.baiyunkeys.core

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant

/**
 * 门禁参数的导入 / 导出。**三端逐字节互通是硬要求**，这里不自创任何格式。
 *
 * 核对结果（读 iOS `Features/ConfigView.swift` 与网页 `js/core/store.js` 得出）：
 *
 * - **文本格式**是三端共同的那一种，iOS **只支持文本**，没有 JSON 导入导出。
 *   二维码里装的也是这段文本，走同一个解析器。
 * - **JSON 格式**是网页版独有的，安卓跟网页对齐，这样网页导出的能直接导进来。
 *
 * 两处 iOS 与网页的实现分歧，这里都按网页来（网页是对的）：
 *
 * 1. iOS 用 `components(separatedBy: .newlines)` 切行，遇到 CRLF 会在每行之间
 *    多切出一个空行，而空行是「一条门禁结束」的信号 —— 于是每个字段各自成为一条
 *    残缺记录，最后一条都存不下来。从 Windows 复制来的文本在 iOS 上导入会失败。
 * 2. iOS 认蓝牙名要求同时含「名称」和「蓝牙」，所以「蓝牙名：XXX」这种写法
 *    会被 iOS 整行忽略；网页只要含「蓝牙」就认。
 */

private const val NAME_LABEL = "门禁名称："
private const val MAC_LABEL = "门禁 MAC："
private const val KEY_LABEL = "门禁 Key："
private const val BLUETOOTH_LABEL = "蓝牙名称："

/** 分隔符按优先级依次尝试，取第一个后面跟着非空内容的。 */
private val SEPARATORS = listOf("：", ":", "=", " ")

@OptIn(ExperimentalSerializationApi::class)
private val prettyJson = Json {
    prettyPrint = true
    prettyPrintIndent = "  "
}

// ---- 导出 ----

/** 单条门禁的文本表示。与 iOS `exportText(_:)` 逐字符一致。 */
fun formatDoorText(door: DoorConfig): String = listOf(
    NAME_LABEL + door.displayName,
    MAC_LABEL + door.mac,
    KEY_LABEL + door.key,
    BLUETOOTH_LABEL + door.bluetoothName,
).joinToString("\n")

/** 多条门禁之间空一行，与 iOS 的 `joined(separator: "\n\n")` 一致。 */
fun formatDoorText(doors: List<DoorConfig>): String =
    doors.joinToString("\n\n") { formatDoorText(it) }

/**
 * JSON 导出，形状对齐网页 `store.exportText()`。
 *
 * 只导出 5 个字段：`cachedDeviceAddress` 是本机私有的设备缓存，不跨设备，不导出。
 */
fun exportDoorsJson(doors: List<DoorConfig>, at: Instant = Instant.now()): String {
    val root = buildJsonObject {
        put("app", "BaiyunKeys")
        put("version", 2)
        put("exportedAt", at.toString())
        put(
            "doors",
            buildJsonArray {
                for (door in doors) {
                    add(
                        buildJsonObject {
                            put("id", door.id)
                            put("name", door.name)
                            put("mac", door.mac)
                            put("key", door.key)
                            put("bluetoothName", door.bluetoothName)
                        }
                    )
                }
            }
        )
    }
    return prettyJson.encodeToString(JsonObject.serializer(), root)
}

// ---- 导入 ----

/**
 * 统一入口：先当 JSON 试，不是 JSON 就按文本解析。与网页 `store.importText()` 同序。
 * 这里只负责「认出来」，合法性校验和去重在 [mergeDoors]。
 */
fun parseTransfer(text: String): List<DoorConfig> {
    val raw = text.trim()
    if (raw.isEmpty()) return emptyList()
    return parseTransferJson(raw) ?: parseDoorText(raw)
}

/**
 * 文本解析。空行代表一条门禁结束。
 * 认不出字段的行直接跳过，不会打断当前这条。
 */
fun parseDoorText(text: String): List<DoorConfig> {
    val results = ArrayList<DoorConfig>()
    var current = DoorConfig()
    var hasContent = false

    fun flush() {
        if (hasContent && current.mac.isNotEmpty() && current.key.isNotEmpty()) {
            results.add(current)
        }
        current = DoorConfig()
        hasContent = false
    }

    // 按 \n 切再 trim：CRLF 里的 \r 会被 trim 掉，不会像 iOS 那样多切出空行。
    for (rawLine in text.split("\n")) {
        val line = rawLine.trim()
        if (line.isEmpty()) {
            flush()
            continue
        }

        val value = valueOfLine(line) ?: continue
        val upper = line.uppercase()

        val matched = when {
            line.contains("蓝牙") || upper.contains("BLUETOOTH") -> {
                current = current.copy(bluetoothName = value.uppercase())
                true
            }
            line.contains("名称") || line.contains("名字") || upper.contains("NAME") -> {
                current = current.copy(name = value)
                true
            }
            upper.contains("MAC") -> {
                current = current.copy(mac = Hex.formatMac(value))
                true
            }
            upper.contains("KEY") -> {
                current = current.copy(key = Hex.sanitizeKey(value))
                true
            }
            else -> false
        }
        if (matched) hasContent = true
    }

    flush()
    return results
}

/** 不是合法 JSON 就返回 null，让调用方退回文本解析。 */
private fun parseTransferJson(raw: String): List<DoorConfig>? {
    val element = runCatching { Json.parseToJsonElement(raw) }.getOrNull() ?: return null

    val objects = when (element) {
        is JsonArray -> element.filterIsInstance<JsonObject>()
        is JsonObject -> {
            val doors = element["doors"] as? JsonArray
            val items = element["items"] as? JsonArray
            when {
                doors != null -> doors.filterIsInstance<JsonObject>()
                items != null -> items.filterIsInstance<JsonObject>()
                else -> listOf(element)
            }
        }
        else -> return null
    }

    // 字段别名对齐网页：官方接口下发的是 address / macNum / productKey
    return objects.map { obj ->
        DoorConfig(
            name = firstPresent(obj, "name", "address"),
            mac = firstPresent(obj, "mac", "macNum"),
            key = firstPresent(obj, "key", "productKey"),
            bluetoothName = firstPresent(obj, "bluetoothName"),
        )
    }
}

/**
 * 取第一个存在且非 null 的字段，对齐 JS 的 `a ?? b ?? ''` —— 空串也算存在，不会继续往后找。
 * 注意 JsonNull 也是 JsonPrimitive 的子类，必须单独挡掉。
 */
private fun firstPresent(obj: JsonObject, vararg keys: String): String {
    for (key in keys) {
        val value = obj[key] ?: continue
        if (value is JsonNull) continue
        val primitive = value as? JsonPrimitive ?: continue
        return primitive.content
    }
    return ""
}

private fun valueOfLine(line: String): String? {
    for (separator in SEPARATORS) {
        val index = line.indexOf(separator)
        if (index < 0) continue
        val value = line.substring(index + separator.length).trim()
        if (value.isNotEmpty()) return value
    }
    return null
}

// ---- 合并入库 ----

data class MergeResult(val doors: List<DoorConfig>, val added: Int)

/**
 * 按 MAC + Key 去重合并，对齐 iOS `AppStore.merge` 与网页 `store.merge`。
 * 已存在的条目只补齐缺失的蓝牙名和名称，不覆盖已有值。
 */
fun mergeDoors(existing: List<DoorConfig>, incoming: List<DoorConfig>): MergeResult {
    val items = existing.toMutableList()
    var added = 0

    for (raw in incoming) {
        val item = raw.normalized()
        if (!Hex.isValidMac(item.mac) || !Hex.isValidKey(item.key)) continue

        val index = items.indexOfFirst { it.mac == item.mac && it.key == item.key }
        if (index >= 0) {
            var merged = items[index]
            if (merged.bluetoothName.isEmpty()) merged = merged.copy(bluetoothName = item.bluetoothName)
            if (merged.name.isEmpty()) merged = merged.copy(name = item.name)
            items[index] = merged
        } else {
            items.add(item)
            added += 1
        }
    }

    return MergeResult(items, added)
}
