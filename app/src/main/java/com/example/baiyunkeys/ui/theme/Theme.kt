package com.example.baiyunkeys.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Material 3 的 ColorScheme 装不下 iOS 那套语义色（brandSoft / surfaceAlt / textTertiary…），
 * 所以额外挂一份，和 MaterialTheme 并存：需要语义色时用 [BaiyunTheme.colors]，
 * 需要 M3 组件默认配色时照常用 MaterialTheme。
 */
@Immutable
data class BaiyunColors(
    val brand: Color,
    val brandSoft: Color,
    val info: Color,
    val infoSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val warn: Color,
    val background: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val separator: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
)

/** 对应 iOS Theme.swift 末尾那三个常量。 */
@Immutable
data class BaiyunDimens(
    val cardRadius: Dp = 26.dp,
    val fieldRadius: Dp = 16.dp,
    val pagePadding: Dp = 20.dp,
)

private val LightColors = BaiyunColors(
    brand = Palette.BrandLight,
    brandSoft = Palette.BrandSoftLight,
    info = Palette.InfoLight,
    infoSoft = Palette.InfoSoftLight,
    danger = Palette.DangerLight,
    dangerSoft = Palette.DangerSoftLight,
    warn = Palette.WarnLight,
    background = Palette.BackgroundLight,
    surface = Palette.SurfaceLight,
    surfaceAlt = Palette.SurfaceAltLight,
    separator = Palette.SeparatorLight,
    textPrimary = Palette.TextPrimaryLight,
    textSecondary = Palette.TextSecondaryLight,
    textTertiary = Palette.TextTertiaryLight,
)

private val DarkColors = BaiyunColors(
    brand = Palette.BrandDark,
    brandSoft = Palette.BrandSoftDark,
    info = Palette.InfoDark,
    infoSoft = Palette.InfoSoftDark,
    danger = Palette.DangerDark,
    dangerSoft = Palette.DangerSoftDark,
    warn = Palette.WarnDark,
    background = Palette.BackgroundDark,
    surface = Palette.SurfaceDark,
    surfaceAlt = Palette.SurfaceAltDark,
    separator = Palette.SeparatorDark,
    textPrimary = Palette.TextPrimaryDark,
    textSecondary = Palette.TextSecondaryDark,
    textTertiary = Palette.TextTertiaryDark,
)

private fun BaiyunColors.toMaterial(dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = brand,
        onPrimary = Color.White,
        primaryContainer = brandSoft,
        onPrimaryContainer = textPrimary,
        secondary = info,
        onSecondary = Color.White,
        secondaryContainer = infoSoft,
        onSecondaryContainer = textPrimary,
        error = danger,
        onError = Color.White,
        errorContainer = dangerSoft,
        onErrorContainer = textPrimary,
        background = background,
        onBackground = textPrimary,
        surface = surface,
        onSurface = textPrimary,
        surfaceVariant = surfaceAlt,
        onSurfaceVariant = textSecondary,
        outline = separator,
        outlineVariant = separator,
    )
}

private val LocalBaiyunColors = staticCompositionLocalOf { LightColors }
private val LocalBaiyunDimens = staticCompositionLocalOf { BaiyunDimens() }

object BaiyunTheme {
    val colors: BaiyunColors
        @Composable @ReadOnlyComposable get() = LocalBaiyunColors.current

    val dimens: BaiyunDimens
        @Composable @ReadOnlyComposable get() = LocalBaiyunDimens.current
}

/**
 * 不用 Material You 动态取色：门禁 App 的品牌绿是功能色（成功 / 就绪），
 * 被壁纸带跑会让状态含义变模糊，和 iOS / 网页也对不上。
 */
@Composable
fun BaiyunTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkColors else LightColors
    CompositionLocalProvider(
        LocalBaiyunColors provides colors,
        LocalBaiyunDimens provides BaiyunDimens(),
    ) {
        MaterialTheme(
            colorScheme = colors.toMaterial(darkTheme),
            content = content,
        )
    }
}
