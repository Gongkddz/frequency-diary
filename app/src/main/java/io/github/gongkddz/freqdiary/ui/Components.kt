package io.github.gongkddz.freqdiary.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.gongkddz.freqdiary.core.Measurement
import java.util.Calendar
import java.util.Locale

// ---------------- 基础工具 ----------------

/** 从任意 Context 找到宿主 Activity（用于常亮/系统栏）。 */
fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** "12-16"（月-日）。 */
fun fmtMonthDay(ts: Long): String {
    val c = Calendar.getInstance()
    c.timeInMillis = ts
    return String.format(Locale.US, "%02d-%02d", c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
}

/** 测量质量标记的展示文案：没有标记时视作「无削波」。 */
fun qualityText(m: Measurement): String = m.qualityFlags.joinToString(" · ").ifBlank { "无削波" }

/** 今天中午 12:00 的时间戳（事件默认日期）。 */
fun todayNoon(): Long = Calendar.getInstance().apply {
    set(Calendar.HOUR_OF_DAY, 12)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

private val PillShape = RoundedCornerShape(50)

// ---------------- 卡片 ----------------

@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    color: Color = AppColors.card,
    border: BorderStroke? = BorderStroke(1.dp, AppColors.border.copy(alpha = 0.75f)),
    shadowElevation: Dp = 1.dp,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shapeModifier = if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier
    Surface(
        modifier = modifier.then(shapeModifier),
        shape = shape,
        color = color,
        border = border,
        shadowElevation = shadowElevation,
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

// ---------------- 按钮 ----------------

private val PrimaryGradient = Brush.horizontalGradient(listOf(Color(0xFF12A192), Color(0xFF0B7A6D)))

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingDot: Boolean = false,
    trailingArrow: Boolean = false,
    leadingIcon: ImageVector? = null,
    height: Dp = 56.dp,
) {
    Box(
        modifier = modifier
            .height(height)
            .alpha(if (enabled) 1f else 0.5f)
            .shadow(8.dp, PillShape, clip = false, ambientColor = Color(0x3314A090), spotColor = Color(0x4014A090))
            .clip(PillShape)
            .background(PrimaryGradient)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            when {
                leadingIcon != null -> {
                    Icon(leadingIcon, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(7.dp))
                }
                leadingDot -> {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(Color.White))
                    Spacer(Modifier.width(8.dp))
                }
            }
            Text(
                text = text,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.3.sp,
                maxLines = 1,
            )
        }
        if (trailingArrow) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 18.dp)
                    .size(19.dp),
            )
        }
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 56.dp,
    leadingIcon: ImageVector? = null,
    contentColor: Color = AppColors.ink,
) {
    Row(
        modifier = modifier
            .height(height)
            .alpha(if (enabled) 1f else 0.5f)
            .shadow(3.dp, PillShape, clip = false, ambientColor = Color(0x12000000), spotColor = Color(0x1A000000))
            .clip(PillShape)
            .background(AppColors.card)
            .border(1.dp, AppColors.border, PillShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (leadingIcon != null) {
            Icon(leadingIcon, contentDescription = null, tint = contentColor, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = contentColor, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun DangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 50.dp,
) {
    Box(
        modifier = modifier
            .height(height)
            .clip(PillShape)
            .background(AppColors.danger)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun CircleIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 22.dp,
    filled: Boolean = true,
    container: Color = AppColors.card,
    tint: Color = AppColors.ink,
    showBorder: Boolean = filled,
) {
    val base = modifier
        .size(size)
        .then(
            if (filled) {
                Modifier
                    .shadow(3.dp, CircleShape, clip = false, ambientColor = Color(0x14000000), spotColor = Color(0x1F000000))
                    .clip(CircleShape)
                    .background(container)
                    .then(if (showBorder) Modifier.border(1.dp, AppColors.border, CircleShape) else Modifier)
            } else {
                Modifier.clip(CircleShape)
            }
        )
        .clickable(onClick = onClick)
    Box(base, contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(iconSize))
    }
}

// ---------------- 徽章 / 图标底 ----------------

@Composable
fun PillBadge(
    text: String,
    bg: Color,
    fg: Color,
    modifier: Modifier = Modifier,
    dot: Boolean = false,
    icon: ImageVector? = null,
    fontSize: androidx.compose.ui.unit.TextUnit = 11.sp,
) {
    Row(
        modifier = modifier
            .clip(PillShape)
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot) {
            Box(Modifier.size(5.dp).clip(CircleShape).background(fg))
            Spacer(Modifier.width(4.dp))
        }
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(11.dp))
            Spacer(Modifier.width(3.dp))
        }
        Text(text, color = fg, fontSize = fontSize, fontWeight = FontWeight.SemiBold, maxLines = 1, letterSpacing = 0.2.sp)
    }
}

@Composable
fun SoftIconBox(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 34.dp,
    iconSize: Dp = 18.dp,
    tint: Color = AppColors.accentDark,
    bg: Color = AppColors.accentSoft,
    shape: Shape = CircleShape,
) {
    Box(
        modifier = modifier.size(size).clip(shape).background(bg),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(iconSize))
    }
}

// ---------------- 分段控件 ----------------

data class SegItem<T>(val value: T, val label: String, val dot: Boolean = false)

@Composable
fun <T> SegmentedControl(
    items: List<SegItem<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 46.dp,
    trackColor: Color = AppColors.segTrack,
) {
    Row(
        modifier = modifier
            .height(height)
            .clip(PillShape)
            .background(trackColor)
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            val isSel = item.value == selected
            val bg by animateColorAsState(if (isSel) AppColors.card else Color.Transparent, label = "segBg")
            val fg by animateColorAsState(if (isSel) AppColors.ink else AppColors.sub, label = "segFg")
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .then(if (isSel) Modifier.shadow(2.dp, PillShape, clip = false, ambientColor = Color(0x14000000), spotColor = Color(0x1F000000)) else Modifier)
                    .clip(PillShape)
                    .background(bg)
                    .clickable { onSelect(item.value) },
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.label,
                        color = fg,
                        fontSize = 14.sp,
                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                    )
                    if (item.dot) {
                        Spacer(Modifier.width(5.dp))
                        Box(Modifier.size(6.dp).clip(CircleShape).background(AppColors.accent))
                    }
                }
            }
        }
    }
}

// ---------------- 标题 / 分隔 ----------------

@Composable
fun SectionHeading(
    text: String,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = AppText.section)
        Spacer(Modifier.weight(1f))
        trailing()
    }
}

@Composable
fun ThinDivider(modifier: Modifier = Modifier, color: Color = AppColors.border) {
    Box(modifier.fillMaxWidth().height(1.dp).background(color))
}

// ---------------- 选择圆点 ----------------

@Composable
fun CheckCircle(
    checked: Boolean,
    color: Color,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
) {
    val bg by animateColorAsState(if (checked) color else Color.Transparent, label = "checkBg")
    val stroke by animateColorAsState(if (checked) color else Color(0xFFC3CAD2), label = "checkStroke")
    val base = modifier
        .size(44.dp)
        .then(if (onClick != null) Modifier.clip(CircleShape).clickable(onClick = onClick) else Modifier)
    Box(base, contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(bg)
                .border(1.7.dp, stroke, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.62f))
            }
        }
    }
}

// ---------------- 表单 ----------------

@Composable
fun FieldLabel(
    text: String,
    modifier: Modifier = Modifier,
    required: Boolean = false,
    error: String? = null,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = AppColors.sub, letterSpacing = 0.3.sp)
        if (required) Text(" *", fontSize = 12.5.sp, color = AppColors.accent, fontWeight = FontWeight.Bold)
        if (error != null) {
            Spacer(Modifier.width(8.dp))
            Text(error, fontSize = 12.sp, color = AppColors.danger, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 4,
    isError: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        placeholder = { Text(placeholder, color = AppColors.faint, fontSize = 14.sp) },
        singleLine = singleLine,
        minLines = minLines,
        maxLines = maxLines,
        isError = isError,
        shape = RoundedCornerShape(14.dp),
        textStyle = TextStyle(fontSize = 15.sp, color = AppColors.ink, lineHeight = 22.sp),
        keyboardOptions = keyboardOptions,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = AppColors.accent,
            unfocusedBorderColor = AppColors.border,
            errorBorderColor = AppColors.danger,
            focusedContainerColor = AppColors.surfaceAlt,
            unfocusedContainerColor = AppColors.surfaceAlt,
            errorContainerColor = AppColors.surfaceAlt,
            cursorColor = AppColors.accent,
            focusedTextColor = AppColors.ink,
            unfocusedTextColor = AppColors.ink,
            errorTextColor = AppColors.ink,
            focusedPlaceholderColor = AppColors.faint,
            unfocusedPlaceholderColor = AppColors.faint,
            errorPlaceholderColor = AppColors.faint,
        ),
    )
}

// ---------------- 底部操作栏 ----------------

@Composable
fun BottomActionBar(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(
                        AppColors.bg.copy(alpha = 0f),
                        AppColors.bg.copy(alpha = 0.92f),
                        AppColors.bg,
                    )
                )
            )
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 16.dp),
        content = content,
    )
}

// ---------------- 空状态插画（Canvas 自绘，无外部资源） ----------------

/** 首页空状态：耳机 + 一条琥珀色的小曲线。 */
@Composable
fun HeadphoneArt(modifier: Modifier = Modifier, diameter: Dp = 150.dp) {
    Canvas(modifier.size(diameter)) {
        val s = size.minDimension
        val c = Offset(size.width / 2f, size.height / 2f)

        // 柔和底圆
        drawCircle(color = AppColors.accentSoft.copy(alpha = 0.85f), radius = s * 0.48f, center = c)
        drawCircle(color = Color.White.copy(alpha = 0.6f), radius = s * 0.335f, center = c)

        // 中间的小曲线（琥珀）
        val wave = Path().apply {
            moveTo(c.x - s * 0.19f, c.y + s * 0.075f)
            cubicTo(c.x - s * 0.13f, c.y - s * 0.03f, c.x - s * 0.07f, c.y + s * 0.15f, c.x, c.y + s * 0.06f)
            cubicTo(c.x + s * 0.07f, c.y - s * 0.04f, c.x + s * 0.13f, c.y + s * 0.12f, c.x + s * 0.19f, c.y + s * 0.0f)
        }
        drawPath(wave, color = AppColors.amber, style = Stroke(width = s * 0.036f, cap = StrokeCap.Round))
        drawCircle(color = AppColors.amberSoft, radius = s * 0.05f, center = Offset(c.x - s * 0.19f, c.y + s * 0.075f))
        drawCircle(color = AppColors.amber, radius = s * 0.024f, center = Offset(c.x - s * 0.19f, c.y + s * 0.075f))

        // 头梁
        val bandRect = Rect(c.x - s * 0.30f, c.y - s * 0.34f, c.x + s * 0.30f, c.y + s * 0.26f)
        drawArc(
            color = AppColors.accentDark,
            startAngle = 195f,
            sweepAngle = 150f,
            useCenter = false,
            topLeft = bandRect.topLeft,
            size = bandRect.size,
            style = Stroke(width = s * 0.062f, cap = StrokeCap.Round),
        )

        // 左右耳罩
        drawRoundRect(
            color = AppColors.accentDark,
            topLeft = Offset(c.x - s * 0.365f, c.y - s * 0.075f),
            size = Size(s * 0.15f, s * 0.30f),
            cornerRadius = CornerRadius(s * 0.072f, s * 0.072f),
        )
        drawRoundRect(
            color = AppColors.accentDark,
            topLeft = Offset(c.x + s * 0.215f, c.y - s * 0.075f),
            size = Size(s * 0.15f, s * 0.30f),
            cornerRadius = CornerRadius(s * 0.072f, s * 0.072f),
        )
        // 耳罩内的浅色高光
        drawRoundRect(
            color = Color(0xFF2FA294),
            topLeft = Offset(c.x - s * 0.335f, c.y - s * 0.035f),
            size = Size(s * 0.055f, s * 0.20f),
            cornerRadius = CornerRadius(s * 0.028f, s * 0.028f),
        )
        drawRoundRect(
            color = Color(0xFF2FA294),
            topLeft = Offset(c.x + s * 0.258f, c.y - s * 0.035f),
            size = Size(s * 0.055f, s * 0.20f),
            cornerRadius = CornerRadius(s * 0.028f, s * 0.028f),
        )

        // 装饰小点
        drawCircle(color = AppColors.amber.copy(alpha = 0.55f), radius = s * 0.022f, center = Offset(c.x + s * 0.37f, c.y - s * 0.30f))
        drawCircle(color = AppColors.accent.copy(alpha = 0.45f), radius = s * 0.030f, center = Offset(c.x - s * 0.35f, c.y - s * 0.24f))
        drawCircle(color = AppColors.amber.copy(alpha = 0.35f), radius = s * 0.016f, center = Offset(c.x + s * 0.31f, c.y + s * 0.35f))
        drawCircle(color = AppColors.accent.copy(alpha = 0.30f), radius = s * 0.020f, center = Offset(c.x - s * 0.28f, c.y + s * 0.36f))
    }
}

/** 空图表插画：灰带 + 青绿曲线的小示意图。 */
@Composable
fun MiniCurveArt(modifier: Modifier = Modifier, diameter: Dp = 108.dp) {
    Canvas(modifier.size(diameter)) {
        val w = size.width
        val h = size.height
        drawCircle(color = AppColors.accentSoft.copy(alpha = 0.7f), radius = size.minDimension * 0.5f, center = Offset(w / 2f, h / 2f))
        drawCircle(color = Color.White.copy(alpha = 0.72f), radius = size.minDimension * 0.36f, center = Offset(w / 2f, h / 2f))

        // 细网格
        for (i in 0..2) {
            val y = h * (0.36f + i * 0.14f)
            drawLine(AppColors.border, Offset(w * 0.19f, y), Offset(w * 0.81f, y), strokeWidth = 1.dp.toPx())
        }

        val pts = listOf(
            0.17f to 0.57f, 0.28f to 0.47f, 0.40f to 0.42f, 0.52f to 0.51f,
            0.64f to 0.61f, 0.75f to 0.55f, 0.85f to 0.61f,
        )
        fun pt(i: Int): Offset = Offset(w * pts[i].first, h * pts[i].second)
        val path = Path().apply {
            moveTo(pt(0).x, pt(0).y)
            for (i in 0 until pts.size - 1) {
                val mid = Offset((pt(i).x + pt(i + 1).x) / 2f, (pt(i).y + pt(i + 1).y) / 2f)
                quadraticBezierTo(pt(i).x, pt(i).y, mid.x, mid.y)
            }
            lineTo(pt(pts.size - 1).x, pt(pts.size - 1).y)
        }
        // 灰带
        drawPath(path, color = Color(0xFFD6DBE1).copy(alpha = 0.62f), style = Stroke(width = h * 0.14f, cap = StrokeCap.Round))
        // 主曲线
        drawPath(path, color = AppColors.accentDark, style = Stroke(width = h * 0.045f, cap = StrokeCap.Round))
        // 读数点
        val dot = pt(4)
        drawCircle(Color.White, radius = h * 0.058f, center = dot)
        drawCircle(AppColors.accentDark, radius = h * 0.036f, center = dot)
        // 编码受限的淡琥珀区域
        drawLine(AppColors.amber.copy(alpha = 0.5f), Offset(w * 0.79f, h * 0.27f), Offset(w * 0.79f, h * 0.74f), strokeWidth = 1.2.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4f, 4f)))
    }
}

/** 通用的居中空状态块（图标插画 + 标题 + 说明 + 可选按钮）。 */
@Composable
fun EmptyStateBlock(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    art: @Composable () -> Unit = { MiniCurveArt() },
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        art()
        Spacer(Modifier.height(12.dp))
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = AppColors.ink, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            message,
            fontSize = 12.5.sp,
            lineHeight = 19.sp,
            color = AppColors.sub,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 18.dp),
        )
        if (action != null) {
            Spacer(Modifier.height(14.dp))
            action()
        }
    }
}

/** 小号「只读信息」行，用于记录子信息等场景。 */
@Composable
fun InfoPill(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    tint: Color = AppColors.sub,
    bg: Color = AppColors.surfaceAlt,
) {
    Row(
        modifier = modifier.clip(PillShape).background(bg).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(12.dp))
        Text(text, fontSize = 11.sp, color = tint, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
