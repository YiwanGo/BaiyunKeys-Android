package com.example.baiyunkeys.core

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

private val Context.doorDataStore: DataStore<Preferences> by preferencesDataStore(name = "doors")

private val DOORS_KEY = stringPreferencesKey("doors.v1")

/** 容忍未来版本多出来的字段，避免降级安装时把数据读崩。 */
private val storeJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/**
 * 门禁列表的内存状态与加密落盘。对照 iOS `AppStore` 的门禁那一半。
 *
 * 磁盘上就一种形态：`doors.v1` = [SecureBlob] 封的 JSON，密钥在 Android Keystore 里，
 * 对用户无感。iOS 那边是 Keychain，同一个思路。
 *
 * 网页版另有一套「访问码派生密钥再加一层」的做法，这里**没有** ——
 * iOS 没这个功能，三端对齐就该跟 iOS。访问码通常是几位数字，
 * 拿它派生密钥本身也挡不住离线穷举，Keystore 的硬件密钥是更强的那一层。
 */
class DoorStore(private val context: Context) {

    var state by mutableStateOf(DoorState())
        private set

    /** 首次读盘是否已完成。界面在这之前不该显示「还没有门禁」。 */
    var loaded by mutableStateOf(false)
        private set

    /**
     * 读盘失败的说明，null 表示正常。
     * 有值意味着**磁盘上有数据但解不开**，这种情况下绝不能当成空数据直接覆盖写回去。
     */
    var loadIssue by mutableStateOf<String?>(null)
        private set

    val doors: List<DoorConfig> get() = state.items
    val current: DoorConfig? get() = state.current

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** 合并写：只有最后一次状态需要落盘，中间态直接丢掉。 */
    private val writes = Channel<DoorState>(Channel.CONFLATED)

    init {
        scope.launch {
            for (pending in writes) {
                runCatching { persist(pending) }
            }
        }
    }

    suspend fun load() {
        val stored = runCatching { context.doorDataStore.data.first() }.getOrNull()

        val sealed = stored?.get(DOORS_KEY)
        if (sealed.isNullOrEmpty()) {
            loaded = true
            return
        }

        val plain = SecureBlob.open(sealed)
        if (plain == null) {
            loadIssue = "本机的加密密钥已失效，之前保存的门禁参数无法解密。请重新添加，或从导出的备份导入。"
            loaded = true
            return
        }

        state = decodeState(String(plain, Charsets.UTF_8)) ?: run {
            loadIssue = "保存的门禁数据格式异常，已跳过。请重新添加，或从导出的备份导入。"
            DoorState()
        }
        loaded = true
    }

    /**
     * 改状态并排队落盘。所有修改都走这里。
     * 读盘失败时不落盘，免得用空数据把磁盘上的密文盖掉。
     */
    fun update(transform: (DoorState) -> DoorState) {
        state = transform(state)
        if (loadIssue == null) writes.trySend(state)
    }

    fun save(config: DoorConfig) = update { it.save(config) }

    fun delete(id: String) = update { it.delete(id) }

    fun select(id: String) = update { it.select(id) }

    fun cacheDevice(address: String, forId: String) = update { it.cacheDevice(address, forId) }

    fun clearDeviceCache(forId: String) = update { it.clearDeviceCache(forId) }

    /** 返回新增条数，供界面提示「识别 N 条，新增 M 条」。 */
    fun merge(incoming: List<DoorConfig>): Int {
        val (next, added) = state.merge(incoming)
        state = next
        if (loadIssue == null) writes.trySend(state)
        return added
    }

    /** 读盘失败后用户选择「重新开始」时调用：清掉告警，允许重新落盘。 */
    fun discardUnreadableData() {
        loadIssue = null
        state = DoorState()
        writes.trySend(state)
    }

    private fun decodeState(json: String): DoorState? = runCatching {
        storeJson.decodeFromString(DoorState.serializer(), json)
    }.getOrNull()

    private suspend fun persist(value: DoorState) = withContext(Dispatchers.IO) {
        val json = storeJson.encodeToString(DoorState.serializer(), value)
        val sealed = SecureBlob.seal(json.toByteArray(Charsets.UTF_8))
        context.doorDataStore.edit { it[DOORS_KEY] = sealed }
    }
}
