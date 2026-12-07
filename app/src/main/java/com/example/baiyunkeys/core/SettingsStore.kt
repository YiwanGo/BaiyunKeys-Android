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
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.UUID

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

private val PREFS_KEY = stringPreferencesKey("prefs.v1")
private val HISTORY_KEY = stringPreferencesKey("history.v1")
private val INSTALL_ID_KEY = stringPreferencesKey("installId.v1")

private val settingsJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/**
 * 偏好设置 + 开锁记录的内存状态与落盘。对照 iOS `AppStore` 的偏好那一半
 * 与网页的 `baiyun.prefs` / `baiyun.history`。
 *
 * 和 [DoorStore] 不同，**这里不加密**：偏好和记录里没有等同钥匙的东西，
 * 而且 Keystore 密钥万一失效，设置应该活下来而不是跟着一起丢。
 * 开锁记录里有门禁名称，靠 Manifest 的 `allowBackup=false` 保证它不出本机。
 */
class SettingsStore(private val context: Context) {

    var prefs by mutableStateOf(Prefs())
        private set

    var history by mutableStateOf<List<UnlockRecord>>(emptyList())
        private set

    var loaded by mutableStateOf(false)
        private set

    /**
     * 装机标识，「自动获取配置」的 `deviceInfo.udid` 用它。
     * 首次用到时生成一个 UUID 存下来，之后保持不变 —— 对齐 iOS 的
     * `baiyun.udid`（UserDefaults）与网页的同名 localStorage 键。
     * 它不是设备标识，卸载重装就换一个，也不参与任何导出。
     */
    var installId by mutableStateOf("")
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefsWrites = Channel<Prefs>(Channel.CONFLATED)
    private val historyWrites = Channel<List<UnlockRecord>>(Channel.CONFLATED)

    init {
        scope.launch {
            for (pending in prefsWrites) {
                runCatching { writePrefs(pending) }
            }
        }
        scope.launch {
            for (pending in historyWrites) {
                runCatching { writeHistory(pending) }
            }
        }
    }

    suspend fun load() {
        val stored = runCatching { context.settingsDataStore.data.first() }.getOrNull()

        stored?.get(PREFS_KEY)?.let { raw ->
            prefs = runCatching {
                settingsJson.decodeFromString(Prefs.serializer(), raw).clamped()
            }.getOrDefault(Prefs())
        }

        stored?.get(HISTORY_KEY)?.let { raw ->
            history = runCatching {
                settingsJson.decodeFromString(ListSerializer(UnlockRecord.serializer()), raw)
                    .take(UnlockRecord.LIMIT)
            }.getOrDefault(emptyList())
        }

        val storedInstallId = stored?.get(INSTALL_ID_KEY)?.takeIf { it.isNotEmpty() }
        installId = storedInstallId ?: newInstallId()
        if (storedInstallId == null) {
            val generated = installId
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        context.settingsDataStore.edit { it[INSTALL_ID_KEY] = generated }
                    }
                }
            }
        }

        // 启动时先做一次「自动获取配置」的过期检查，24 小时前打开的翻回隐藏
        if (prefs.autoFetchExpired(System.currentTimeMillis())) {
            setAutoFetchVisible(false)
        }

        Haptics.enabled = prefs.haptics
        loaded = true
    }

    private fun newInstallId(): String = UUID.randomUUID().toString().uppercase()

    /** 改偏好的唯一入口，写完自动夹值并落盘。 */
    fun update(transform: (Prefs) -> Prefs) {
        prefs = transform(prefs).clamped()
        Haptics.enabled = prefs.haptics
        prefsWrites.trySend(prefs)
    }

    /** 切换「自动获取配置」可见性，顺带记下时刻（打开=现在，关闭=0）。 */
    fun setAutoFetchVisible(visible: Boolean) = update {
        it.copy(
            showAutoFetch = visible,
            showAutoFetchAt = if (visible) System.currentTimeMillis() else 0L,
        )
    }

    /** 记一条开锁结果。关掉「保存开锁记录」时直接跳过，已有记录不动。 */
    fun addUnlock(doorId: String, doorName: String, ok: Boolean, message: String) {
        if (!prefs.saveHistory) return
        val record = UnlockRecord(
            at = System.currentTimeMillis(),
            doorId = doorId,
            doorName = doorName.ifEmpty { "门禁" },
            ok = ok,
            message = message,
        )
        history = history.adding(record)
        historyWrites.trySend(history)
    }

    fun deleteUnlock(id: String) {
        val next = history.removing(id)
        if (next === history) return
        history = next
        historyWrites.trySend(history)
    }

    fun clearHistory() {
        if (history.isEmpty()) return
        history = emptyList()
        historyWrites.trySend(history)
    }

    private suspend fun writePrefs(value: Prefs) = withContext(Dispatchers.IO) {
        val json = settingsJson.encodeToString(Prefs.serializer(), value)
        context.settingsDataStore.edit { it[PREFS_KEY] = json }
    }

    private suspend fun writeHistory(value: List<UnlockRecord>) = withContext(Dispatchers.IO) {
        val json = settingsJson.encodeToString(ListSerializer(UnlockRecord.serializer()), value)
        context.settingsDataStore.edit { it[HISTORY_KEY] = json }
    }
}
