package com.example.baiyunkeys

import android.app.Application
import com.example.baiyunkeys.core.CrashHandler

/** 最早时机安装崩溃捕获，之后任何未处理异常都会写到私有目录。 */
class BaiyunApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashHandler.install(this)
    }
}
