package com.example.baiyunkeys

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * 快捷设置磁贴：下拉通知栏点一下就开门。
 *
 * 这是 iOS「快捷指令 / 轻点背面 / Siri」在安卓这边最贴近的等价物。
 * 蓝牙开锁要跑几秒并且需要界面反馈，所以磁贴的做法和 iOS 的前台快捷指令一样：
 * 把 App 拉起来，由它接管整个流程，而不是在磁贴里偷偷跑完。
 */
class UnlockTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.let { tile ->
            tile.label = getString(R.string.tile_unlock)
            tile.state = Tile.STATE_INACTIVE
            tile.updateTile()
        }
    }

    override fun onClick() {
        super.onClick()

        val intent = Intent(this, MainActivity::class.java).apply {
            action = MainActivity.ACTION_UNLOCK
            // 不指定门禁 id，开当前选中的那个
            putExtra(MainActivity.EXTRA_DOOR_ID, "")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }

        // Android 14 起必须用 PendingIntent 那个重载，旧的直接抛异常
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(
                    this,
                    0,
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
