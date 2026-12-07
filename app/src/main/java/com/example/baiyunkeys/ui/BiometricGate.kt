package com.example.baiyunkeys.ui

import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.example.baiyunkeys.ui.theme.BaiyunTheme

/**
 * 启动时的生物识别闸门。对照 iOS `RootView` 的 `lockAndAuthenticate`。
 *
 * 只挡**冷启动那一次**，从后台切回前台不再验 —— 开锁这件事必须随手就能做，
 * 每次切回都弹指纹会让人放弃用这个 App。
 *
 * 设备既没录入生物识别、也没设锁屏密码时**直接放行**：宁可少一道锁，
 * 也不能把人永久锁在自己的门外。iOS 那边也是这么处理的。
 */
@Composable
fun BiometricGate(onPass: () -> Unit) {
    val context = LocalContext.current
    val colors = BaiyunTheme.colors
    val pass by rememberUpdatedState(onPass)

    var message by remember { mutableStateOf<String?>(null) }
    var inFlight by remember { mutableStateOf(false) }

    fun authenticate() {
        val activity = context as? FragmentActivity
        if (activity == null) {
            // 理论上不会发生；真发生了也得放行，不能把人锁死
            pass()
            return
        }
        if (inFlight) return

        val allowed = allowedAuthenticators()
        if (BiometricManager.from(context).canAuthenticate(allowed) != BiometricManager.BIOMETRIC_SUCCESS) {
            pass()
            return
        }

        inFlight = true
        message = null

        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(context),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    inFlight = false
                    pass()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    inFlight = false
                    message = errString.toString().ifEmpty { "验证失败，请再试一次" }
                }

                override fun onAuthenticationFailed() {
                    // 单次不匹配不算结束，系统会让用户继续试，这里不动状态
                }
            },
        )

        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("解锁白云钥匙")
            .setSubtitle("进入前确认是本人")
            .setAllowedAuthenticators(allowed)
            .apply {
                // 允许用锁屏密码时不能再设否定按钮，否则构造时就抛异常
                if (allowed == BiometricManager.Authenticators.BIOMETRIC_WEAK) {
                    setNegativeButtonText("取消")
                }
            }
            .build()

        runCatching { prompt.authenticate(info) }.onFailure {
            inFlight = false
            message = it.message ?: "无法启动身份验证"
        }
    }

    LaunchedEffect(Unit) { authenticate() }

    Surface(color = colors.background, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("白云钥匙已锁定", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
            Gap(8)
            Text(
                text = message ?: "请通过身份验证后进入",
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = if (message != null) colors.danger else colors.textSecondary,
                textAlign = TextAlign.Center,
            )
            Gap(24)
            Button(
                onClick = { authenticate() },
                enabled = !inFlight,
                shape = RoundedCornerShape(BaiyunTheme.dimens.fieldRadius),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brand,
                    contentColor = Color.White,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (inFlight) "验证中…" else "解锁")
            }
        }
    }
}

/**
 * Android 11 起才支持把「生物识别」和「锁屏密码」一起交给 setAllowedAuthenticators，
 * 更早的系统只用生物识别，另配一个否定按钮。
 */
private fun allowedAuthenticators(): Int =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
    } else {
        BiometricManager.Authenticators.BIOMETRIC_WEAK
    }
