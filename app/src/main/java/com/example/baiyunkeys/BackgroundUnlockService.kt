package com.example.baiyunkeys

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.baiyunkeys.core.DoorStore
import com.example.baiyunkeys.core.SettingsStore
import com.example.baiyunkeys.core.UnlockService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 不打开 App 跑完一次开锁。iOS `UnlockInBackgroundIntent` 的等价物。
 *
 * 为什么要前台服务：蓝牙连接要跑几秒，后台服务会被系统随时掐掉。
 * Android 14 起前台服务必须声明类型，这里是 `connectedDevice`。
 *
 * 反馈走两条路：
 * - 前台服务通知（Android 13+ 没给通知权限的话系统会藏掉，但服务照跑）；
 * - **Toast**，不需要任何权限，所以这是真正可靠的那条。
 */
class BackgroundUnlockService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var finished = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startAsForeground("正在开锁…")

        val doorId = intent?.getStringExtra(MainActivity.EXTRA_DOOR_ID).orEmpty()

        scope.launch {
            val doors = DoorStore(applicationContext)
            val settings = SettingsStore(applicationContext)
            doors.load()
            settings.load()

            doors.loadIssue?.let {
                settle(false, "门禁数据读不出来，请打开 App 处理")
                return@launch
            }

            val door = doors.doors.firstOrNull { it.id == doorId } ?: doors.current
            if (door == null) {
                settle(false, "还没有配置门禁")
                return@launch
            }

            // 快速模式下不管选的是哪个，扫到附近哪个开哪个
            val unlocker = UnlockService(applicationContext)
            if (settings.prefs.autoUnlockOnForeground && doors.doors.count { it.canUnlock } > 1) {
                unlocker.unlockAny(doors, settings) { ok, message -> settle(ok, message) }
            } else {
                unlocker.unlock(door, doors, settings) { ok, message -> settle(ok, message) }
            }
        }

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    /** 回调只会兑现一次，但多一道保险 —— 重复 stopSelf 会让系统抱怨。 */
    private fun settle(success: Boolean, message: String) {
        if (finished) return
        finished = true

        Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
        runCatching {
            notificationManager().notify(NOTIFICATION_ID, buildNotification(message, ongoing = false))
        }
        stopSelf()
    }

    private fun startAsForeground(text: String) {
        ensureChannel()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        } else {
            0
        }
        runCatching {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(text, ongoing = true),
                type,
            )
        }
    }

    private fun buildNotification(text: String, ongoing: Boolean): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher_monochrome)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setOngoing(ongoing)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

    private fun ensureChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.channel_background_unlock),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setShowBadge(false)
            description = "后台开锁时显示进度，不会响铃"
        }
        runCatching { notificationManager().createNotificationChannel(channel) }
    }

    private fun notificationManager(): NotificationManager =
        getSystemService(NOTIFICATION_SERVICE) as NotificationManager

    companion object {
        private const val CHANNEL_ID = "background_unlock"
        private const val NOTIFICATION_ID = 1001

        fun intent(context: android.content.Context, doorId: String): Intent =
            Intent(context, BackgroundUnlockService::class.java).apply {
                putExtra(MainActivity.EXTRA_DOOR_ID, doorId)
            }
    }
}
