package com.example.baiyunkeys

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * 「后台开锁」磁贴：点一下**不打开 App**，由 [BackgroundUnlockService] 跑完整个流程，
 * 结果用 Toast 告诉你。
 *
 * iOS 那边有两个快捷指令（前台的「立即开锁」和后台的「后台开锁」），
 * 这里一一对应：[UnlockTileService] 是前台那个，这个是后台那个。
 *
 * 前台那个能看到完整运行日志，排障时有用；这个真正做到「下拉、点一下、门开了」。
 *
 * **兜底**：Android 12 起「从后台拉起前台服务」有一堆限制，我不确定快捷设置磁贴
 * 一定在豁免名单里。拉不起来就退回前台那条路（打开 App 开锁），
 * 总比点了没反应强。
 */
class BackgroundUnlockTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.let { tile ->
            tile.label = getString(R.string.tile_unlock_background)
            tile.state = Tile.STATE_INACTIVE
            tile.updateTile()
        }
    }

    override fun onClick() {
        super.onClick()

        // 不指定门禁 id，开当前选中的那个
        val started = runCatching {
            startForegroundService(BackgroundUnlockService.intent(this, ""))
        }.isSuccess

        if (!started) launchAppAndUnlock()
    }

    private fun launchAppAndUnlock() {
        val intent = Intent(this, MainActivity::class.java).apply {
            action = MainActivity.ACTION_UNLOCK
            putExtra(MainActivity.EXTRA_DOOR_ID, "")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }

        // Android 14 起必须用 PendingIntent 那个重载，旧的直接抛异常
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(
                    this,
                    1,
                    intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
