package com.example.baiyunkeys.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.SettingsInputAntenna
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import com.example.baiyunkeys.core.Activation
import com.example.baiyunkeys.core.BaiyunApi
import com.example.baiyunkeys.core.DoorStore
import com.example.baiyunkeys.core.FetchMethod
import com.example.baiyunkeys.core.Hex
import com.example.baiyunkeys.core.SettingsStore
import com.example.baiyunkeys.ui.theme.BaiyunTheme
import kotlinx.coroutines.launch

/**
 * 「自动获取配置」。对照 iOS `ConfigView.autoFetchCard` ——
 * 方式用 [PrefMenuRow] 下拉选，下面按方式切换输入项，最后一枚「获取配置」。
 *
 * 三条通道见 [BaiyunApi] 和 [Activation]。手机号和身份证号**只在内存里**，
 * 用完就没了；OpenID 和 SM2 那对密钥按文档要求记在本机免重填。
 */
@Composable
fun AutoFetchCard(
    doors: DoorStore,
    settings: SettingsStore,
    onToast: (String, Boolean) -> Unit,
) {
    val colors = BaiyunTheme.colors
    val scope = rememberCoroutineScope()
    val prefs = settings.prefs

    var phone by remember { mutableStateOf("") }
    var idCard by remember { mutableStateOf("") }
    var openIdInput by remember { mutableStateOf("") }
    var smPublicKeyInput by remember { mutableStateOf("") }
    var smPrivateKeyInput by remember { mutableStateOf("") }
    var fetching by remember { mutableStateOf(false) }

    // 首次进来把本机记住的 OpenID / SM2 公私钥回填到输入框
    LaunchedEffect(Unit) {
        if (openIdInput.isEmpty()) openIdInput = prefs.openId
        if (smPublicKeyInput.isEmpty()) smPublicKeyInput = prefs.smPublicKey
        if (smPrivateKeyInput.isEmpty()) smPrivateKeyInput = prefs.smPrivateKey
    }

    // 阈值按 iOS 口径：手机号 >= 11、身份证 >= 15、OpenID >= 8
    val canFetch = when (prefs.fetchMethod) {
        // 不传 xx 字段服务器就不加密下发，等效 openid 方式，用不上，按钮置灰
        FetchMethod.OPENID_SM2 -> false
        FetchMethod.IDCARD -> phone.length >= 11 && idCard.length >= 15
        FetchMethod.OPENID -> phone.length >= 11 && openIdInput.trim().length >= 8
    }

    fun fetchConfigs() {
        if (fetching || !canFetch) return
        scope.launch {
            fetching = true
            try {
                val entrances = when (prefs.fetchMethod) {
                    FetchMethod.IDCARD -> {
                        val auth = BaiyunApi.login(phone, idCard, settings.installId)
                        try {
                            BaiyunApi.entranceGuards(auth)
                        } finally {
                            BaiyunApi.logout(auth)
                        }
                    }

                    FetchMethod.OPENID -> {
                        val normalized = openIdInput.trim()
                        val result = BaiyunApi.entranceGuardsByOpenId(phone, normalized)
                        settings.update { it.copy(openId = normalized) }
                        result
                    }

                    FetchMethod.OPENID_SM2 -> {
                        val normalizedOpenId = openIdInput.trim()
                        val pub = smPublicKeyInput.trim()
                        val priv = smPrivateKeyInput.trim()
                        val result = Activation.fetchDecryptedGuards(
                            phone = phone,
                            openId = normalizedOpenId,
                            smPublicKey = pub,
                            smPrivateKey = priv,
                        )
                        settings.update {
                            it.copy(
                                openId = normalizedOpenId,
                                smPublicKey = pub,
                                smPrivateKey = priv,
                            )
                        }
                        result
                    }
                }

                if (entrances.isEmpty()) {
                    onToast("接口未返回门禁数据，请核对信息", true)
                } else {
                    val added = doors.merge(entrances)
                    val missingName = entrances.count { it.bluetoothName.isEmpty() }
                    idCard = ""
                    var message = "成功导入 " + entrances.size + " 条，新增 " + added + " 条"
                    if (missingName > 0) {
                        message += "；有 " + missingName + " 条缺蓝牙名称，需手动补全"
                    }
                    onToast(message, missingName > 0)
                }
            } catch (failure: Exception) {
                onToast(failure.message ?: "获取失败，请稍后重试", true)
            }
            fetching = false
        }
    }

    Card {
        CardHeader(
            title = "自动获取配置",
            subtitle = "从官方拉取已授权门禁",
            icon = Icons.Filled.SettingsInputAntenna,
            tint = colors.info,
        )

        PrefMenuRow(
            title = "方式",
            current = prefs.fetchMethod,
            options = FetchMethod.entries.toList(),
            label = { it.label },
            onPick = { picked -> settings.update { it.copy(fetchMethod = picked) } },
        )

        FlatField(
            title = "手机号",
            value = phone,
            onValueChange = { phone = it },
            placeholder = "请输入绑定的手机号",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
        )

        when (prefs.fetchMethod) {
            FetchMethod.IDCARD -> {
                FlatField(
                    title = "身份证号",
                    value = idCard,
                    onValueChange = { idCard = it },
                    placeholder = "请输入身份证号码",
                )
                NoteText(
                    text = "手机号与身份证号会直接发给官方服务器换取门禁参数，不经过任何第三方，也不会保存下来。执行前请先在官方 App 退出登录，避免会话冲突。",
                    size = 12,
                )
            }

            FetchMethod.OPENID -> {
                FlatField(
                    title = "微信 OpenID",
                    value = openIdInput,
                    onValueChange = { openIdInput = it },
                    placeholder = "请输入本人的微信 OpenID",
                )
                NoteText(
                    text = "手机号会用官方 RSA 公钥加密后，连同本人微信 OpenID 一起发去官方换取门禁参数。OpenID 是账号身份标识，需自行获取一次，本机会记住免得重填。",
                    size = 12,
                )
            }

            FetchMethod.OPENID_SM2 -> {
                FlatField(
                    title = "微信 OpenID",
                    value = openIdInput,
                    onValueChange = { openIdInput = it },
                    placeholder = "请输入本人的微信 OpenID",
                )
                FlatField(
                    title = "SM2 公钥",
                    value = smPublicKeyInput,
                    onValueChange = { smPublicKeyInput = it },
                    placeholder = "04 开头，130 字符 hex",
                    monospaced = true,
                )
                if (smPublicKeyInput.isNotEmpty()) {
                    ValidationHint(
                        ok = isValidSmPublicKey(smPublicKeyInput),
                        text = if (isValidSmPublicKey(smPublicKeyInput)) "格式正确"
                        else "需为 130 位十六进制、04 开头",
                    )
                }
                FlatField(
                    title = "SM2 私钥",
                    value = smPrivateKeyInput,
                    onValueChange = { smPrivateKeyInput = it },
                    placeholder = "64 字符 hex",
                    monospaced = true,
                )
                if (smPrivateKeyInput.isNotEmpty()) {
                    ValidationHint(
                        ok = isValidSmPrivateKey(smPrivateKeyInput),
                        text = if (isValidSmPrivateKey(smPrivateKeyInput)) "格式正确"
                        else "需为 64 位十六进制",
                    )
                }
                NoteText(
                    text = "把本地生成的 SM2 公钥告诉服务器，之后服务器返回的每把门禁 key 都用这个公钥加密，本机用对应 SM2 私钥解回明文。公/私钥都存在本机，私钥等同实体钥匙，请妥善保管。",
                    size = 12,
                )
            }
        }

        FilledButton(
            title = if (fetching) "获取中…" else "获取配置",
            icon = if (fetching) null else Icons.Filled.CloudDownload,
            tint = colors.info,
            enabled = !fetching && canFetch,
            onClick = { fetchConfigs() },
        )
    }
}

private fun isValidSmPublicKey(value: String): Boolean {
    val clean = value.trim()
    return clean.length == 130 && clean.startsWith("04") && Hex.onlyHex(clean).length == 130
}

private fun isValidSmPrivateKey(value: String): Boolean = Hex.onlyHex(value).length == 64

/**
 * 显示「自动获取配置」前要过的访问码。
 *
 * 说清楚这是什么：它是**防误触的一道门帘，不是安全边界** —— 码写死在代码里，
 * 和 iOS / 网页版是同一个。真正的门槛在后面：要填你自己的手机号和身份证。
 */
@Composable
fun SecretCodeDialog(onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    val colors = BaiyunTheme.colors
    var input by remember { mutableStateOf("") }

    // 弹窗一打开就聚焦输入框、自动弹键盘 —— 连点 10 次才到这一步，
    // 用户不想再多点一次输入框。
    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    // 禁止点弹窗外关闭：连点 10 次时最后那几下容易落在弹窗外，
    // 默认行为会把刚打开的弹窗关掉，用户得重新点 10 次。
    // 只能点「取消 / 确定」或按系统返回键关闭。
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnClickOutside = false),
    ) {
        Surface(
            shape = RoundedCornerShape(BaiyunTheme.dimens.cardRadius),
            color = colors.surface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = "访问码",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                )
                NoteText(
                    text = "输入正确的访问码，显示「自动获取配置」。隐藏时在此页连点 5 次即可，无需访问码。",
                    size = 12,
                )

                FlatField(
                    title = "访问码",
                    value = input,
                    onValueChange = { input = it },
                    placeholder = "请输入访问码",
                    monospaced = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    fieldFocusRequester = focusRequester,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    QuietButton(
                        title = "取消",
                        tint = colors.textSecondary,
                        onClick = onDismiss,
                    )
                    Box(modifier = Modifier.weight(1f))
                    FilledButton(
                        title = "确定",
                        enabled = input.isNotEmpty(),
                        onClick = { onConfirm(input) },
                        modifier = Modifier.weight(2f),
                    )
                }
            }
        }
    }
}
