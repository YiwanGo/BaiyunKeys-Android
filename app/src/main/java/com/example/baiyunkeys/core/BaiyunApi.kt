package com.example.baiyunkeys.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * 「自动获取配置」：把已授权的门禁参数从官方接口取回本地。两条通道：
 *
 * - **手机号 + 身份证**（`www.pinganbaiyun.cn`）：先登录拿 token，再取列表，用完登出。
 * - **手机号 + 微信 OpenID**（`xcx.pinganbaiyun.cn`）：先用 OpenID 换 access_token，
 *   GET 取 RSA 公钥，手机号用公钥加密后换门禁列表。免身份证。
 *
 * 端点、请求头、载荷字段全部照 iOS `Core/BaiyunAPI.swift` 与网页 `js/core/baiyun-api.js`。
 * **原生 App 没有跨域限制，永远直连官方域名**，网页那套 Cloudflare 代理和
 * `directFetch` 开关在安卓上没有意义。
 *
 * `deviceInfo` 里那串固定的 iOS 值不是笔误：网页版跑在安卓 / 桌面浏览器上，
 * 送的也是这同一套写死的值（`brand: Apple`、`model: iPhone17,2`），而且能用。
 * 换成真实的安卓值是没验证过的赌博，所以照抄。唯一每台机器不同的是 `udid`。
 *
 * 这一层**不打任何日志**：手机号、身份证号、OpenID 都不能落到任何地方。
 */
object BaiyunApi {

    class ApiException(message: String) : Exception(message)

    data class Auth(val token: String, val loginUser: String, val phone: String)

    /** 握手接口的回执。我们只用它判断成败，返回的字段一个都不保存。 */
    data class GoHomeLoginResult(
        val newLoginToken: String,
        val phone: String,
        val name: String,
        val idCard: String,
    )

    /**
     * 加密版接口下发的一条门禁。[encryptedKey] 可能是明文（16~32 位十六进制，
     * 直接就是门禁 key），也可能是用你送上去的 SM2 公钥加密后的密文（C1C3C2 结构）。
     * 判断和解密在 [Activation] 里做，这一层只负责原样带出来。
     */
    data class EncryptedEntrance(
        val name: String,
        val mac: String,
        val bluetoothName: String,
        val encryptedKey: String,
    ) {
        fun toDoorConfig(key: String): DoorConfig =
            DoorConfig(name = name, mac = mac, key = key, bluetoothName = bluetoothName)
    }

    private const val BASE = "https://www.pinganbaiyun.cn"
    private const val BASE_XCX = "https://xcx.pinganbaiyun.cn"
    private const val APP_VERSION = "1.3.6"

    private val jsonMediaType = "application/json".toMediaType()
    private val json = Json { ignoreUnknownKeys = true }

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    // ---- 通道一：手机号 + 身份证 ----

    suspend fun login(phone: String, idCard: String, installId: String): Auth {
        val normalizedPhone = phone.trim()
        val payload = buildJsonObject {
            put("sex", 0)
            put("idcardNo", idCard.trim().uppercase())
            put(
                "deviceInfo",
                buildJsonObject {
                    put("osVersion", "18.7")
                    put("wifiMac", "02:00:00:00:00:00")
                    put("brand", "Apple")
                    put("os", 0)
                    put("udid", installId)
                    put("appVersion", APP_VERSION)
                    put("imsi", "46015")
                    put("model", "iPhone17,2")
                },
            )
            put("faceUploadCount", 0)
            put("isreal", 0)
            put("age", 0)
            put("appVersion", APP_VERSION)
            put("phone", normalizedPhone)
        }

        val response = request("/baiyunuser/account/login/v1", payload).asObject()
            ?: throw ApiException("登录返回数据解析失败")

        val state = (response["state"] as? JsonPrimitive)?.content
        val code = text(response["code"])
        if (state != "true" || code != "0000") {
            throw ApiException(text(response["msg"]).ifEmpty { "登录失败" })
        }

        val token = text(response["extension"])
        val loginUser = text(response.asObject("obj")?.get("id"))
        if (token.isEmpty() || loginUser.isEmpty()) {
            throw ApiException("登录返回数据缺失，请稍后重试")
        }
        return Auth(token = token, loginUser = loginUser, phone = normalizedPhone)
    }

    suspend fun entranceGuards(auth: Auth): List<DoorConfig> {
        val payload = buildJsonObject {
            put("pageNum", 0)
            put("pages", 0)
            put("pageSize", 0)
        }
        val response = request(
            path = "/baiyunuser/entranceguard/getList",
            body = payload,
            headers = mapOf("TOKEN" to auth.token, "LOGIN_USER" to auth.loginUser),
        )

        // 门禁数组藏在嵌套的 obj.data_list 里，递归收集
        val collected = ArrayList<JsonObject>()
        collect(response, collected)
        if (collected.isEmpty()) {
            (response.asObject()?.get("obj") as? JsonArray)
                ?.filterIsInstance<JsonObject>()
                ?.let { collected.addAll(it) }
        }
        return mapGuards(collected)
    }

    /** 登出失败无所谓，静默忽略（对齐 iOS 与网页）。 */
    suspend fun logout(auth: Auth) {
        runCatching {
            request(
                path = "/baiyunuser/account/loginOut",
                body = buildJsonObject { put("phone", auth.phone) },
                headers = mapOf("TOKEN" to auth.token, "LOGIN_USER" to auth.loginUser),
            )
        }
    }

    // ---- 通道二：手机号 + OpenID（三步）----

    suspend fun entranceGuardsByOpenId(phone: String, openId: String): List<DoorConfig> {
        val accessToken = checkState(openId)
        val publicKey = fetchRsaPublicKey(accessToken)
        return guardListByPhone(phone, accessToken, publicKey)
    }

    /** OpenID 换 access_token。SM2 那条通道也要用，所以不是 private。 */
    internal suspend fun checkState(openId: String): String {
        val response = request(
            path = "/mini_program/api_01/check_state",
            body = buildJsonObject {
                put("openId", openId.trim())
                put("oper_type", "INDEX")
            },
            base = BASE_XCX,
        )
        val first = firstOf(response)
        return text(first?.get("access_token")).ifEmpty {
            throw ApiException(
                text(first?.get("resp_msg"))
                    .ifEmpty { "OpenID 换取令牌失败，请确认 OpenID 正确且未过期" }
            )
        }
    }

    /** GET 取服务端 RSA 公钥。两条 OpenID 通道都要用。 */
    private suspend fun fetchRsaPublicKey(accessToken: String): String {
        val response = request(
            path = "/health_passport/api_001_health_passport/get_rsa_public_key",
            method = "GET",
            headers = mapOf("cloud_shield_token" to accessToken),
            base = BASE_XCX,
        )
        val first = firstOf(response)
        return text(first?.get("result")).ifEmpty {
            throw ApiException(text(first?.get("resp_msg")).ifEmpty { "获取 RSA 公钥失败" })
        }
    }

    private suspend fun guardListByPhone(
        phone: String,
        accessToken: String,
        publicKeyPem: String,
    ): List<DoorConfig> {
        val encrypted = Rsa.encrypt("{\"phone\":\"" + phone.trim() + "\"}", publicKeyPem)
        val response = request(
            path = "/p_021_health_passport/api_007_wbyw_002/get_guard_list_by_phone",
            body = buildJsonObject { put("key", encrypted) },
            headers = mapOf("cloud_shield_token" to accessToken),
            base = BASE_XCX,
        )

        val first = firstOf(response)
        val respCode = text(first?.get("resp_code"))
        if (respCode.isNotEmpty() && respCode != "000000000000") {
            throw ApiException(text(first?.get("resp_msg")).ifEmpty { "获取门禁列表失败" })
        }
        val list = (first?.get("data_list") as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
        return mapGuards(list)
    }

    // ---- 通道三：手机号 + OpenID + SM2 ----

    /**
     * 握手：把本机的 SM2 公钥送上去，服务器之后才会用它加密下发 productKey。
     *
     * `login_token` 永远传空串，返回的 token 也**不保存** —— 服务器不要求带上次的，
     * 存了反而要操心过期。
     */
    internal suspend fun goHomeServiceLogin(
        openId: String,
        loginToken: String,
        smPublicKey: String,
        accessToken: String,
    ): GoHomeLoginResult {
        val response = request(
            path = "/p_021_health_passport/api_007_wbyw_002/go_home_service_login",
            body = buildJsonObject {
                put("openId", openId.trim())
                put("login_token", loginToken)
                put("sm_publickey", smPublicKey.trim())
            },
            headers = mapOf("cloud_shield_token" to accessToken),
            base = BASE_XCX,
        )

        val first = firstOf(response)
        val respCode = text(first?.get("resp_code"))
        if (respCode.isNotEmpty() && respCode != "000000000000") {
            throw ApiException(text(first?.get("resp_msg")).ifEmpty { "激活握手失败" })
        }
        return GoHomeLoginResult(
            newLoginToken = text(first?.get("token")),
            phone = text(first?.get("phone")),
            name = text(first?.get("name")),
            idCard = text(first?.get("id_card")),
        )
    }

    /**
     * 拉门禁列表，productKey 原样带出来（可能明文也可能密文）。
     *
     * RSA payload **只带 phone**，不补别的字段 —— 服务器要带上某个 xx 字段才会
     * SM2 加密下发，那个字段还没扒出来。只传 phone 的话返的是明文。
     */
    internal suspend fun encryptedEntranceGuards(
        phone: String,
        accessToken: String,
    ): List<EncryptedEntrance> {
        val publicKey = fetchRsaPublicKey(accessToken)
        val encrypted = Rsa.encrypt("{\"phone\":\"" + phone.trim() + "\"}", publicKey)

        val response = request(
            path = "/p_021_health_passport/api_007_wbyw_002/get_guard_list_by_phone",
            body = buildJsonObject { put("key", encrypted) },
            headers = mapOf("cloud_shield_token" to accessToken),
            base = BASE_XCX,
        )

        val first = firstOf(response)
        val respCode = text(first?.get("resp_code"))
        if (respCode.isNotEmpty() && respCode != "000000000000") {
            throw ApiException(text(first?.get("resp_msg")).ifEmpty { "获取门禁列表失败" })
        }
        val list = (first?.get("data_list") as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
        return mapEncryptedGuards(list)
    }

    /** 和 [mapGuards] 同一套字段别名，只是 key 不做校验也不解密，原样带出来。 */
    private fun mapEncryptedGuards(list: List<JsonObject>): List<EncryptedEntrance> =
        list.mapNotNull { item ->
            val bluetoothName = text(item["bluetoothName"]).uppercase()

            var mac = Hex.formatMac(text(item["macNum"]).ifEmpty { text(item["mac"]) })
            if (!Hex.isValidMac(mac) && bluetoothName.isNotEmpty()) {
                BleProtocol.macFromBluetoothName(bluetoothName)?.let { mac = it }
            }

            val encryptedKey = text(item["productKey"]).ifEmpty { text(item["key"]) }
            if (mac.isEmpty() || encryptedKey.isEmpty()) return@mapNotNull null

            val name = listOf(
                text(item["address"]),
                text(item["name"]),
                text(item["doorName"]),
            ).firstOrNull { it.isNotEmpty() } ?: "导入门禁"

            EncryptedEntrance(
                name = name,
                mac = mac,
                bluetoothName = bluetoothName,
                encryptedKey = encryptedKey,
            )
        }

    // ---- 字段映射 ----

    /**
     * 两条通道下发的字段名一致，抽出公共映射：
     * - 名称：address / name / doorName 三选一，都没有就叫「导入门禁」
     * - MAC：macNum / mac；**不合法**且有蓝牙名时由蓝牙名推一个
     *   （网页只在 MAC 为空时才推，iOS 是按合法性判断，iOS 更稳，跟 iOS）
     * - Key：productKey / key
     * - 丢掉 MAC 或 Key 为空的
     */
    private fun mapGuards(list: List<JsonObject>): List<DoorConfig> = list.mapNotNull { item ->
        val bluetoothName = text(item["bluetoothName"]).uppercase()

        var mac = Hex.formatMac(text(item["macNum"]).ifEmpty { text(item["mac"]) })
        if (!Hex.isValidMac(mac) && bluetoothName.isNotEmpty()) {
            BleProtocol.macFromBluetoothName(bluetoothName)?.let { mac = it }
        }

        val key = Hex.sanitizeKey(text(item["productKey"]).ifEmpty { text(item["key"]) })
        if (mac.isEmpty() || key.isEmpty()) return@mapNotNull null

        val name = listOf(
            text(item["address"]),
            text(item["name"]),
            text(item["doorName"]),
        ).firstOrNull { it.isNotEmpty() } ?: "导入门禁"

        DoorConfig(name = name, mac = mac, key = key, bluetoothName = bluetoothName)
    }

    private fun collect(node: JsonElement?, into: MutableList<JsonObject>) {
        when (node) {
            is JsonArray -> node.forEach { collect(it, into) }
            is JsonObject -> {
                (node["data_list"] as? JsonArray)?.filterIsInstance<JsonObject>()
                    ?.let { into.addAll(it) }
                node["obj"]?.let { collect(it, into) }
            }
            else -> Unit
        }
    }

    // ---- 请求 ----

    private suspend fun request(
        path: String,
        body: JsonObject? = null,
        method: String = "POST",
        headers: Map<String, String> = emptyMap(),
        base: String = BASE,
    ): JsonElement = withContext(Dispatchers.IO) {
        val builder = Request.Builder()
            .url(base + path)
            .header("Accept", "*/*")
            .header("Accept-Language", "zh-Hans-US;q=1, en-US;q=0.9")

        if (method == "GET") {
            builder.get()
        } else {
            builder.post((body?.toString() ?: "{}").toRequestBody(jsonMediaType))
        }
        headers.forEach { (name, value) -> builder.header(name, value) }

        val responseText = try {
            client.newCall(builder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (raw.isEmpty()) {
                    throw ApiException("返回数据为空（HTTP " + response.code + "）")
                }
                if (!response.isSuccessful) {
                    val message = runCatching {
                        text(json.parseToJsonElement(raw).asObject()?.get("msg"))
                    }.getOrDefault("")
                    throw ApiException(
                        message.ifEmpty { "请求失败：HTTP " + response.code }
                    )
                }
                raw
            }
        } catch (error: IOException) {
            throw ApiException("连不上官方服务器，请检查网络后重试")
        }

        runCatching { json.parseToJsonElement(responseText) }
            .getOrElse { throw ApiException("返回数据解析失败") }
    }

    // ---- JSON 小工具 ----

    /** 接口有时返回对象、有时返回单元素数组，统一取第一个对象。 */
    private fun firstOf(element: JsonElement): JsonObject? = when (element) {
        is JsonArray -> element.firstOrNull() as? JsonObject
        is JsonObject -> element
        else -> null
    }

    private fun JsonElement.asObject(): JsonObject? = this as? JsonObject

    private fun JsonObject.asObject(key: String): JsonObject? = this[key] as? JsonObject

    /** 取字符串值，null / 缺失都返回空串；数字也按字面量取。 */
    private fun text(element: JsonElement?): String {
        if (element == null || element is JsonNull) return ""
        return (element as? JsonPrimitive)?.content?.trim() ?: ""
    }
}
