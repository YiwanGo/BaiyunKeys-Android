package com.example.baiyunkeys.core

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 兜底捕获未处理异常，把堆栈写到 App 私有目录，供「关于」页查看。
 *
 * 门禁参数属敏感信息，这份日志**只写堆栈和线程名**，不写任何业务数据；
 * 文件在 App 私有目录里，别的 App 和 adb 普通用户读不到。
 */
object CrashHandler {

    private const val FILE_NAME = "crash-log.txt"

    /** 面包屑：记录崩溃前最后做了什么，和堆栈一起写进日志。 */
    @Volatile
    private var breadcrumb: String = "（无）"

    fun leaveBreadcrumb(what: String) {
        breadcrumb = what
    }

    /** 在 Application 启动最早时机安装，之后所有未捕获异常都会落到这里。 */
    fun install(context: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write(context, thread, error) }
            // 交给系统默认处理器，保持原来的崩溃行为（用户仍会看到"应用已停止"）
            previous?.uncaughtException(thread, error)
        }
    }

    /** 读取最近一次崩溃日志；没有就返回 null。 */
    fun read(context: Context): String? =
        File(context.filesDir, FILE_NAME).takeIf { it.exists() }?.readText()?.takeIf { it.isNotBlank() }

    /**
     * 是否有值得展示的近期崩溃：日志文件存在、非空、且写入时间在 [maxAgeMs] 内。
     * 用文件的 lastModified 判断，不解析日志里的中文时间字符串。
     */
    fun hasRecentCrash(context: Context, maxAgeMs: Long): Boolean {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.exists() || !file.isFile) return false
        val age = System.currentTimeMillis() - file.lastModified()
        if (age < 0 || age > maxAgeMs) return false
        return file.readText().isNotBlank()
    }

    private fun write(context: Context, thread: Thread, error: Throwable) {
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        val stack = error.stackTrace.joinToString("\n") { "    at $it" }
        val cause = generateSequence(error.cause) { it.cause }
            .joinToString("\n\n") { "Caused by: ${it.javaClass.name}: ${it.message}\n" +
                it.stackTrace.joinToString("\n") { frame -> "    at $frame" } }

        val text = buildString {
            appendLine("时间：$time")
            appendLine("最后操作：$breadcrumb")
            appendLine("线程：${thread.name}")
            appendLine("异常：${error.javaClass.name}: ${error.message}")
            appendLine()
            appendLine(stack)
            if (cause.isNotEmpty()) {
                appendLine()
                appendLine(cause)
            }
            appendLine()
            appendLine("--- 以上为最近一次崩溃 ---")
        }
        File(context.filesDir, FILE_NAME).writeText(text)
    }
}
