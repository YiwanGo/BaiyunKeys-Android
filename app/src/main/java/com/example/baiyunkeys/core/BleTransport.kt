package com.example.baiyunkeys.core

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 传输层失败。
 *
 * [retryable] 默认 true —— 连不上、超时、掉线这类都值得再试一次。
 * 只有「这次试不通，下次也不会通」的情况才传 false（权限没给、蓝牙没开、
 * 设备上找不到可读写的特征），免得白白重试几轮才给用户报错。
 */
class BleException(
    message: String,
    val retryable: Boolean = true,
) : Exception(message)

/** 客户端特征配置描述符，订阅通知靠写它。 */
private val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

/** 部分 OEM（三星、小米常见）连上立刻发现服务会返回空列表，等一下再发。 */
private const val DISCOVERY_SETTLE_MS = 600L

/**
 * 扫描器。不按 service UUID 过滤 —— 跟 iOS 一样扫全部再按名字 / MAC / 广播数据匹配。
 *
 * 为什么不用 ScanFilter 按 MAC 过滤（明明安卓支持）：门禁的 MAC 可能是
 * [BleProtocol.macFromBluetoothName] 从蓝牙名推出来的，前两字节是填的 0，
 * 跟真实广播地址对不上，按地址过滤会把门锁自己挡在外面。
 */
@SuppressLint("MissingPermission")
object BleScanner {

    /** 广播里能读到的名字：先取广播包里的 local name，再退回设备名。 */
    fun advertisedName(result: ScanResult): String =
        (result.scanRecord?.deviceName ?: result.device?.name ?: "").uppercase()

    /**
     * 厂商数据的十六进制串。iOS 拿到的那份含前两字节小端公司 ID，
     * 安卓这边是按公司 ID 拆好的，补回去才能和 iOS 的匹配逻辑对齐。
     */
    fun manufacturerHex(result: ScanResult): List<String> {
        val data = result.scanRecord?.manufacturerSpecificData ?: return emptyList()
        val out = ArrayList<String>(data.size())
        for (i in 0 until data.size()) {
            val id = data.keyAt(i)
            val bytes = data.valueAt(i) ?: continue
            val full = byteArrayOf((id and 0xFF).toByte(), ((id shr 8) and 0xFF).toByte()) + bytes
            out.add(Hex.hexFromBytes(full))
        }
        return out
    }

    /**
     * 扫到第一个满足 [matches] 的设备就返回并停止扫描。
     */
    suspend fun find(
        context: Context,
        timeoutMs: Long,
        matches: (ScanResult) -> Boolean,
        preferred: ((ScanResult) -> Boolean)? = null,
        preferredWindowMs: Long = 0L,
    ): BluetoothDevice {
        // 扫描需要定位权限 + 定位服务（Manifest 未声明 neverForLocation）
        BlePermissions.scanIssue(context)?.let {
            throw BleException(it, retryable = false)
        }
        val scanner = BlePermissions.adapter(context)?.bluetoothLeScanner
            ?: throw BleException("蓝牙扫描器不可用，请确认蓝牙已打开")

        return try {
            withTimeout(timeoutMs) {
                suspendCancellableCoroutine { continuation ->
                    val handler = Handler(Looper.getMainLooper())
                    var fallback: ScanResult? = null
                    var settleDevice: ((BluetoothDevice) -> Unit)? = null

                    val callback = object : ScanCallback() {
                        override fun onScanResult(callbackType: Int, result: ScanResult) {
                            if (!continuation.isActive) return
                            if (!matches(result)) return

                            val device = result.device ?: return
                            // 没设 preferred 或就是优先门 → 立即返回（保持原行为）
                            if (preferred == null || preferred(result)) {
                                settleDevice?.invoke(device)
                                return
                            }
                            // 命中的是别的门：记下第一个备选，等一个短窗口看优先门出不出现
                            if (fallback == null && preferredWindowMs > 0) {
                                fallback = result
                                handler.postDelayed({
                                    if (continuation.isActive) settleDevice?.invoke(device)
                                }, preferredWindowMs)
                            } else if (fallback == null) {
                                settleDevice?.invoke(device)
                            }
                        }

                        override fun onScanFailed(errorCode: Int) {
                            if (!continuation.isActive) return
                            continuation.resumeWithException(
                                BleException("扫描启动失败（错误码 " + errorCode + "）")
                            )
                        }
                    }

                    settleDevice = { device ->
                        if (continuation.isActive) {
                            runCatching { scanner.stopScan(callback) }
                            handler.removeCallbacksAndMessages(null)
                            continuation.resume(device)
                        }
                    }

                    continuation.invokeOnCancellation {
                        handler.removeCallbacksAndMessages(null)
                        runCatching { scanner.stopScan(callback) }
                    }

                    val settings = ScanSettings.Builder()
                        .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                        .build()
                    runCatching { scanner.startScan(null, settings, callback) }
                        .onFailure {
                            continuation.resumeWithException(
                                BleException("无法启动扫描：" + it.message)
                            )
                        }
                }
            }
        } catch (error: TimeoutCancellationException) {
            throw BleException("扫描超时，未找到门锁，请靠近后重试")
        }
    }
}

/**
 * 一次 GATT 会话。
 *
 * 安卓 BLE 的头号坑：同一时刻只允许一个未完成的 GATT 操作，
 * 并发发出去的读 / 写 / 写描述符会被静默丢弃且没有任何回调。
 * 这里用一把 Mutex 把所有操作串起来，每个操作挂在自己的
 * CompletableDeferred 上等回调兑现，超时由 withTimeout 管。
 */
@SuppressLint("MissingPermission")
class BleSession(
    private val context: Context,
    private val device: BluetoothDevice,
) {

    /** 门锁主动推上来的帧。非预期断开时这个 channel 会带异常关闭。 */
    val notifications = Channel<ByteArray>(Channel.BUFFERED)

    private val operationLock = Mutex()
    private var gatt: BluetoothGatt? = null

    private var connectPending: CompletableDeferred<Unit>? = null
    private var discoverPending: CompletableDeferred<Unit>? = null
    private var readPending: CompletableDeferred<ByteArray>? = null
    private var writePending: CompletableDeferred<Unit>? = null
    private var descriptorPending: CompletableDeferred<Unit>? = null

    @Volatile
    private var closing = false

    private val callback = object : BluetoothGattCallback() {

        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> connectPending?.complete(Unit)
                BluetoothProfile.STATE_DISCONNECTED -> failAll(
                    BleException(
                        if (closing) "连接已关闭"
                        else "门锁连接已断开（status=" + status + "）"
                    )
                )
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                discoverPending?.complete(Unit)
            } else {
                discoverPending?.completeExceptionally(
                    BleException("服务发现失败（status=" + status + "）")
                )
            }
        }

        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int,
        ) {
            finishRead(value, status)
        }

        @Deprecated("Android 13 起改用带 value 参数的重载，这里为旧系统保留")
        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            if (Build.VERSION.SDK_INT >= 33) return
            @Suppress("DEPRECATION")
            finishRead(characteristic.value ?: ByteArray(0), status)
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            notifications.trySend(value)
        }

        @Deprecated("Android 13 起改用带 value 参数的重载，这里为旧系统保留")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
        ) {
            if (Build.VERSION.SDK_INT >= 33) return
            @Suppress("DEPRECATION")
            notifications.trySend(characteristic.value ?: ByteArray(0))
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                writePending?.complete(Unit)
            } else {
                writePending?.completeExceptionally(
                    BleException("写入失败（status=" + status + "）")
                )
            }
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int,
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                descriptorPending?.complete(Unit)
            } else {
                descriptorPending?.completeExceptionally(
                    BleException("订阅失败（status=" + status + "）")
                )
            }
        }

        private fun finishRead(value: ByteArray, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                readPending?.complete(value)
            } else {
                readPending?.completeExceptionally(
                    BleException("读取失败（status=" + status + "）")
                )
            }
        }
    }

    /** 掉线时让所有挂着的操作立刻失败，避免傻等到超时。 */
    private fun failAll(error: BleException) {
        connectPending?.completeExceptionally(error)
        discoverPending?.completeExceptionally(error)
        readPending?.completeExceptionally(error)
        writePending?.completeExceptionally(error)
        descriptorPending?.completeExceptionally(error)
        notifications.close(error)
    }

    private fun requireGatt(): BluetoothGatt = gatt ?: throw BleException("GATT 连接尚未建立")

    suspend fun connect(timeoutMs: Long) {
        val pending = CompletableDeferred<Unit>()
        connectPending = pending
        gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
            ?: throw BleException("无法建立 GATT 连接")
        try {
            withTimeout(timeoutMs) { pending.await() }
        } catch (error: TimeoutCancellationException) {
            throw BleException("连接门锁超时，请靠近门锁后重试")
        } finally {
            connectPending = null
        }
    }

    suspend fun discoverServices(timeoutMs: Long): List<BluetoothGattService> {
        val target = requireGatt()
        val pending = CompletableDeferred<Unit>()
        discoverPending = pending
        delay(DISCOVERY_SETTLE_MS)
        if (!target.discoverServices()) throw BleException("无法启动服务发现")
        try {
            withTimeout(timeoutMs) { pending.await() }
        } catch (error: TimeoutCancellationException) {
            throw BleException("蓝牙服务发现超时")
        } finally {
            discoverPending = null
        }
        return target.services ?: emptyList()
    }

    suspend fun read(characteristic: BluetoothGattCharacteristic, timeoutMs: Long): ByteArray =
        operationLock.withLock {
            val target = requireGatt()
            val pending = CompletableDeferred<ByteArray>()
            readPending = pending
            if (!target.readCharacteristic(characteristic)) throw BleException("无法发起读取")
            try {
                withTimeout(timeoutMs) { pending.await() }
            } catch (error: TimeoutCancellationException) {
                throw BleException("读取门锁随机数超时")
            } finally {
                readPending = null
            }
        }

    /** 优先 write-with-response，设备只支持无回执时退到 no-response（对齐 iOS）。 */
    suspend fun write(
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray,
        timeoutMs: Long,
    ) {
        operationLock.withLock {
            val target = requireGatt()
            val withResponse =
                characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0
            val writeType = if (withResponse) {
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            } else {
                BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            }

            val pending = CompletableDeferred<Unit>()
            writePending = pending
            val started = if (Build.VERSION.SDK_INT >= 33) {
                target.writeCharacteristic(characteristic, value, writeType) ==
                    BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                run {
                    characteristic.writeType = writeType
                    characteristic.value = value
                    target.writeCharacteristic(characteristic)
                }
            }
            if (!started) throw BleException("无法发起写入")
            try {
                withTimeout(timeoutMs) { pending.await() }
            } catch (error: TimeoutCancellationException) {
                throw BleException("写入开锁指令超时")
            } finally {
                writePending = null
            }
        }
    }

    /** 订阅一个特征：开本地通知 + 往 CCCD 写使能值，两步缺一不可。 */
    suspend fun subscribe(characteristic: BluetoothGattCharacteristic, timeoutMs: Long) {
        operationLock.withLock {
            val target = requireGatt()
            if (!target.setCharacteristicNotification(characteristic, true)) {
                throw BleException("无法开启通知")
            }

            val cccd = characteristic.getDescriptor(CCCD_UUID) ?: return@withLock
            val enableValue =
                if (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) {
                    BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                } else {
                    BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                }

            val pending = CompletableDeferred<Unit>()
            descriptorPending = pending
            val started = if (Build.VERSION.SDK_INT >= 33) {
                target.writeDescriptor(cccd, enableValue) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                run {
                    cccd.value = enableValue
                    target.writeDescriptor(cccd)
                }
            }
            if (!started) throw BleException("无法写入订阅描述符")
            try {
                withTimeout(timeoutMs) { pending.await() }
            } catch (error: TimeoutCancellationException) {
                throw BleException("订阅确认超时")
            } finally {
                descriptorPending = null
            }
        }
    }

    fun close() {
        closing = true
        notifications.close()
        runCatching { gatt?.disconnect() }
        runCatching { gatt?.close() }
        gatt = null
    }
}

/** 一个服务里挑出来的读 / 写 / 通知特征。 */
data class Endpoints(
    val service: BluetoothGattService,
    val read: BluetoothGattCharacteristic,
    val write: BluetoothGattCharacteristic,
    val notifiables: List<BluetoothGattCharacteristic>,
)

/**
 * 按 iOS 的规则挑服务：枚举全部服务，认第一个同时含可读 + 可写特征的那个。
 * 比按 service UUID 过滤兼容性好，不同批次门锁的 UUID 并不一致。
 */
fun pickEndpoints(services: List<BluetoothGattService>): Endpoints? {
    for (service in services) {
        val characteristics = service.characteristics ?: continue
        val read = characteristics.firstOrNull {
            it.properties and BluetoothGattCharacteristic.PROPERTY_READ != 0
        }
        val write = characteristics.firstOrNull {
            it.properties and (
                BluetoothGattCharacteristic.PROPERTY_WRITE or
                    BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                ) != 0
        }
        if (read == null || write == null) continue

        val notifiables = characteristics.filter {
            it.properties and (
                BluetoothGattCharacteristic.PROPERTY_NOTIFY or
                    BluetoothGattCharacteristic.PROPERTY_INDICATE
                ) != 0
        }
        return Endpoints(service, read, write, notifiables)
    }
    return null
}
