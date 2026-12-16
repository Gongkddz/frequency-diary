package io.github.gongkddz.freqdiary.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * 「频响日记」浅色配色。
 * 背景 #F3F5F7、白卡片、墨色文字、青绿强调、琥珀参考色、细网格/分隔线。
 */
object AppColors {
    val bg = Color(0xFFF3F5F7)
    val card = Color(0xFFFFFFFF)
    val ink = Color(0xFF14181F)
    val inkSoft = Color(0xFF2C323C)
    val sub = Color(0xFF7B8390)
    val faint = Color(0xFF9AA2AD)
    val accent = Color(0xFF0E8A7C)
    val accentDark = Color(0xFF0B6F64)
    val accentSoft = Color(0xFFE2F2EF)
    val accentSoft2 = Color(0xFFD3ECE7)
    val amber = Color(0xFFC77A2A)
    val amberDeep = Color(0xFF9E5D1A)
    val amberSoft = Color(0xFFFAEEDF)
    val grid = Color(0xFFEDF0F3)
    val border = Color(0xFFE9ECF0)
    val borderStrong = Color(0xFFD9DEE4)
    val surfaceAlt = Color(0xFFF5F7F9)
    val segTrack = Color(0xFFE8EBEE)
    val danger = Color(0xFFC4473A)
    val dangerSoft = Color(0xFFFBEBE9)
    val infoSoft = Color(0xFFEEF5F3)
    val white = Color(0xFFFFFFFF)
}

/** 常用文字样式（颜色已给默认值，需要时用 copy(color = …) 覆盖）。 */
object AppText {
    val screenTitle = TextStyle(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, color = AppColors.ink, letterSpacing = 0.2.sp)
    val section = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, color = AppColors.ink, letterSpacing = 0.1.sp)
    val cardTitle = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, color = AppColors.ink)
    val body = TextStyle(fontSize = 13.5.sp, lineHeight = 21.sp, color = AppColors.inkSoft)
    val bodySub = TextStyle(fontSize = 13.sp, lineHeight = 20.sp, color = AppColors.sub)
    val small = TextStyle(fontSize = 12.sp, lineHeight = 17.sp, color = AppColors.sub)
    val tiny = TextStyle(fontSize = 11.sp, lineHeight = 15.sp, color = AppColors.faint)
    val number = TextStyle(fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = AppColors.ink, fontFeatureSettings = "tnum")
}

private val LightColors = lightColorScheme(
    primary = AppColors.accent,
    onPrimary = AppColors.white,
    primaryContainer = AppColors.accentSoft,
    onPrimaryContainer = AppColors.accentDark,
    secondary = AppColors.accentDark,
    onSecondary = AppColors.white,
    secondaryContainer = AppColors.accentSoft,
    onSecondaryContainer = AppColors.accentDark,
    tertiary = AppColors.amber,
    onTertiary = AppColors.white,
    tertiaryContainer = AppColors.amberSoft,
    onTertiaryContainer = AppColors.amberDeep,
    background = AppColors.bg,
    onBackground = AppColors.ink,
    surface = AppColors.card,
    onSurface = AppColors.ink,
    surfaceVariant = AppColors.surfaceAlt,
    onSurfaceVariant = AppColors.sub,
    outline = AppColors.borderStrong,
    outlineVariant = AppColors.border,
    error = AppColors.danger,
    onError = AppColors.white,
    errorContainer = AppColors.dangerSoft,
    onErrorContainer = AppColors.danger,
    scrim = Color(0xFF14181F),
)

private val AppTypography = Typography(
    bodyLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 19.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
)

@Composable
fun BtFrTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = LightColors, typography = AppTypography, content = content)
}
