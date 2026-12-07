package com.example.baiyunkeys.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 斜向的钥匙 + 斜杠，对齐 iOS SF Symbols 的 `key.slash`：
 * 钥匙头（圆环）在左上、柄朝右下带齿，一条细斜杠从右上压到左下表示「没有」。
 *
 * 之前画的竖直版斜杠太粗、柄又没齿，整体看不出是钥匙。这版把钥匙做清楚、
 * 斜杠收细，钥匙形状不会被盖住。只用 moveTo/lineTo —— PathBuilder 不支持
 * quadraticBezierTo 等 API。
 */
val KeySlashIcon: ImageVector = ImageVector.Builder(
    name = "KeySlash",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    // 钥匙头：八段直线近似圆环，圆心 (8.5, 8) 半径约 4
    path(
        stroke = SolidColor(Color.White),
        strokeLineWidth = 1.7f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ) {
        moveTo(8.5f, 4f)
        lineTo(11.3f, 5.3f)
        lineTo(12.5f, 8f)
        lineTo(11.3f, 10.7f)
        lineTo(8.5f, 12f)
        lineTo(5.7f, 10.7f)
        lineTo(4.5f, 8f)
        lineTo(5.7f, 5.3f)
        lineTo(8.5f, 4f)
    }
    // 钥匙柄：从圆环右下往右下延伸，末端带两个齿
    path(
        stroke = SolidColor(Color.White),
        strokeLineWidth = 1.7f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ) {
        moveTo(10.5f, 10.5f)
        lineTo(18.5f, 18.5f)
        moveTo(15.5f, 16.5f)
        lineTo(17.8f, 14.2f)
        moveTo(18.5f, 18.5f)
        lineTo(20.5f, 16.5f)
    }
    // 斜杠：从右上到左下，收细到 1.2 不盖住钥匙
    path(
        stroke = SolidColor(Color.White),
        strokeLineWidth = 1.2f,
        strokeLineCap = StrokeCap.Round,
    ) {
        moveTo(4f, 20f)
        lineTo(20f, 4f)
    }
}.build()
