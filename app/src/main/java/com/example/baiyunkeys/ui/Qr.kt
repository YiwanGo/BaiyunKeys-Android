package com.example.baiyunkeys.ui

import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.baiyunkeys.core.QrCode
import com.example.baiyunkeys.ui.theme.BaiyunTheme
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 可嵌入的扫码取景框。对照 iOS `Features/QRScannerView.swift` ——
 * 它在那边也是直接放在导入弹窗里的一块，不是独立页面。
 *
 * 解码全程离线（ZXing），不依赖 Google Play 服务。扫到一次就不再回调，
 * 免得同一个码连续触发好几次导入。调用方负责先拿到相机权限。
 */
@Composable
fun QrScannerView(
    onScan: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lifecycleOwner = LocalLifecycleOwner.current

    // 解码放单独线程；回调在分析线程上，不能碰 Compose 状态，用原子量兜住「只触发一次」
    val executor = remember { Executors.newSingleThreadExecutor() }
    val done = remember { AtomicBoolean(false) }

    DisposableEffect(Unit) {
        onDispose { executor.shutdown() }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            val future = ProcessCameraProvider.getInstance(ctx)
            future.addListener(
                {
                    runCatching {
                        val provider = future.get()

                        val preview = Preview.Builder().build()
                        preview.setSurfaceProvider(previewView.surfaceProvider)

                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                        analysis.setAnalyzer(executor) { image ->
                            val text = decode(image)
                            image.close()
                            if (text != null && done.compareAndSet(false, true)) {
                                ContextCompat.getMainExecutor(ctx).execute {
                                    onScan(text)
                                    // iOS QRScannerView 扫到码后 onScan + onDismiss，
                                    // 成功就关掉扫码页，不留在页面上。
                                    onDismiss()
                                }
                            }
                        }

                        provider.unbindAll()
                        provider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            analysis,
                        )
                    }
                },
                ContextCompat.getMainExecutor(ctx),
            )
            previewView
        },
    )
}

/**
 * 把一段文本画成二维码。生成 640x640 的位图有点耗时，放后台协程，
 * 别卡住弹窗的升起动画。
 */
/** 二维码生成状态。必须区分「还在算」和「算不出来」，否则失败时会永远停在生成中。 */
private sealed interface QrState {
    data object Loading : QrState
    data class Ready(val bitmap: ImageBitmap) : QrState
    data object Failed : QrState
}

@Composable
fun QrImage(
    payload: String,
    modifier: Modifier = Modifier,
    fillHeight: Boolean = false,
    maxWidth: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp.Infinity,
) {
    val colors = BaiyunTheme.colors
    val state by produceState<QrState>(initialValue = QrState.Loading, key1 = payload) {
        value = withContext(Dispatchers.IO) {
            QrCode.bitmap(payload)?.let { QrState.Ready(it.asImageBitmap()) } ?: QrState.Failed
        }
    }

    val bitmap = (state as? QrState.Ready)?.bitmap
    if (bitmap == null) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .widthIn(max = maxWidth)
                .then(if (fillHeight) Modifier.fillMaxSize() else Modifier.aspectRatio(1f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (state == QrState.Failed) {
                    "生成二维码失败——门禁数据可能超出二维码容量。"
                } else {
                    "生成中…"
                },
                fontSize = 13.sp,
                color = if (state == QrState.Failed) colors.danger else colors.textTertiary,
            )
        }
        return
    }

    Image(
        bitmap = bitmap,
        contentDescription = "门禁参数二维码",
        contentScale = ContentScale.Fit,
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = maxWidth)
            .then(if (fillHeight) Modifier.fillMaxSize() else Modifier.aspectRatio(1f))
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White)
            .padding(16.dp),
    )
}

/** 单帧解码。取 Y 平面当灰度图喂给 ZXing，认不出来返回 null。 */
private fun decode(image: ImageProxy): String? = runCatching {
    val plane = image.planes.firstOrNull() ?: return null
    val buffer = plane.buffer
    val data = ByteArray(buffer.remaining())
    buffer.get(data)

    val rowStride = plane.rowStride
    if (rowStride <= 0 || data.size < rowStride * image.height) return null

    val source = PlanarYUVLuminanceSource(
        data,
        rowStride,
        image.height,
        0,
        0,
        minOf(image.width, rowStride),
        image.height,
        false,
    )

    val reader = MultiFormatReader().apply {
        setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)))
    }
    reader.decode(BinaryBitmap(HybridBinarizer(source))).text
}.getOrNull()
