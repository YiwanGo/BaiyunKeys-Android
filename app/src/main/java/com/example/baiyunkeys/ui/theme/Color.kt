package com.example.baiyunkeys.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * 逐值移植自 iOS `Design/Theme.swift`：扁平化配色，纯色表面 + 细分割线，
 * 不用玻璃拟态和阴影堆叠。浅色 / 深色两套一一对应，改这里就等于改 iOS 那份。
 */
internal object Palette {
    val BrandLight = Color(0xFF0FB981)
    val BrandDark = Color(0xFF2DD4A0)
    val BrandSoftLight = Color(0xFFE7F8F1)
    val BrandSoftDark = Color(0xFF0F2E26)

    val InfoLight = Color(0xFF2F6BFF)
    val InfoDark = Color(0xFF5B8CFF)
    val InfoSoftLight = Color(0xFFEAF0FF)
    val InfoSoftDark = Color(0xFF131E3A)

    val DangerLight = Color(0xFFE5484D)
    val DangerDark = Color(0xFFFF6369)
    val DangerSoftLight = Color(0xFFFDECEC)
    val DangerSoftDark = Color(0xFF33191B)

    val WarnLight = Color(0xFFC77D14)
    val WarnDark = Color(0xFFF5B14C)

    val BackgroundLight = Color(0xFFF2F4F7)
    val BackgroundDark = Color(0xFF0A0C10)
    val SurfaceLight = Color(0xFFFFFFFF)
    val SurfaceDark = Color(0xFF151A21)
    val SurfaceAltLight = Color(0xFFF5F7FA)
    val SurfaceAltDark = Color(0xFF1D232C)
    val SeparatorLight = Color(0xFFE7EBF0)
    val SeparatorDark = Color(0xFF252C36)

    val TextPrimaryLight = Color(0xFF0F1419)
    val TextPrimaryDark = Color(0xFFF3F6F9)
    val TextSecondaryLight = Color(0xFF69747F)
    val TextSecondaryDark = Color(0xFF99A4B0)
    val TextTertiaryLight = Color(0xFF9AA3AD)
    val TextTertiaryDark = Color(0xFF6C7783)
}
