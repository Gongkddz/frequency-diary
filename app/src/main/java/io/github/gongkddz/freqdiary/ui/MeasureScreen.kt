package io.github.gongkddz.freqdiary.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import io.github.gongkddz.freqdiary.audio.AudioRouteInfo
import io.github.gongkddz.freqdiary.core.Side
import java.util.Locale
import kotlin.math.roundToInt

/** 全屏测量流程：测量准备（路由/权限）→ 自动电平 + 5 次扫频进度 → 完成回到项目页。 */
@Composable
fun MeasureScreen(state: AppUiState, vm: AppViewModel) {
    val screen = state.screen as? Screen.Measure ?: return
    val project = state.projects.firstOrNull { it.id == screen.projectId }
    val side = screen.side
    val m = state.measure
    val route = m.route
    val context = LocalContext.current

    var permissionDenied by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result[Manifest.permission.RECORD_AUDIO] == true) {
            permissionDenied = false
            vm.beginMeasureRun()
        } else {
            permissionDenied = true
        }
    }

    fun requestStart() {
        if (m.running) return
        val audioGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (audioGranted) {
            permissionDenied = false
            vm.beginMeasureRun()
        } else {
            val perms = ArrayList<String>()
            perms.add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) perms.add(Manifest.permission.BLUETOOTH_CONNECT)
            permissionLauncher.launch(perms.toTypedArray())
        }
    }

    // 测量中保持屏幕常亮
    val view = LocalView.current
    val activity = remember(view) { view.context.findActivity() }
    DisposableEffect(m.running) {
        val window = activity?.window
        if (m.running) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    val showError = m.error != null && !m.running

    Box(Modifier.fillMaxSize().background(AppColors.bg)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 205.dp),
        ) {
            // ---------- 顶栏 ----------
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 16.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = if (m.running) "取消测量" else "返回项目",
                    onClick = { if (m.running) vm.cancelMeasure() else vm.leaveMeasure() },
                    filled = false,
                    size = 42.dp,
                    iconSize = 26.dp,
                )
                Spacer(Modifier.width(2.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "测量${side.label}",
                        fontSize = 23.sp,
                        lineHeight = 29.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppColors.ink,
                        letterSpacing = 0.2.sp,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        project?.name ?: "未命名耳机",
                        fontSize = 12.5.sp,
                        color = AppColors.sub,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (m.running) {
                    PillBadge("测量中", AppColors.accentSoft, AppColors.accentDark, dot = true)
                    Spacer(Modifier.width(4.dp))
                }
            }
            Spacer(Modifier.height(14.dp))

            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                RouteCard(routeChecked = m.routeChecked, route = route, side = side)
                Spacer(Modifier.height(12.dp))

                when {
                    showError -> ErrorCard(
                        message = m.error ?: "未知错误",
                        onRetry = { requestStart() },
                        onBack = { vm.leaveMeasure() },
                    )
                    m.running -> ProgressCard(m)
                    else -> TipsCard(routeChecked = m.routeChecked, isA2dp = route.isA2dp, side = side)
                }
            }
        }

        // ---------- 底部固定操作栏 ----------
        when {
            m.running -> {
                BottomActionBar(Modifier.align(Alignment.BottomCenter)) {
                    SecondaryButton(
                        text = "取消测量",
                        onClick = { vm.cancelMeasure() },
                        modifier = Modifier.fillMaxWidth(),
                        height = 52.dp,
                        contentColor = AppColors.danger,
                    )
                }
            }
            !showError -> {
                BottomActionBar(Modifier.align(Alignment.BottomCenter)) {
                    if (permissionDenied) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = AppColors.danger, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("需要麦克风权限才能开始测量，请允许后再试一次。", fontSize = 12.sp, color = AppColors.danger, fontWeight = FontWeight.Medium)
                        }
                    }
                    PrimaryButton(
                        text = when {
                            !m.routeChecked -> "正在检查音频路由…"
                            !route.isA2dp -> "仍然测量"
                            else -> "开始测量"
                        },
                        onClick = { requestStart() },
                        enabled = m.routeChecked,
                        modifier = Modifier.fillMaxWidth(),
                        leadingIcon = if (m.routeChecked) Icons.Rounded.PlayArrow else null,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "自动校准数字电平 + 5 次交替扫频（每次 8 秒），约 1 分钟；中途可随时取消",
                        fontSize = 11.sp,
                        color = AppColors.faint,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

// =====================================================================
// 测量准备卡
// =====================================================================

@Composable
private fun RouteCard(routeChecked: Boolean, route: AudioRouteInfo, side: Side) {
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("测量准备", style = AppText.section)
            Spacer(Modifier.weight(1f))
            when {
                !routeChecked -> PillBadge("检查中…", AppColors.surfaceAlt, AppColors.sub)
                route.isA2dp -> PillBadge("A2DP 已连接", AppColors.accentSoft, AppColors.accentDark, dot = true)
                else -> PillBadge("未检测到 A2DP", AppColors.amberSoft, AppColors.amberDeep, dot = true)
            }
        }
        Spacer(Modifier.height(6.dp))

        if (!routeChecked) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = AppColors.accent, strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text("正在检查输出与输入设备…", fontSize = 13.sp, color = AppColors.sub)
            }
        } else {
            RouteRow(
                icon = Icons.Rounded.Headphones,
                label = "播放声道",
                value = side.channelDesc,
                sub = when (side) {
                    Side.LEFT -> "只播放左声道，麦克风靠近左耳单元"
                    Side.RIGHT -> "只播放右声道，麦克风靠近右耳单元"
                    Side.BOTH -> "双声道同时播放，麦克风放在两耳中间"
                },
            )
            ThinDivider()
            RouteRow(
                icon = Icons.Rounded.BluetoothAudio,
                label = "输出",
                value = outputName(route),
                valueColor = if (route.isA2dp) AppColors.ink else AppColors.danger,
                sub = if (route.isA2dp) "蓝牙 A2DP 输出" else "未走蓝牙，不是耳机测量",
            )
            ThinDivider()
            RouteRow(
                icon = Icons.Rounded.Mic,
                label = "输入",
                value = inputName(route),
                sub = when {
                    route.isUsb -> "USB 麦克风"
                    route.isBuiltinMic -> "内置麦克风"
                    route.inputName.isBlank() -> "未识别，使用系统默认"
                    else -> "系统默认输入"
                },
            )
            ThinDivider()
            RouteRow(
                icon = Icons.Rounded.MusicNote,
                label = "音源",
                value = route.sourceUsed.ifBlank { "—" },
            )
            ThinDivider()
            RouteRow(
                icon = Icons.Rounded.GraphicEq,
                label = "采样率",
                value = formatSampleRate(route.sampleRate),
                sub = "标准档 20 Hz – 20 kHz",
            )
            ThinDivider()
            RouteRow(
                icon = Icons.Rounded.VolumeUp,
                label = "媒体音量",
                value = if (route.mediaVolumeMax > 0) "${route.mediaVolume} / ${route.mediaVolumeMax}" else "—",
                sub = "只调数字电平，不强行拉满系统音量",
            )

            if (!route.isA2dp) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(AppColors.amberSoft)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = AppColors.amberDeep,
                        modifier = Modifier.padding(top = 1.dp).size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("未检测到 A2DP 输出，将从手机扬声器播放，不是耳机测量", fontSize = 12.5.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, color = AppColors.amberDeep)
                        Spacer(Modifier.height(3.dp))
                        Text(
                            "结果只反映手机扬声器和麦克风的链路。请先连上蓝牙耳机；如果只是试用，仍可点击「仍然测量」继续。",
                            fontSize = 11.5.sp,
                            lineHeight = 17.sp,
                            color = AppColors.amberDeep,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RouteRow(
    icon: ImageVector,
    label: String,
    value: String,
    valueColor: Color = AppColors.ink,
    sub: String? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SoftIconBox(icon, size = 30.dp, iconSize = 15.dp, tint = AppColors.sub, bg = AppColors.surfaceAlt)
        Spacer(Modifier.width(10.dp))
        Text(
            label,
            fontSize = 13.sp,
            color = AppColors.sub,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.width(78.dp),
        )
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            Text(
                value,
                fontSize = 13.5.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
            )
            if (!sub.isNullOrBlank()) {
                Spacer(Modifier.height(1.dp))
                Text(sub, fontSize = 10.5.sp, lineHeight = 14.sp, color = AppColors.faint, maxLines = 1, textAlign = TextAlign.End)
            }
        }
    }
}

// =====================================================================
// 开始前提示
// =====================================================================

@Composable
private fun TipsCard(routeChecked: Boolean, isA2dp: Boolean, side: Side) {
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("开始前请确认", style = AppText.section)
            Spacer(Modifier.weight(1f))
            PillBadge("约 1 分钟", AppColors.surfaceAlt, AppColors.sub)
        }
        Spacer(Modifier.height(8.dp))
        TipRow(
            "播放与摆放",
            when (side) {
                Side.LEFT -> "只播放左声道：戴好左耳，把手机麦克风靠近左耳耳机单元"
                Side.RIGHT -> "只播放右声道：戴好右耳，把手机麦克风靠近右耳耳机单元"
                Side.BOTH -> "双声道同时播放：两耳都戴好，把手机麦克风放在两只耳机单元中间"
            },
        )
        TipRow("安静环境", "避免说话、走动和突然的噪声，手机麦克风不要被遮挡")
        TipRow("耳机音量", "如果耳机自带音量调节，先调到最大；手机端只调数字电平，不强行拉满系统音量")
        TipRow("手机放稳", "测量中不要移动手机和耳机，重新佩戴会引入额外的耦合差异")
        TipRow("自动流程", "先自动校准数字电平，再交替上/下扫 5 次（每次 8 秒）；中途可以随时取消")
        if (routeChecked && !isA2dp) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AppColors.amberSoft)
                    .padding(horizontal = 11.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = AppColors.amberDeep, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(7.dp))
                Text("当前没有检测到蓝牙耳机，继续测量得到的是手机扬声器的曲线。", fontSize = 11.5.sp, lineHeight = 17.sp, color = AppColors.amberDeep, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TipRow(title: String, desc: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        SoftIconBox(Icons.Rounded.Check, size = 20.dp, iconSize = 11.dp, tint = AppColors.accentDark, bg = AppColors.accentSoft)
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, color = AppColors.ink)
            Spacer(Modifier.height(1.dp))
            Text(desc, fontSize = 11.5.sp, lineHeight = 17.sp, color = AppColors.sub)
        }
    }
}

// =====================================================================
// 运行中进度卡
// =====================================================================

@Composable
private fun ProgressCard(m: MeasureUi) {
    val total = m.progressTotal.coerceAtLeast(1)
    val idx = m.progressIndex.coerceIn(0, total)

    val phaseTitle: String
    val phaseHint: String
    when (m.phase) {
        "prep" -> {
            phaseTitle = "准备中"
            phaseHint = "正在初始化音频与扫频信号…"
        }
        "level" -> {
            phaseTitle = "自动校准电平"
            phaseHint = "只调数字电平，让录音峰值接近 −6 dBFS 且不削波"
        }
        "sweep" -> {
            phaseTitle = "第 ${idx.coerceAtLeast(1)} / $total 次扫频"
            phaseHint = if (idx % 2 == 1) "本次为上行扫频" else "本次为下行扫频"
        }
        "done" -> {
            phaseTitle = "正在整理结果"
            phaseHint = "计算均值、95% 置信带与信噪比…"
        }
        else -> {
            phaseTitle = "测量中"
            phaseHint = "请保持安静"
        }
    }
    val fraction = when (m.phase) {
        "prep" -> 0.04f
        "level" -> 0.13f
        "sweep" -> (0.18f + 0.76f * (idx.toFloat() / total)).coerceIn(0.18f, 0.94f)
        "done" -> 1f
        else -> 0.05f
    }

    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(720), repeatMode = RepeatMode.Reverse),
        label = "pulseAlpha",
    )

    AppCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        contentPadding = PaddingValues(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(46.dp).clip(CircleShape).background(AppColors.accentSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = AppColors.accentDark, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(phaseTitle, fontSize = 19.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold, color = AppColors.ink, style = TextStyle(fontFeatureSettings = "tnum"))
                Spacer(Modifier.height(2.dp))
                Text(phaseHint, fontSize = 12.sp, lineHeight = 17.sp, color = AppColors.sub)
            }
            if (m.phase == "sweep" || m.phase == "level") {
                Text(
                    if (m.phase == "sweep") "$idx/$total" else "校准",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.accentDark,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(AppColors.accentSoft)
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        // 步骤条：自动电平 + N 次扫频
        val levelDone = m.phase == "sweep" || m.phase == "done"
        val levelCurrent = m.phase == "level"
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
            Box(
                Modifier
                    .weight(1.25f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (levelDone) AppColors.accentDark else if (levelCurrent) AppColors.accent else AppColors.segTrack)
            )
            for (i in 1..total) {
                val done = m.phase == "done" || (m.phase == "sweep" && i <= idx)
                val current = m.phase == "sweep" && i == idx.coerceAtLeast(1)
                Box(
                    Modifier
                        .weight(1f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (done) AppColors.accentDark else if (current) AppColors.accent else AppColors.segTrack)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            StepCaption("自动电平", current = levelCurrent, done = levelDone)
            Spacer(Modifier.width(12.dp))
            StepCaption("${total} 次交替扫频", current = m.phase == "sweep", done = m.phase == "done")
            Spacer(Modifier.weight(1f))
            Text(
                "${(fraction * 100).roundToInt()}%",
                fontSize = 11.sp,
                color = AppColors.faint,
                fontWeight = FontWeight.Medium,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
        }

        Spacer(Modifier.height(16.dp))

        // 当前状态消息
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(AppColors.accentSoft.copy(alpha = 0.55f))
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(AppColors.accentDark.copy(alpha = pulse)))
            Spacer(Modifier.width(10.dp))
            Text(
                m.message.ifBlank { phaseHint },
                fontSize = 13.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Medium,
                color = AppColors.inkSoft,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.Top) {
            Icon(Icons.Rounded.Info, contentDescription = null, tint = AppColors.faint, modifier = Modifier.padding(top = 1.dp).size(13.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                if (m.phase == "level") "自动电平只调数字电平，不会强行拉满系统音量；找到最大不失真的电平后再开始扫频。"
                else "测量中请保持安静，手机和耳机不要移动；中途可随时取消，取消不会保存数据。",
                fontSize = 11.5.sp,
                lineHeight = 17.sp,
                color = AppColors.sub,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StepCaption(text: String, current: Boolean, done: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(if (done) AppColors.accentDark else if (current) AppColors.accent else AppColors.borderStrong)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text,
            fontSize = 11.sp,
            fontWeight = if (current || done) FontWeight.SemiBold else FontWeight.Medium,
            color = if (current) AppColors.ink else if (done) AppColors.sub else AppColors.faint,
        )
    }
}

// =====================================================================
// 错误卡
// =====================================================================

@Composable
private fun ErrorCard(message: String, onRetry: () -> Unit, onBack: () -> Unit) {
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = AppColors.dangerSoft,
        border = BorderStroke(1.dp, AppColors.danger.copy(alpha = 0.16f)),
        shadowElevation = 0.dp,
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(AppColors.card), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = AppColors.danger, modifier = Modifier.size(21.dp))
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text("测量未完成", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = AppColors.ink)
                Spacer(Modifier.height(2.dp))
                Text("这次没有保存数据，可以重试或返回项目。", fontSize = 11.5.sp, color = AppColors.sub)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            message,
            fontSize = 13.sp,
            lineHeight = 20.sp,
            color = AppColors.inkSoft,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(AppColors.card.copy(alpha = 0.72f))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton("返回", onBack, Modifier.weight(1f), height = 48.dp)
            PrimaryButton("重试", onRetry, Modifier.weight(1f), height = 48.dp, leadingIcon = Icons.Rounded.Refresh)
        }
    }
}

// =====================================================================
// 展示辅助
// =====================================================================

private fun outputName(route: AudioRouteInfo): String = when {
    route.outputName.isNotBlank() -> route.outputName
    route.isA2dp -> "蓝牙耳机（A2DP）"
    else -> "手机扬声器"
}

private fun inputName(route: AudioRouteInfo): String = when {
    route.inputName.isNotBlank() -> route.inputName
    route.isUsb -> "USB 麦克风"
    route.isBuiltinMic -> "内置麦克风"
    else -> "默认麦克风"
}

private fun formatSampleRate(rate: Int): String = when {
    rate <= 0 -> "—"
    rate % 1000 == 0 -> "${rate / 1000} kHz"
    else -> String.format(Locale.US, "%.1f kHz", rate / 1000.0)
}
