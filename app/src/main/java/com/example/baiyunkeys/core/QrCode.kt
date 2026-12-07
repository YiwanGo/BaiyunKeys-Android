package com.example.baiyunkeys.core

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * 二维码生成。承载的是门禁的**文本格式**（[formatDoorText]），
 * 和 iOS、网页扫出来的是同一套内容，扫码导入走同一个解析器。
 *
 * 纠错等级用 M（约 15%），和 iOS `QRCode.swift` 一致。
 */
object QrCode {

    /**
     * @param size 边长（像素）。太小会扫不出来，建议 512 以上。
     * @return 失败返回 null —— 内容过长装不下时 ZXing 会抛异常。
     */
    fun bitmap(text: String, size: Int = 640): Bitmap? = runCatching {
        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            // 留一点白边，不然贴边的码某些相机识别不了
            EncodeHintType.MARGIN to 1,
        )
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)

        // 一次性 setPixels 比逐点 setPixel 快一个数量级
        val pixels = IntArray(size * size)
        for (y in 0 until size) {
            val offset = y * size
            for (x in 0 until size) {
                pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
            }
        }

        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, size, 0, 0, size, size)
        }
    }.getOrNull()
}
