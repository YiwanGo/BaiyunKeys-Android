package com.example.baiyunkeys.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 取景框 + 中间一条扫描线，对齐 iOS 的 `qrcode.viewfinder` 语义。
 *
 * Compose BOM 2024.12.01 的 material-icons-extended 里没有 `ScanLine`
 * （那是更新版本才加的），所以这里自己画一个。tint 交给 Icon 的 tint 参数，
 * 这里用白色占位即可 —— Icon 会用 tint 重新着色。
 */
val ScanLineIcon: ImageVector = ImageVector.Builder(
    name = "ScanLine",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    // 取景框：四个角的 L 形，不是完整方框 —— 和 iOS viewfinder 一致。
    // 只用 moveTo/lineTo（PathBuilder 不支持 quadraticBezierTo），
    // 直角在小尺寸下和圆角几乎看不出差别。
    path(
        stroke = SolidColor(Color.White),
        strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ) {
        // 左上
        moveTo(4f, 9f)
        lineTo(4f, 4f)
        lineTo(9f, 4f)
        // 右上
        moveTo(15f, 4f)
        lineTo(20f, 4f)
        lineTo(20f, 9f)
        // 右下
        moveTo(20f, 15f)
        lineTo(20f, 20f)
        lineTo(15f, 20f)
        // 左下
        moveTo(9f, 20f)
        lineTo(4f, 20f)
        lineTo(4f, 15f)
    }
    // 中间的扫描线
    path(
        stroke = SolidColor(Color.White),
        strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round,
    ) {
        moveTo(6f, 12f)
        lineTo(18f, 12f)
    }
}.build()
