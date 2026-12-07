package com.example.baiyunkeys

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.baiyunkeys.core.DoorConfig

/**
 * 桌面图标长按弹出的快捷方式，每套门禁一条，点一下直接开那扇门。
 * 和磁贴、直达链接走同一条通路（[MainActivity.ACTION_UNLOCK]）。
 *
 * 只放前几条：系统对动态快捷方式的数量有上限，放太多反而挤掉别的。
 */
object AppShortcuts {

    private const val MAX_SHORTCUTS = 4

    fun sync(context: Context, doors: List<DoorConfig>) {
        val usable = doors.filter { it.canUnlock }.take(MAX_SHORTCUTS)

        val shortcuts = usable.map { door ->
            ShortcutInfoCompat.Builder(context, "unlock_" + door.id)
                .setShortLabel(door.displayName)
                .setLongLabel("开锁 · " + door.displayName)
                .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
                .setIntent(
                    Intent(context, MainActivity::class.java).apply {
                        action = MainActivity.ACTION_UNLOCK
                        putExtra(MainActivity.EXTRA_DOOR_ID, door.id)
                    }
                )
                .build()
        }

        // 各家 ROM 对快捷方式的限制五花八门，失败了不该影响主流程
        runCatching { ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts) }
    }
}
