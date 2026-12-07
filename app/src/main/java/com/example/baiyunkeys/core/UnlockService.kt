package com.example.baiyunkeys.core

import android.bluetooth.BluetoothDevice
import android.bluetooth.le.ScanResult
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * 开锁流程编排：（缓存直连 →）扫描 → 连接 → 发现服务 → 订阅 → 读随机数 → 握手 → 等回执。
 * 对照 iOS `Core/UnlockService.swift` 与网页 `js/core/unlock-service.js`。
 *
 * 三个入口：
 * - [unlock] 开指定门禁，可带手动选好的设备；
 * - [unlockAny] 快速模式 —— 不指定门禁，扫到候选池里哪个就开哪个；
 * - [unlockIfCached] 静默开锁 —— 只走缓存直连，没缓存就悄悄跳过，失败不打扰用户。
 *
 * 重试策略照网页：**传输类失败可重试，协议类失败直接结束**。
 * 门锁明确回了「握手失败」就没必要再试 —— Key 不会因为重试而变对。
 *
 * 日志只进内存给界面看，**不写 logcat**：门禁参数属敏感信息，
 * 不能落到系统日志里被别的 App 或 adb 捞走。
 */
class UnlockService(private val context: Context) {

    enum class Phase {
        IDLE, PREPARING, SCANNING, CONNECTING, NEGOTIATING, WAITING, SUCCESS, FAILURE;

        val isBusy: Boolean
            get() = this == PREPARING || this == SCANNING || this == CONNECTING ||
                this == NEGOTIATING || this == WAITING
    }

    enum class LogLevel { INFO, WARN, ERROR, DEBUG }

    data class LogLine(val time: String, val level: LogLevel, val text: String)

    private data class Outcome(
        val ok: Boolean,
        val message: String,
        /** 传输类失败可以重试；协议类结果不行。 */
        val retryable: Boolean = false,
    )

    private class Connected(val session: BleSession, val device: BluetoothDevice)

    var phase by mutableStateOf(Phase.IDLE)
        private set

    var statusText by mutableStateOf("准备就绪")
        private set

    var attempt by mutableStateOf(0)
        private set

    var maxAttempts by mutableStateOf(1)
        private set

    val logs = mutableStateListOf<LogLine>()

    val logText: String
        get() = logs.joinToString("\n") { it.time + " [" + it.level.name + "] " + it.text }

    // 超时全部对齐 iOS UnlockService.swift；扫描超时走偏好设置
    private val connectTimeoutMs = 8_000L
    private val discoverTimeoutMs = 8_000L
    private val subscribeTimeoutMs = 1_500L
    private val seedTimeoutMs = 5_000L
    private val writeTimeoutMs = 5_000L
    private val ackTimeoutMs = 20_000L
    private val retryDelayMs = 300L
    /** 快速模式等当前选中门的窗口；超时就用先命中的备选门。对齐 iOS 的 1.2 秒。 */
    private val quickPreferredWindowMs = 1_200L

    private val maxLogLines = 200
    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    // 协议协商过程中的分片缓存
    private var handshakeOK = false
    private var commBuffer = ""
    private var timeBuffer = ""
    private var sessionKey = ""

    /** 本次扫到并连接的设备真实地址，成功后用于补全占位 MAC 的前 2 字节。 */
    private var matchedAddress: String? = null

    /**
     * 静默模式：失败不写开锁记录、不进 FAILURE、日志降到 DEBUG。
     * 「切回也开锁」走这条路 —— 从后台切回来时悄悄试一次，没成功用户不该被打扰。
     */
    private var silent = false

    /**
     * 一次性完成回调，给没有界面的调用方用（后台开锁服务）。
     * **每条退出路径都必须兑现它**，否则服务会一直挂着等不到结果。
     */
    private var onFinished: ((Boolean, String) -> Unit)? = null

    fun unlock(
        door: DoorConfig,
        doors: DoorStore,
        settings: SettingsStore,
        onFinished: ((Boolean, String) -> Unit)? = null,
    ) {
        if (phase.isBusy) {
            // 后台调用也要回一次，不然服务永远等不到结果
            onFinished?.invoke(false, "开锁流程已在进行中")
            return
        }
        beginRun(settings, silentRun = false, finished = onFinished)

        if (!door.canUnlock) {
            // 前置校验的失败不记入开锁记录 —— 用户还没真的试过
            failEarly("门禁参数不完整，请先填写 MAC 与 Key")
            return
        }

        log("开始开锁流程 · " + door.displayName)
        job = scope.launch { runAttempts(door, doors, settings, settings.prefs) }
    }

    /**
     * 快速模式：不指定门禁，扫描附近，命中候选池里任意一个就开它。
     * 对应 iOS 的 `unlockAny` —— 一栋楼里好几个门禁时不用先手动切。
     */
    fun unlockAny(
        doors: DoorStore,
        settings: SettingsStore,
        onFinished: ((Boolean, String) -> Unit)? = null,
    ) {
        if (phase.isBusy) {
            onFinished?.invoke(false, "开锁流程已在进行中")
            return
        }

        val pool = doors.doors.filter { it.canUnlock }
        beginRun(settings, silentRun = false, finished = onFinished)

        if (pool.isEmpty()) {
            failEarly("没有可用的门禁，无法自动开锁")
            return
        }

        log("快速模式：扫描附近门禁（候选 " + pool.size + " 个）")
        job = scope.launch { runAnyAttempts(pool, doors, settings, settings.prefs) }
    }

    /**
     * 静默开锁：只用缓存设备直连，没缓存就悄悄跳过。「切回也开锁」用这条路径。
     * 不扫描、失败不进开锁记录、不把界面切到失败态。
     */
    fun unlockIfCached(door: DoorConfig, doors: DoorStore, settings: SettingsStore) {
        if (phase.isBusy || !door.canUnlock) return
        if (door.cachedDeviceAddress == null) return

        beginRun(settings, silentRun = true, finished = null)
        maxAttempts = 1

        log("切回也开锁 · " + door.displayName, LogLevel.DEBUG)
        job = scope.launch { runAttempts(door, doors, settings, settings.prefs, cacheOnly = true) }
    }

    fun cancel() {
        if (!phase.isBusy) return
        log("用户中断开锁流程", LogLevel.WARN)
        job?.cancel()
        job = null
        silent = false
        setPhase(Phase.IDLE, "已中断")
        settle(false, "已中断")
    }

    fun clearLogs() {
        logs.clear()
    }

    /**
     * 把状态拨回「准备就绪」。切换当前门禁时调 —— 上一扇门留下的
     * 「已开锁」或失败原因，挂在新选的门底下会看错。对照 iOS 的 `reset()`。
     *
     * 流程正在跑就不动：那应该走 [cancel]。
     */
    fun reset() {
        if (phase.isBusy) return
        attempt = 0
        maxAttempts = 1
        setPhase(Phase.IDLE, "准备就绪")
    }

    // ---- 主流程 ----

    private fun beginRun(
        settings: SettingsStore,
        silentRun: Boolean,
        finished: ((Boolean, String) -> Unit)?,
    ) {
        logs.clear()
        matchedAddress = null
        silent = silentRun
        onFinished = finished
        maxAttempts = if (silentRun) 1 else settings.prefs.maxAttempts
        attempt = 0
    }

    private suspend fun runAttempts(
        door: DoorConfig,
        doors: DoorStore,
        settings: SettingsStore,
        prefs: Prefs,
        cacheOnly: Boolean = false,
    ) {
        for (round in 1..maxAttempts) {
            attempt = round
            resetProtocolState()

            // 只有第一轮试缓存直连：第一轮都连不上，后面几轮再试也是白等
            val outcome = runOnce(door, doors, prefs, allowCache = round == 1, cacheOnly = cacheOnly)

            if (outcome.retryable && round < maxAttempts) {
                log(outcome.message + "，自动重试（" + round + "/" + maxAttempts + "）", LogLevel.WARN)
                setPhase(Phase.PREPARING, "重试中（" + round + "/" + maxAttempts + "）…")
                delay(retryDelayMs)
                continue
            }

            finish(outcome.ok, outcome.message, door, doors, settings)
            return
        }
    }

    private suspend fun runAnyAttempts(
        pool: List<DoorConfig>,
        doors: DoorStore,
        settings: SettingsStore,
        prefs: Prefs,
    ) {
        var matched: DoorConfig? = pool.first()
        for (round in 1..maxAttempts) {
            attempt = round
            resetProtocolState()

            val result = runAnyOnce(pool, doors, prefs)
            matched = result.second ?: matched
            val outcome = result.first

            if (outcome.retryable && round < maxAttempts) {
                log(outcome.message + "，自动重试（" + round + "/" + maxAttempts + "）", LogLevel.WARN)
                setPhase(Phase.PREPARING, "重试中（" + round + "/" + maxAttempts + "）…")
                delay(retryDelayMs)
                continue
            }

            finish(outcome.ok, outcome.message, matched ?: pool.first(), doors, settings)
            return
        }
    }

    private suspend fun runOnce(
        door: DoorConfig,
        doors: DoorStore,
        prefs: Prefs,
        allowCache: Boolean,
        cacheOnly: Boolean,
    ): Outcome {
        var session: BleSession? = null
        try {
            setPhase(Phase.PREPARING, if (attempt > 1) "重试中…" else "正在检查蓝牙环境…")
            BlePermissions.blockingIssue(context)?.let {
                throw BleException(it, retryable = false)
            }

            val connected = connect(door, doors, prefs, allowCache, cacheOnly)
            session = connected.session
            log("蓝牙连接成功")

            val outcome = negotiate(session, door)
            if (outcome.ok) doors.cacheDevice(connected.device.address, door.id)
            return outcome
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: BleException) {
            return Outcome(false, error.message ?: "开锁失败", error.retryable)
        } catch (error: Exception) {
            return Outcome(false, error.message ?: "开锁失败", retryable = false)
        } finally {
            session?.close()
        }
    }

    /** 返回结果和命中的门禁（没命中就是 null）。 */
    private suspend fun runAnyOnce(
        pool: List<DoorConfig>,
        doors: DoorStore,
        prefs: Prefs,
    ): Pair<Outcome, DoorConfig?> {
        var session: BleSession? = null
        var hit: DoorConfig? = null
        try {
            setPhase(Phase.PREPARING, if (attempt > 1) "重试中…" else "正在检查蓝牙环境…")
            // 快速模式纯靠扫描，从一开始就要定位权限 + 定位服务
            BlePermissions.scanIssue(context)?.let {
                throw BleException(it, retryable = false)
            }

            setPhase(Phase.SCANNING, "正在搜索附近门禁…")
            log("开始扫描，超时 " + prefs.scanTimeout + "s")
            // 当前选中的门优先于信号强弱：扫到它立刻开，否则等一个小窗口看它出不出现
            val preferredId = doors.current?.id
            val device = BleScanner.find(
                context = context,
                timeoutMs = prefs.scanTimeoutMs,
                matches = { result ->
                    val found = pool.firstOrNull { matches(result, it) }
                    if (found != null) hit = found
                    found != null
                },
                preferred = preferredId?.let { id -> { result ->
                    pool.firstOrNull { matches(result, it) }?.id == id
                } },
                preferredWindowMs = if (preferredId != null) quickPreferredWindowMs else 0L,
            )

            val door = hit ?: throw BleException("扫描命中但没能确定是哪个门禁")
            doors.select(door.id)
            matchedAddress = device.address
            log("快速模式命中：" + door.displayName + "（" + device.address + "）")

            setPhase(Phase.CONNECTING, "正在连接门锁…")
            val opened = BleSession(context, device)
            session = opened
            opened.connect(connectTimeoutMs)
            log("蓝牙连接成功")

            val outcome = negotiate(opened, door)
            if (outcome.ok) doors.cacheDevice(device.address, door.id)
            return outcome to door
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: BleException) {
            return Outcome(false, error.message ?: "开锁失败", error.retryable) to hit
        } catch (error: Exception) {
            return Outcome(false, error.message ?: "开锁失败", retryable = false) to hit
        } finally {
            session?.close()
        }
    }

    /** 连上之后的共同部分：发现服务 → 订阅 → 读随机数 → 握手 → 等回执。 */
    private suspend fun negotiate(session: BleSession, door: DoorConfig): Outcome {
        setPhase(Phase.NEGOTIATING, "正在初始化蓝牙服务…")
        val services = session.discoverServices(discoverTimeoutMs)
        log("发现 " + services.size + " 个服务", LogLevel.DEBUG)

        val endpoints = pickEndpoints(services)
            ?: throw BleException("未找到可读写的蓝牙特征，请确认连的是门锁设备", retryable = false)
        log(
            "命中服务 " + endpoints.service.uuid +
                "（read=" + short(endpoints.read.uuid.toString()) +
                " write=" + short(endpoints.write.uuid.toString()) +
                " notify=" + endpoints.notifiables.size + "）",
            LogLevel.DEBUG,
        )

        for (characteristic in endpoints.notifiables) {
            runCatching { session.subscribe(characteristic, subscribeTimeoutMs) }
                .onFailure {
                    log(
                        "订阅特征 " + short(characteristic.uuid.toString()) + " 失败：" + it.message,
                        LogLevel.WARN,
                    )
                }
        }

        statusText = "正在与门锁握手…"
        log("读取门锁随机数")
        val seed = session.read(endpoints.read, seedTimeoutMs)
        if (seed.isEmpty()) throw BleException("门锁返回的随机数为空")
        log("随机数 " + Hex.hexFromBytes(seed))

        val header = BleProtocol.headerFromMac(door.mac)
        val command = BleProtocol.handshakeCommand(seed, header, door.key)
        // 帧里只有 MAC 后 4 字节和 DES 密文，不含 Key 本身
        log("握手指令 " + Hex.hexFromBytes(command), LogLevel.DEBUG)
        session.write(endpoints.write, command, writeTimeoutMs)

        setPhase(Phase.WAITING, "已发送开锁指令，等待门锁响应…")
        return awaitOutcome(session, door)
    }

    /**
     * 拿到一个已连上的会话。有缓存设备就先直连（省掉整个扫描阶段），
     * 连不上就清掉缓存退回扫描 —— 比 iOS 强，iOS 会一轮一轮地重试同一个失效缓存。
     *
     * @param cacheOnly 静默模式：没缓存或缓存连不上就直接放弃，不扫描。
     */
    private suspend fun connect(
        door: DoorConfig,
        doors: DoorStore,
        prefs: Prefs,
        allowCache: Boolean,
        cacheOnly: Boolean,
    ): Connected {
        val cached = if (allowCache) door.cachedDeviceAddress else null
        if (cached != null) {
            val device = runCatching {
                BlePermissions.adapter(context)?.getRemoteDevice(cached)
            }.getOrNull()

            if (device != null) {
                setPhase(Phase.CONNECTING, "正在直连上次的门锁…")
                log("命中缓存设备，跳过扫描直连 " + cached)
                val session = BleSession(context, device)
                val connected = runCatching { session.connect(connectTimeoutMs) }
                if (connected.isSuccess) return Connected(session, device)

                session.close()
                doors.clearDeviceCache(door.id)
                log("缓存设备连不上，清掉缓存改走扫描", LogLevel.WARN)
            }
        }

        // 按配置里填的真实 MAC 直连：门锁可能不广播（iOS 靠缓存 UUID 直连就是这情况），
        // 扫描永远扫不到。真实 MAC 能直接 connectGatt，绕过广播。
        // 占位 MAC（由蓝牙名反推的 00:0X）前两字节是假的，直连没用，跳过。
        if (allowCache && Hex.isValidMac(door.mac)) {
            val placeholder = BleProtocol.macFromBluetoothName(door.bluetoothName)
            val isPlaceholder = placeholder != null &&
                Hex.onlyHex(door.mac) == Hex.onlyHex(placeholder)
            if (!isPlaceholder) {
                val device = runCatching {
                    BlePermissions.adapter(context)?.getRemoteDevice(door.mac)
                }.getOrNull()
                if (device != null) {
                    setPhase(Phase.CONNECTING, "正在直连门禁 MAC…")
                    log("按配置的真实 MAC 直连 " + door.mac)
                    val session = BleSession(context, device)
                    val connected = runCatching { session.connect(connectTimeoutMs) }
                    if (connected.isSuccess) return Connected(session, device)
                    session.close()
                    log("真实 MAC 直连失败，回退到扫描", LogLevel.WARN)
                }
            }
        }

        if (cacheOnly) throw BleException("静默模式没有可用的缓存设备，跳过", retryable = false)

        setPhase(Phase.SCANNING, "正在搜索门锁…")
        log("开始扫描（不按服务过滤，靠蓝牙名 / MAC 匹配），超时 " + prefs.scanTimeout + "s")
        val device = BleScanner.find(
            context = context,
            timeoutMs = prefs.scanTimeoutMs,
            matches = { matches(it, door) },
        )

        matchedAddress = device.address
        setPhase(Phase.CONNECTING, "正在连接门锁…")
        log("匹配到门锁 " + device.address)
        return openSession(device)
    }

    private suspend fun openSession(device: BluetoothDevice): Connected {
        val session = BleSession(context, device)
        try {
            session.connect(connectTimeoutMs)
        } catch (error: Throwable) {
            session.close()
            throw error
        }
        return Connected(session, device)
    }

    private suspend fun awaitOutcome(session: BleSession, door: DoorConfig): Outcome {
        return try {
            withTimeout<Outcome>(ackTimeoutMs) {
                for (frame in session.notifications) {
                    val outcome = process(Hex.hexFromBytes(frame), door)
                    if (outcome != null) return@withTimeout outcome
                }
                throw BleException("门锁在返回回执前断开了连接")
            }
        } catch (timeout: TimeoutCancellationException) {
            throw BleException("等待门锁回执超时")
        }
    }

    /** 返回非 null 表示流程可以收尾了。逐段对照 iOS 的 processNotification。 */
    private fun process(hex: String, door: DoorConfig): Outcome? {
        val header = hex.hexSlice(0, 2).uppercase()
        val command = if (hex.length >= 6) hex.hexSlice(4, 2).uppercase() else ""
        val type = if (hex.length >= 20) hex.hexSlice(18, 2).uppercase() else ""
        val tail = hex.takeLast(2).uppercase()

        log(
            "收到 " + hex.length / 2 + "B header=" + header + " cmd=" + command + " type=" + type,
            LogLevel.DEBUG,
        )
        if (header != "A5") return null

        // 握手回执 —— 开锁成功与否在这一步就定了
        if (command == "04") {
            if (hex.length <= 24) {
                val field = hex.hexSlice(14, 4)
                val word = (field.hexSlice(2, 2) + field.hexSlice(0, 2)).uppercase()
                val hint = if (word == "000B") "（Key 或设备标识不匹配，门锁拒绝握手）" else ""
                return Outcome(false, "握手失败，设备返回码 0x" + word + hint)
            }
            handshakeOK = true
            log("握手成功")
            return Outcome(true, "握手成功，门锁已执行开锁")
        }

        if (command == "08") {
            val word = hex.takeLast(6).take(4).uppercase()
            val hint = if (word == "E36F") "（门锁拒绝协商，通常是 Key 或授权信息不匹配）" else ""
            return Outcome(false, "通讯密钥协商失败，设备返回码 0x" + word + hint)
        }

        if (type == "87" && tail == "5A") {
            val result = BleProtocol.openResult(hex, door.key)
            return Outcome(result.isSuccess, result.message)
        }

        if (!handshakeOK) return null

        when (type) {
            "89" -> {
                commBuffer = hex
                log("门锁开始下发通讯密钥片段")
                return null
            }
            "86" -> {
                timeBuffer = hex
                log("门锁返回时间同步片段")
                return null
            }
            "82" -> {
                log("门锁返回黑名单同步片段", LogLevel.DEBUG)
                return null
            }
        }

        if (tail == "5A" && commBuffer.isNotEmpty()) {
            val merged = commBuffer + hex
            val key = BleProtocol.commKeyFromBody(merged.hexSlice(24, 32), door.key)
            if (key.isEmpty()) {
                commBuffer = merged
            } else {
                sessionKey = key
                commBuffer = ""
                log("通讯密钥协商成功")
            }
            return null
        }

        if (tail == "5A" && timeBuffer.isNotEmpty() && sessionKey.isNotEmpty()) {
            val merged = timeBuffer + hex
            val result = BleProtocol.decryptBody(merged.hexSlice(24, 16), sessionKey)
            if (result == "0000000000000000") {
                timeBuffer = ""
                log("门锁时间同步成功")
                statusText = "时间同步完成，等待门锁最终回执…"
            } else {
                timeBuffer = merged
            }
        }
        return null
    }

    // ---- 设备匹配 ----

    /** 把 ScanResult 拆成纯数据后交给 [matchesDoor] 判断，判据说明见那边。 */
    private fun matches(result: ScanResult, door: DoorConfig): Boolean = matchesDoor(
        address = result.device?.address ?: "",
        advertisedName = BleScanner.advertisedName(result),
        manufacturerHex = BleScanner.manufacturerHex(result),
        door = door,
    )

    // ---- 收尾 ----

    private fun finish(
        success: Boolean,
        message: String,
        door: DoorConfig,
        doors: DoorStore,
        settings: SettingsStore,
    ) {
        // 成功后把占位 MAC 补成真实地址。只认扫描阶段拿到的广播地址，
        // 缓存直连时 matchedAddress 为 null，不会误改。
        if (success) refinePlaceholderMac(door, doors)

        // 静默模式下的失败不写历史、不切失败态、不震动；成功仍然走正常路径
        val visible = !silent || success
        if (visible) {
            settings.addUnlock(door.id, door.displayName, success, message)
            setPhase(if (success) Phase.SUCCESS else Phase.FAILURE, message)
            log(message, if (success) LogLevel.INFO else LogLevel.ERROR)
            Haptics.notify(context, success, settings.prefs.haptics)
        } else {
            setPhase(Phase.IDLE, "准备就绪")
            log(message, LogLevel.DEBUG)
        }

        matchedAddress = null
        silent = false
        job = null
        settle(success, message)
    }

    /** 占位 MAC 的门禁，开锁成功后用真实广播地址补全前 2 字节；不满足条件就保持原样。 */
    private fun refinePlaceholderMac(door: DoorConfig, doors: DoorStore) {
        val real = resolvedRealMac(door, matchedAddress) ?: return
        val current = doors.doors.firstOrNull { it.id == door.id } ?: return
        val cached = current.cachedDeviceAddress
        doors.save(current.copy(mac = real))
        // save() 在 MAC 变化时会清缓存，这里把刚验证过的广播地址写回去
        if (cached != null) doors.cacheDevice(cached, door.id)
        log("已从广播补全真实 MAC：" + door.mac + " → " + real)
    }

    /** 前置校验失败：不写开锁记录，但回调一定要兑现。 */
    private fun failEarly(message: String) {
        setPhase(Phase.FAILURE, message)
        log(message, LogLevel.ERROR)
        settle(false, message)
    }

    /** 取出并清空回调，保证只兑现一次。 */
    private fun settle(success: Boolean, message: String) {
        val callback = onFinished ?: return
        onFinished = null
        callback(success, message)
    }

    private fun resetProtocolState() {
        handshakeOK = false
        commBuffer = ""
        timeBuffer = ""
        sessionKey = ""
    }

    private fun setPhase(next: Phase, status: String) {
        phase = next
        statusText = status
    }

    private fun short(uuid: String): String = uuid.take(8)

    /**
     * 写一条日志。可能从蓝牙回调线程调用，所以统一切回主线程再动 Compose 状态。
     * Dispatchers.Main.immediate 保证已经在主线程时是同步执行，顺序不会乱。
     */
    private fun log(text: String, level: LogLevel = LogLevel.INFO) {
        val line = LogLine(LocalTime.now().format(timeFormat), level, text)
        scope.launch {
            logs.add(line)
            while (logs.size > maxLogLines) {
                logs.removeAt(0)
            }
        }
    }
}
