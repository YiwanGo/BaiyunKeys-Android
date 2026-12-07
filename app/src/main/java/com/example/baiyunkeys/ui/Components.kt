package com.example.baiyunkeys.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.LocalContext
import com.example.baiyunkeys.core.Haptics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.baiyunkeys.ui.theme.BaiyunTheme

/**
 * 这一组逐项移植 iOS Design/Components.swift：内边距、间距、字号、圆角、
 * 透明度都照抄那边的数值。改这里之前先去看那个文件，两边要能对上。
 */

/** 基础卡片：纯色表面 + 细边框，不堆阴影。内边距 20、内部间距 16。 */
@Composable
fun Card(
    modifier: Modifier = Modifier,
    padding: Int = 20,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = BaiyunTheme.colors
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(BaiyunTheme.dimens.cardRadius),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.separator),
    ) {
        Column(
            modifier = Modifier.padding(padding.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content,
        )
    }
}

/**
 * 卡片标题。左边一枚 36dp 的圆角图标砖（底色是强调色 12% 透明度），
 * 右边标题 18sp 粗体 + 副标题 13sp。这枚图标砖是 iOS 那边的视觉锚点。
 */
@Composable
fun CardHeader(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    tint: Color? = null,
    iconRotation: Float = 0f,
    modifier: Modifier = Modifier,
) {
    val colors = BaiyunTheme.colors
    val accent = tint ?: colors.brand

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(accent.copy(alpha = 0.12f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp).rotate(iconRotation),
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary,
            )
            if (subtitle != null) {
                Text(subtitle, fontSize = 13.sp, lineHeight = 18.sp, color = colors.textSecondary)
            }
        }
    }
}

// ---- 表单 ----

/**
 * 扁平输入框：标题 14sp 粗 + 可选灰色提示词，下面一条高 50 的填充框。
 * 用 BasicTextField 而不是 M3 的 OutlinedTextField —— 后者自带浮动 label
 * 和边框，和 iOS 那套对不上。
 */
@Composable
fun FlatField(
    title: String,
    value: String,
    onValueChange: (String) -> Unit,
    hint: String? = null,
    placeholder: String = "",
    monospaced: Boolean = false,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    fieldFocusRequester: androidx.compose.ui.focus.FocusRequester? = null,
) {
    val colors = BaiyunTheme.colors

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
            )
            if (hint != null) {
                Text(hint, fontSize = 12.sp, color = colors.textTertiary)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .background(colors.surfaceAlt, RoundedCornerShape(BaiyunTheme.dimens.fieldRadius))
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty() && placeholder.isNotEmpty()) {
                Text(
                    text = placeholder,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = if (monospaced) FontFamily.Monospace else FontFamily.Default,
                    color = colors.textTertiary,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = true,
                cursorBrush = SolidColor(colors.brand),
                keyboardOptions = keyboardOptions,
                textStyle = TextStyle(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = if (monospaced) FontFamily.Monospace else FontFamily.Default,
                    color = colors.textPrimary,
                ),
                modifier = Modifier.fillMaxWidth().then(
                    if (fieldFocusRequester != null) Modifier.focusRequester(fieldFocusRequester) else Modifier
                ),
            )
        }
    }
}

/** 多行输入框，给导入那一页粘贴用。iOS 那边是 TextEditor + surfaceAlt 底。 */
@Composable
fun FlatTextArea(
    value: String,
    onValueChange: (String) -> Unit,
    minHeight: Int = 200,
    modifier: Modifier = Modifier,
    fillHeight: Boolean = false,
) {
    val colors = BaiyunTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            // 撑满模式：高度完全交给外层传进来的 weight(1f) 决定，Box 自己不能
            // 再加 fillMaxSize / heightIn —— 那会要求超过 weight 分配的高度，
            // 把下面的按钮挤出屏幕。只有非撑满模式才用 minHeight 兜底。
            .then(if (fillHeight) Modifier else Modifier.heightIn(min = minHeight.dp))
            .background(colors.surfaceAlt, RoundedCornerShape(14.dp))
            .padding(12.dp),
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            cursorBrush = SolidColor(colors.brand),
            textStyle = TextStyle(
                fontSize = 13.sp,
                lineHeight = 19.sp,
                fontFamily = FontFamily.Monospace,
                color = colors.textPrimary,
            ),
            // 两种情况都填满父 Box：Box 用 heightIn(min=200) 或 weight 定高，
            // 文本框填满它，整块区域可点可输入（对齐 iOS TextEditor）。
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * 标题 + 副标题 + 右侧开关的一行，整行可点。
 * 禁用时整行降到 40% 不透明度，同 iOS。
 */
@Composable
fun FlatToggle(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    val colors = BaiyunTheme.colors
    val context = LocalContext.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.4f)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                Haptics.tap(context)
                onChange(!checked)
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
            )
            if (subtitle != null) {
                Text(subtitle, fontSize = 12.sp, lineHeight = 17.sp, color = colors.textSecondary)
            }
        }
        FlatSwitch(checked = checked, enabled = enabled, onChange = onChange)
    }
}

/**
 * 自绘开关，尺寸照 iOS 的 HapticGatedSwitch：轨道 51x31、滑块内缩 2。
 * 不用 M3 的 Switch 是因为它的尺寸和配色都带 Material 的味道，和这套扁平卡片不搭。
 */
@Composable
fun FlatSwitch(
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    val colors = BaiyunTheme.colors
    val context = LocalContext.current
    val offset by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        label = "switch",
    )

    Box(
        modifier = Modifier
            .size(width = 51.dp, height = 31.dp)
            .background(
                color = if (checked) colors.brand else colors.separator,
                shape = CircleShape,
            )
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                Haptics.tap(context)
                onChange(!checked)
            }
            .padding(2.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .padding(start = (20 * offset).dp)
                .size(27.dp)
                .background(Color.White, CircleShape),
        )
    }
}

/** 标题 + 副标题 + 右侧「减 值 加」。值用品牌色粗体，和 iOS 一致。 */
@Composable
fun StepperRow(
    title: String,
    value: Int,
    range: IntRange,
    onChange: (Int) -> Unit,
    subtitle: String? = null,
    unit: String = "",
) {
    val colors = BaiyunTheme.colors

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
            )
            if (subtitle != null) {
                Text(subtitle, fontSize = 12.sp, lineHeight = 17.sp, color = colors.textSecondary)
            }
        }

        Text(
            text = value.toString() + unit,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = colors.brand,
        )

        Row(
            modifier = Modifier
                .background(colors.surfaceAlt, CircleShape)
                .height(34.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StepperButton(Icons.Filled.Remove, "减少", value > range.first) {
                onChange(value - 1)
            }
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(18.dp)
                    .background(colors.separator)
            )
            StepperButton(Icons.Filled.Add, "增加", value < range.last) {
                onChange(value + 1)
            }
        }
    }
}

@Composable
private fun StepperButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = BaiyunTheme.colors
    Box(
        modifier = Modifier
            .size(width = 40.dp, height = 34.dp)
            .noRippleClickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (enabled) colors.textPrimary else colors.textTertiary,
            modifier = Modifier.size(16.dp),
        )
    }
}

/**
 * 标题 + 副标题 + 右侧胶囊按钮（显示当前项 + 上下箭头），点开是下拉菜单。
 * iOS 的 PrefMenuRow。
 */
@Composable
fun <T> PrefMenuRow(
    title: String,
    current: T,
    options: List<T>,
    label: (T) -> String,
    onPick: (T) -> Unit,
    subtitle: String? = null,
) {
    val colors = BaiyunTheme.colors
    var open by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
            )
            if (subtitle != null) {
                Text(subtitle, fontSize = 12.sp, lineHeight = 17.sp, color = colors.textSecondary)
            }
        }

        Box {
            Row(
                modifier = Modifier
                    .background(colors.surfaceAlt, CircleShape)
                    .height(34.dp)
                    .noRippleClickable { open = true }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = label(current),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                )
                Icon(
                    imageVector = Icons.Filled.UnfoldMore,
                    contentDescription = null,
                    tint = colors.textPrimary,
                    modifier = Modifier.size(13.dp),
                )
            }

            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                for (option in options) {
                    DropdownMenuItem(
                        text = { Text(label(option)) },
                        onClick = {
                            open = false
                            onPick(option)
                        },
                    )
                }
            }
        }
    }
}

// ---- 按钮 ----

/** 主要操作：满宽、高 52、圆角 16。禁用时降到 35% 不透明度。 */
@Composable
fun FilledButton(
    title: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    tint: Color? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val colors = BaiyunTheme.colors
    val context = LocalContext.current
    val accent = tint ?: colors.brand

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = accent.copy(alpha = if (enabled) 1f else 0.35f),
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null, // iOS 的 .buttonStyle(.plain)，点击不改背景
            ) {
                Haptics.tap(context)
                onClick()
            },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
        }
    }
}

/** 次要操作：胶囊形、高 38、底色是前景色 10% 透明度。 */
@Composable
fun QuietButton(
    title: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    tint: Color? = null,
    enabled: Boolean = true,
) {
    val colors = BaiyunTheme.colors
    val context = LocalContext.current
    val accent = (tint ?: colors.textSecondary).let { if (enabled) it else colors.textTertiary }

    Surface(
        shape = CircleShape,
        color = accent.copy(alpha = if (enabled) 0.10f else 0.06f),
        modifier = Modifier
            .height(38.dp)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                Haptics.tap(context)
                onClick()
            },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(15.dp),
                )
            }
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = accent,
            )
        }
    }
}

// ---- 其它 ----

/** 小标签，胶囊形。iOS 的 Badge：11sp 粗体 + 0.5 字距。 */
@Composable
fun Badge(text: String, tint: Color? = null) {
    val accent = tint ?: BaiyunTheme.colors.brand
    Surface(shape = CircleShape, color = accent.copy(alpha = 0.12f)) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
            color = accent,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

/**
 * 上标签下值的一格，值用等宽字体。iOS 的 KeyValueRow ——
 * 注意是竖排的：标签在上、值在下，所以两个并排也放得下。
 */
@Composable
fun KeyValueRow(
    label: String,
    value: String,
    monospaced: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val colors = BaiyunTheme.colors
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = colors.textSecondary,
        )
        Text(
            text = value,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = if (monospaced) FontFamily.Monospace else FontFamily.Default,
            color = colors.textPrimary,
            maxLines = 1,
        )
    }
}

/** 空列表时的占位：淡图标 + 标题 + 居中说明。iOS 的 EmptyStateView。 */
@Composable
fun EmptyStateView(icon: ImageVector, title: String, message: String) {
    val colors = BaiyunTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.textTertiary,
            modifier = Modifier.size(34.dp),
        )
        Text(
            text = title,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.textPrimary,
        )
        Text(
            text = message,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

/** 校验提示行：对了是品牌色勾，没对是灰色圈。iOS 的 validationHint。 */
@Composable
fun ValidationHint(ok: Boolean, text: String) {
    val colors = BaiyunTheme.colors
    val tint = if (ok) colors.brand else colors.textTertiary
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = if (ok) Icons.Filled.CheckCircle else Icons.Filled.Info,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(14.dp),
        )
        Text(text, fontSize = 12.sp, lineHeight = 17.sp, color = tint)
    }
}

/** 说明性正文。iOS 那边这类文字统一 13sp textSecondary。 */
@Composable
fun NoteText(text: String, size: Int = 13, color: Color? = null) {
    Text(
        text = text,
        fontSize = size.sp,
        lineHeight = (size + 6).sp,
        color = color ?: BaiyunTheme.colors.textSecondary,
    )
}

/** 带圆点的一条说明。iOS 的 bullet。 */
@Composable
fun BulletText(text: String) {
    val colors = BaiyunTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(5.dp)
                .background(colors.textTertiary, CircleShape)
        )
        Text(text, fontSize = 12.sp, lineHeight = 18.sp, color = colors.textSecondary)
    }
}

/** 左标签右值的一行，关于卡用。iOS 的 aboutRow。 */
@Composable
fun AboutRow(label: String, value: String) {
    val colors = BaiyunTheme.colors
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 13.sp, color = colors.textSecondary)
        Spacer(Modifier.weight(1f))
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = colors.textPrimary,
        )
    }
}

/**
 * 无涟漪点击：iOS 全用 `.buttonStyle(.plain)`，点击不会泛灰；
 * Material 的 clickable 默认带 ripple，这里统一去掉以对齐。
 */
fun Modifier.noRippleClickable(enabled: Boolean = true, onClick: () -> Unit): Modifier = this.clickable(
    enabled = enabled,
    interactionSource = MutableInteractionSource(),
    indication = null,
    onClick = onClick,
)

/** 细分割线，用在偏好卡里分组。iOS 那边是 Divider 叠 separator 色。 */
@Composable
fun ThinDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(BaiyunTheme.colors.separator)
    )
}

@Composable
fun Gap(height: Int) {
    Spacer(Modifier.height(height.dp))
}
