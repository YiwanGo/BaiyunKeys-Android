package com.example.baiyunkeys.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * 查本仓库最新 Release 做版本检查。走 GitHub v3 REST API，不需要 token。
 * 对照 iOS `Core/UpdateChecker.swift`。
 *
 * 注意 [REPOSITORY] 指向**安卓自己的仓库**，不是 iOS 那个 —— 两边版本号各自演进。
 */
object UpdateChecker {

    /** 发布时打 tag（如 `v0.2.0`），这个接口就会返回它。 */
    const val REPOSITORY = "YiwanGo/BaiyunKeys-Android"

    class UpdateException(message: String) : Exception(message)

    data class Release(
        /** 例如 `v0.2.0` 或 `0.2.0`。 */
        val tag: String,
        /** Release 标题，为空则取 tag。 */
        val title: String,
        /** Release 正文（Markdown）。 */
        val notes: String,
        /** GitHub 上的 Release 页面链接。 */
        val webUrl: String,
    )

    private val json = Json { ignoreUnknownKeys = true }

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    /** 取 latest release。GitHub 不把 draft / prerelease 算进 latest。 */
    suspend fun fetchLatest(): Release = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://api.github.com/repos/" + REPOSITORY + "/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .get()
            .build()

        val body = try {
            client.newCall(request).execute().use { response ->
                when (response.code) {
                    in 200..299 -> response.body?.string().orEmpty()
                    403, 429 -> throw UpdateException("GitHub 请求过于频繁，请稍后重试")
                    404 -> throw UpdateException("还没有发布任何版本")
                    else -> throw UpdateException("检查更新失败：HTTP " + response.code)
                }
            }
        } catch (error: IOException) {
            throw UpdateException("检查更新失败：连不上 GitHub")
        }

        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
            ?: throw UpdateException("返回数据解析失败")

        val tag = text(root, "tag_name")
        val url = text(root, "html_url")
        if (tag.isEmpty() || url.isEmpty()) throw UpdateException("返回数据解析失败")

        Release(
            tag = tag,
            title = text(root, "name").ifEmpty { tag },
            notes = text(root, "body"),
            webUrl = url,
        )
    }

    /**
     * 语义化版本比较：`latest > current` 返回 true。允许带 `v` 前缀。
     * 不处理 SemVer 的 pre-release 规则（只按数字段比大小），够本 App 用。
     */
    fun isNewer(latest: String, current: String): Boolean {
        val l = parseVersion(latest)
        val c = parseVersion(current)
        for (index in 0 until maxOf(l.size, c.size)) {
            val left = l.getOrElse(index) { 0 }
            val right = c.getOrElse(index) { 0 }
            if (left > right) return true
            if (left < right) return false
        }
        return false
    }

    /** `v1.7.0-beta` → [1, 7, 0]：去掉 v 前缀，每段只取开头的数字。 */
    fun parseVersion(raw: String): List<Int> =
        raw.trim(' ', 'v', 'V')
            .split(".")
            .mapNotNull { segment -> segment.takeWhile { it.isDigit() }.toIntOrNull() }

    private fun text(root: JsonObject, key: String): String =
        (root[key] as? JsonPrimitive)?.content?.takeIf { it != "null" }?.trim().orEmpty()
}
