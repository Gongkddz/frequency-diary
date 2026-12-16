package io.github.gongkddz.freqdiary.ui

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material.icons.rounded.ShowChart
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.github.gongkddz.freqdiary.core.Measurement
import io.github.gongkddz.freqdiary.core.Side
import io.github.gongkddz.freqdiary.core.ViewSide
import io.github.gongkddz.freqdiary.core.fmt1
import io.github.gongkddz.freqdiary.core.fmtDateTime
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 耳机项目页：侧别切换、频响图（曲线/差值）、范围档位、统计、测量记录、误差说明、底部测量按钮。
 * 布局对齐 notes/mockup-main.png。
 */
@Composable
fun ProjectScreen(state: AppUiState, vm: AppViewModel) {
    val project = state.projects.firstOrNull { it.id == state.selectedProjectId } ?: return
    val side = state.viewSide
    val chart = state.chart

    val all = remember(state.measurements, project.id) {
        state.measurements.filter { it.projectId == project.id }.sortedByDescending { it.createdAt }
    }
    // 侧别 = 实际播放声道：左耳只含 LEFT、右耳只含 RIGHT、整体只含双声道直测 BOTH
    val sideList = remember(all, side) {
        when (side) {
            ViewSide.LEFT -> all.filter { it.side == Side.LEFT }
            ViewSide.RIGHT -> all.filter { it.side == Side.RIGHT }
            ViewSide.OVERALL -> all.filter { it.side == Side.BOTH }
        }
    }
    val leftCount = remember(all) { all.count { it.side == Side.LEFT } }
    val rightCount = remember(all) { all.count { it.side == Side.RIGHT } }
    val bothCount = remember(all) { all.count { it.side == Side.BOTH } }
    val leftLatest = remember(all) { all.filter { it.side == Side.LEFT }.maxByOrNull { it.createdAt } }
    val rightLatest = remember(all) { all.filter { it.side == Side.RIGHT }.maxByOrNull { it.createdAt } }
    val bothLatest = remember(all) { all.filter { it.side == Side.BOTH }.maxByOrNull { it.createdAt } }
    val hasAnyLr = leftCount > 0 || rightCount > 0
    val hasAnyData = leftCount > 0 || rightCount > 0 || bothCount > 0
    val newestSelectedId = remember(all, state.selectedIds) {
        all.filter { it.id in state.selectedIds }.maxByOrNull { it.createdAt }?.id
    }

    val latest = when (side) {
        ViewSide.LEFT -> leftLatest
        ViewSide.RIGHT -> rightLatest
        ViewSide.OVERALL -> bothLatest
    }

    val subtitle = when (side) {
        ViewSide.OVERALL -> when {
            bothLatest != null -> "整体 · ${fmtDateTime(bothLatest.createdAt)} · ${bothLatest.sweepCount} 次扫频"
            hasAnyLr -> "整体 · 未直测 · 由左右耳功率平均合成"
            else -> "整体 · 还没有测量数据"
        }
        ViewSide.LEFT, ViewSide.RIGHT -> {
            val l = if (side == ViewSide.LEFT) leftLatest else rightLatest
            if (l == null) "${side.label} · 还没有测量数据" else "${side.label} · ${fmtDateTime(l.createdAt)} · ${l.sweepCount} 次扫频"
        }
    }

    fun isReference(m: Measurement): Boolean {
        val key = when (side) {
            ViewSide.LEFT -> "LEFT"
            ViewSide.RIGHT -> "RIGHT"
            ViewSide.OVERALL -> "BOTH"
        }
        return project.references[key] == m.id
    }

    // ---------- 弹层状态 ----------
    var showMenu by remember { mutableStateOf(false) }
    var showEdit by remember { mutableStateOf(false) }
    var showEvents by remember { mutableStateOf(false) }
    var showDeleteProject by remember { mutableStateOf(false) }
    var actionMeasurement by remember { mutableStateOf<Measurement?>(null) }
    var notesMeasurement by remember { mutableStateOf<Measurement?>(null) }
    var deleteMeasurement by remember { mutableStateOf<Measurement?>(null) }

    // ---------- 图表参数 ----------
    val has40k = chart.coverageMaxFreq > 20000.5
    var range40k by remember(project.id, side) { mutableStateOf(false) }
    val use40k = has40k && range40k
    val xMax = if (use40k) 40000.0 else 20000.0
    val shadeFrom = if (!use40k && xMax > 10000.0) 10000.0 else null
    val shadeLabel = if (shadeFrom != null) "编码受限" else null

    val diffAvailable = chart.hasData && chart.diffDb != null && chart.diffFreq != null && chart.diffDb.size == chart.diffFreq.size
    val isDiff = state.chartMode == ChartMode.DIFF && diffAvailable
    val spec = remember(chart, isDiff) { buildChartSpec(chart, isDiff) }
    val stats = chart.stats

    // ---------- 导出（SAF） ----------
    val context = LocalContext.current
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            val s = vm.state.value
            val ok = runCatching {
                val text = vm.exportCsv(project.id, s.viewSide) ?: error("没有可导出的数据")
                val out = context.contentResolver.openOutputStream(uri) ?: error("无法写入文件")
                out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
            }.isSuccess
            vm.showBanner(if (ok) "已导出 CSV 文件" else "导出 CSV 失败，请重试")
        }
    }
    val pngLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        if (uri != null) {
            val s = vm.state.value
            val ok = runCatching {
                val bitmap = vm.exportPng(project.id, s.viewSide) ?: error("当前没有可导出的曲线")
                val out = context.contentResolver.openOutputStream(uri) ?: error("无法写入文件")
                out.use { bmp -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, bmp) }
            }.isSuccess
            vm.showBanner(if (ok) "已导出 PNG 图片" else "导出 PNG 失败，当前侧别可能还没有曲线")
        }
    }
    val stamp = remember(project.id) { SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) }
    fun exportName(ext: String): String = "${safeFileName(project.name)}-${side.label}-$stamp.$ext"

    Box(Modifier.fillMaxSize().background(AppColors.bg)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 132.dp),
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
                    contentDescription = "返回首页",
                    onClick = { vm.goHome() },
                    filled = false,
                    size = 42.dp,
                    iconSize = 26.dp,
                )
                Spacer(Modifier.width(2.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        project.name,
                        fontSize = 23.sp,
                        lineHeight = 29.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppColors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        letterSpacing = 0.2.sp,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        subtitle,
                        fontSize = 12.5.sp,
                        color = AppColors.sub,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box {
                    CircleIconButton(
                        icon = Icons.Rounded.MoreHoriz,
                        contentDescription = "更多操作",
                        onClick = { showMenu = true },
                        size = 40.dp,
                        iconSize = 21.dp,
                    )
                    if (showMenu) {
                        val popupY = with(LocalDensity.current) { 48.dp.roundToPx() }
                        Popup(
                            alignment = Alignment.TopEnd,
                            offset = IntOffset(0, popupY),
                            onDismissRequest = { showMenu = false },
                            properties = PopupProperties(focusable = true),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = AppColors.card,
                                shadowElevation = 14.dp,
                                border = BorderStroke(1.dp, AppColors.border),
                                modifier = Modifier.width(202.dp),
                            ) {
                                Column(Modifier.padding(vertical = 6.dp)) {
                                    MenuRow(Icons.Rounded.Edit, "编辑耳机") {
                                        showMenu = false
                                        showEdit = true
                                    }
                                    MenuRow(Icons.Rounded.Event, "事件记录") {
                                        showMenu = false
                                        showEvents = true
                                    }
                                    ThinDivider(Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                                    MenuRow(Icons.Rounded.Download, "导出 CSV") {
                                        showMenu = false
                                        csvLauncher.launch(exportName("csv"))
                                    }
                                    MenuRow(Icons.Rounded.ShowChart, "导出 PNG") {
                                        showMenu = false
                                        pngLauncher.launch(exportName("png"))
                                    }
                                    ThinDivider(Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                                    MenuRow(
                                        icon = Icons.Rounded.Delete,
                                        label = "删除耳机",
                                        tint = AppColors.danger,
                                        iconTint = AppColors.danger,
                                        iconBg = AppColors.dangerSoft,
                                    ) {
                                        showMenu = false
                                        showDeleteProject = true
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))

            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                // ---------- 侧别分段 ----------
                SegmentedControl(
                    items = listOf(
                        SegItem(ViewSide.LEFT, "左耳", dot = leftCount > 0 && side != ViewSide.LEFT),
                        SegItem(ViewSide.RIGHT, "右耳", dot = rightCount > 0 && side != ViewSide.RIGHT),
                        SegItem(ViewSide.OVERALL, "整体", dot = (bothCount > 0 || (leftCount > 0 && rightCount > 0)) && side != ViewSide.OVERALL),
                    ),
                    selected = side,
                    onSelect = { if (it != side) vm.setViewSide(it) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(14.dp))

                // ---------- 图表卡 ----------
                AppCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(26.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (isDiff) "差值曲线" else "频响曲线", style = AppText.section)
                        Spacer(Modifier.weight(1f))
                        PillBadge(
                            text = if (isDiff) "差值 · 当前 − 参考" else "未校准 · 相对曲线",
                            bg = AppColors.amberSoft,
                            fg = AppColors.amberDeep,
                            dot = true,
                        )
                    }

                    if (diffAvailable) {
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SegmentedControl(
                                items = listOf(
                                    SegItem(ChartMode.CURVE, "曲线"),
                                    SegItem(ChartMode.DIFF, "差值"),
                                ),
                                selected = if (isDiff) ChartMode.DIFF else ChartMode.CURVE,
                                onSelect = { mode -> if (mode != state.chartMode) vm.setChartMode(mode) },
                                modifier = Modifier.width(128.dp),
                                height = 34.dp,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                "对照 ${chart.referenceLabel ?: "参考"}",
                                fontSize = 11.5.sp,
                                color = AppColors.sub,
                                maxLines = 1,
                            )
                        }
                    }

                    if (!chart.hasData || spec == null) {
                        ChartEmptyState(
                            side = side,
                            onMeasure = { vm.startMeasure(it) },
                        )
                    } else {
                        Spacer(Modifier.height(4.dp))
                        ResponseChart(
                            spec = spec,
                            modifier = Modifier.fillMaxWidth(),
                            xMin = 20.0,
                            xMax = xMax,
                            shadeFrom = if (isDiff) null else shadeFrom,
                            shadeLabel = if (isDiff) null else shadeLabel,
                            heightDp = 300.dp,
                        )
                        if (chart.note.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(chart.note, fontSize = 11.5.sp, lineHeight = 17.sp, color = AppColors.amberDeep)
                        }
                        Spacer(Modifier.height(10.dp))
                        RangeSwitch(
                            use40k = use40k,
                            has40k = has40k,
                            onSelect = { range40k = it },
                            onUnavailable = {
                                vm.showBanner("20–40 kHz 需要输入与输出都支持 96 kHz 的硬件；内置麦最高 48 kHz、蓝牙不支持")
                            },
                        )
                    }
                }

                // ---------- 三项统计 ----------
                if (chart.hasData) {
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatCard(
                            label = "重复性",
                            value = stats.repeatabilityDb?.let { "±${it.fmt1()}" } ?: "—",
                            unit = if (stats.repeatabilityDb != null) "dB" else null,
                            caption = "95% 置信带",
                            valueColor = AppColors.ink,
                            modifier = Modifier.weight(1f),
                        )
                        StatCard(
                            label = "信噪比",
                            value = stats.snrMinDb?.let { "${it.roundToInt()}" } ?: "—",
                            unit = if (stats.snrMinDb != null) "dB" else null,
                            caption = "最低信噪比",
                            valueColor = AppColors.ink,
                            modifier = Modifier.weight(1f),
                        )
                        StatCard(
                            label = "系统误差",
                            value = "未量化",
                            unit = null,
                            caption = "麦克风未校准",
                            valueColor = AppColors.amber,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // ---------- 测量记录 ----------
                Spacer(Modifier.height(22.dp))
                SectionHeading(
                    text = "测量记录",
                    trailing = {
                        Text(
                            when {
                                side == ViewSide.OVERALL && bothCount == 0 && hasAnyLr -> "由左右耳合成 · 未直测"
                                else -> "已选 ${state.selectedIds.size} 次 · ${side.label}"
                            },
                            fontSize = 12.5.sp,
                            color = AppColors.accentDark,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                    },
                )
                if (side == ViewSide.OVERALL) {
                    Spacer(Modifier.height(5.dp))
                    Text(
                        if (bothCount > 0) {
                            "整体是双声道同时播放的直测结果，可以像左耳 / 右耳一样勾选、设参考；勾选会用于整体曲线与差值。"
                        } else {
                            "还没有直测整体：整体曲线由左耳、右耳各自当前的选择做功率平均合成（未直测整体）。"
                        },
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        color = AppColors.sub,
                    )
                }
                Spacer(Modifier.height(10.dp))

                when {
                    side == ViewSide.OVERALL && bothCount == 0 && hasAnyLr -> {
                        // 没有直测整体：说明卡 + 直接测整体入口
                        AppCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(22.dp),
                            contentPadding = PaddingValues(horizontal = 15.dp, vertical = 14.dp),
                            color = AppColors.infoSoft,
                            border = null,
                            shadowElevation = 0.dp,
                        ) {
                            Row(verticalAlignment = Alignment.Top) {
                                SoftIconBox(
                                    icon = Icons.Rounded.GraphicEq,
                                    size = 34.dp,
                                    iconSize = 17.dp,
                                    tint = AppColors.accentDark,
                                    bg = AppColors.card.copy(alpha = 0.8f),
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "整体由左右耳功率平均合成（未直测整体）",
                                        fontSize = 13.5.sp,
                                        lineHeight = 19.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = AppColors.ink,
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        "合成结果只是左右耳当前选择的平均；想直接记录双声道同时播放的结果，可以测一次「整体」，之后这里会列出整体记录。",
                                        fontSize = 11.5.sp,
                                        lineHeight = 17.sp,
                                        color = AppColors.sub,
                                    )
                                    Spacer(Modifier.height(9.dp))
                                    SecondaryButton(
                                        text = "测整体",
                                        onClick = { vm.startMeasure(Side.BOTH) },
                                        height = 38.dp,
                                        leadingIcon = Icons.Rounded.Add,
                                    )
                                }
                            }
                        }
                    }
                    sideList.isEmpty() -> {
                        AppCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(22.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
                            shadowElevation = 0.dp,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                SoftIconBox(Icons.Rounded.Notes, size = 36.dp, iconSize = 18.dp, tint = AppColors.sub, bg = AppColors.surfaceAlt)
                                Spacer(Modifier.width(11.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("还没有${side.label}的测量记录", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = AppColors.ink)
                                    Spacer(Modifier.height(2.dp))
                                    Text("点下方按钮开始第一次测量，约 1 分钟。", fontSize = 11.5.sp, color = AppColors.sub)
                                }
                            }
                        }
                    }
                    else -> {
                        AppCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            sideList.forEachIndexed { index, m ->
                                MeasurementRow(
                                    m = m,
                                    isSelected = m.id in state.selectedIds,
                                    isNew = m.id == newestSelectedId,
                                    isRef = isReference(m),
                                    onToggle = { vm.toggleMeasurement(m.id) },
                                    onMore = { actionMeasurement = m },
                                )
                                if (index != sideList.lastIndex) {
                                    ThinDivider(Modifier.padding(start = 50.dp, end = 8.dp))
                                }
                            }
                        }
                    }
                }

                // ---------- 误差说明卡 ----------
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(AppColors.infoSoft)
                        .clickable { vm.openErrorInfo() }
                        .padding(horizontal = 13.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    SoftIconBox(
                        icon = Icons.Rounded.Info,
                        size = 24.dp,
                        iconSize = 14.dp,
                        tint = AppColors.accentDark,
                        bg = AppColors.card.copy(alpha = 0.75f),
                    )
                    Spacer(Modifier.width(9.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "灰带 = 95% 置信区间，只反映重复测量误差。",
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AppColors.ink,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("误差说明 ›", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AppColors.accentDark)
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            "麦克风未校准、耦合差异等系统误差不计入，因此只做相对比较。",
                            fontSize = 11.5.sp,
                            lineHeight = 17.sp,
                            color = AppColors.sub,
                        )
                    }
                }
            }
        }

        // ---------- 底部固定按钮栏 ----------
        // 三侧循环：左耳 → 右耳 → 整体 → 左耳。副按钮重测当前侧（无数据写「测」），主按钮测下一侧。
        val curSide = when (side) {
            ViewSide.LEFT -> Side.LEFT
            ViewSide.RIGHT -> Side.RIGHT
            ViewSide.OVERALL -> Side.BOTH
        }
        val nextSide = when (curSide) {
            Side.LEFT -> Side.RIGHT
            Side.RIGHT -> Side.BOTH
            Side.BOTH -> Side.LEFT
        }
        val curCount = when (curSide) {
            Side.LEFT -> leftCount
            Side.RIGHT -> rightCount
            Side.BOTH -> bothCount
        }
        val secondarySide: Side
        val secondaryText: String
        val primarySide: Side
        val primaryText: String
        when {
            !hasAnyData -> {
                // 空项目：主按钮给「测左耳」
                secondarySide = Side.RIGHT
                secondaryText = "测右耳"
                primarySide = Side.LEFT
                primaryText = "测左耳"
            }
            curCount == 0 -> {
                // 当前侧还没有数据：副按钮给当前侧，主按钮给下一侧
                secondarySide = curSide
                secondaryText = "测${curSide.label}"
                primarySide = nextSide
                primaryText = "测${nextSide.label}"
            }
            else -> {
                secondarySide = curSide
                secondaryText = "重测${curSide.label}"
                primarySide = nextSide
                primaryText = "测${nextSide.label}"
            }
        }
        BottomActionBar(Modifier.align(Alignment.BottomCenter)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SecondaryButton(
                    text = secondaryText,
                    onClick = { vm.startMeasure(secondarySide) },
                    modifier = Modifier.weight(1f),
                )
                PrimaryButton(
                    text = primaryText,
                    onClick = { vm.startMeasure(primarySide) },
                    modifier = Modifier.weight(1.85f),
                    leadingDot = true,
                    trailingArrow = true,
                )
            }
        }
    }

    // ---------- 弹层 ----------
    if (showEdit) {
        ProjectFormDialog(
            initial = project,
            onDismiss = { showEdit = false },
            onSubmit = { name, brand, model, type, notes ->
                showEdit = false
                vm.updateProject(project.id, name, brand, model, type, notes)
            },
            detectHeadphone = { vm.detectConnectedA2dp() },
        )
    }
    if (showEvents) {
        EventsSheet(
            events = project.events.sortedByDescending { it.date },
            onAdd = { title, note, date -> vm.addEvent(project.id, title, note, date) },
            onDelete = { eventId -> vm.deleteEvent(project.id, eventId) },
            onDismiss = { showEvents = false },
        )
    }
    if (showDeleteProject) {
        ConfirmDialog(
            title = "删除「${project.name}」？",
            message = if (all.isNotEmpty()) {
                "会同时删除它的 ${all.size} 次测量记录和全部事件，删除后无法恢复。"
            } else {
                "会删除这副耳机的档案，删除后无法恢复。"
            },
            confirmLabel = "删除",
            onConfirm = {
                showDeleteProject = false
                vm.deleteProject(project.id)
            },
            onDismiss = { showDeleteProject = false },
        )
    }
    actionMeasurement?.let { m ->
        MeasurementActionSheet(
            measurement = m,
            isReference = isReference(m),
            isSelected = m.id in state.selectedIds,
            selectedCount = state.selectedIds.size,
            onSelectOnly = {
                actionMeasurement = null
                vm.selectOnly(m.id)
            },
            onToggleSelect = {
                actionMeasurement = null
                vm.toggleMeasurement(m.id)
            },
            onSetReference = {
                actionMeasurement = null
                vm.setReference(m.id)
            },
            onClearReference = {
                actionMeasurement = null
                vm.clearReference()
            },
            onEditNotes = {
                actionMeasurement = null
                notesMeasurement = m
            },
            onDelete = {
                actionMeasurement = null
                deleteMeasurement = m
            },
            onDismiss = { actionMeasurement = null },
        )
    }
    notesMeasurement?.let { m ->
        NotesDialog(
            title = if (m.notes.isBlank()) "添加备注" else "编辑备注",
            subtitle = "${m.side.label} · ${fmtDateTime(m.createdAt)} · ${m.sweepCount} 次扫频",
            initial = m.notes,
            onDismiss = { notesMeasurement = null },
            onSave = { text ->
                vm.updateMeasurementNotes(m.id, text)
                notesMeasurement = null
            },
        )
    }
    deleteMeasurement?.let { m ->
        ConfirmDialog(
            title = "删除这次测量？",
            message = "${fmtDateTime(m.createdAt)} 的${m.side.label}测量（${m.sweepCount} 次扫频）会被删除，删除后无法恢复。",
            confirmLabel = "删除",
            onConfirm = {
                deleteMeasurement = null
                vm.deleteMeasurement(m.id)
            },
            onDismiss = { deleteMeasurement = null },
        )
    }
}

// =====================================================================
// 子组件
// =====================================================================

@Composable
private fun MenuRow(
    icon: ImageVector,
    label: String,
    tint: Color = AppColors.ink,
    iconTint: Color = AppColors.sub,
    iconBg: Color = AppColors.surfaceAlt,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(iconBg), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(15.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = tint)
    }
}

@Composable
private fun StatCard(
    label: String,
    value: String,
    unit: String?,
    caption: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    AppCard(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 11.dp),
    ) {
        Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = AppColors.sub, maxLines = 1)
        Spacer(Modifier.height(5.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                value,
                fontSize = 21.sp,
                lineHeight = 25.sp,
                fontWeight = FontWeight.Bold,
                color = valueColor,
                style = TextStyle(fontFeatureSettings = "tnum"),
                maxLines = 1,
            )
            if (unit != null) {
                Spacer(Modifier.width(2.dp))
                Text(
                    unit,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.sub,
                    modifier = Modifier.padding(bottom = 3.dp),
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(caption, fontSize = 10.sp, lineHeight = 14.sp, color = AppColors.faint, maxLines = 1)
    }
}

@Composable
private fun ChartEmptyState(
    side: ViewSide,
    onMeasure: (Side) -> Unit,
) {
    val title = when (side) {
        ViewSide.LEFT -> "还没有左耳数据"
        ViewSide.RIGHT -> "还没有右耳数据"
        ViewSide.OVERALL -> "还没有整体数据"
    }
    val message = when (side) {
        ViewSide.LEFT -> "只让左声道发声，把手机麦克风靠近左耳耳机单元，约 1 分钟完成一次测量。测完后曲线、误差带和统计会出现在这里。"
        ViewSide.RIGHT -> "只让右声道发声，把手机麦克风靠近右耳耳机单元，约 1 分钟完成一次测量。测完后曲线、误差带和统计会出现在这里。"
        ViewSide.OVERALL -> "双声道同时播放，把手机麦克风放在两只耳机单元中间，约 1 分钟完成一次测量；也可以先分别测左右耳，整体会由左右耳功率平均合成。"
    }
    EmptyStateBlock(
        title = title,
        message = message,
        modifier = Modifier.padding(top = 10.dp),
        art = { MiniCurveArt(diameter = 112.dp) },
        action = {
            when (side) {
                ViewSide.LEFT -> PrimaryButton(
                    text = "测左耳",
                    onClick = { onMeasure(Side.LEFT) },
                    modifier = Modifier.width(168.dp),
                    height = 46.dp,
                    leadingDot = true,
                )
                ViewSide.RIGHT -> PrimaryButton(
                    text = "测右耳",
                    onClick = { onMeasure(Side.RIGHT) },
                    modifier = Modifier.width(168.dp),
                    height = 46.dp,
                    leadingDot = true,
                )
                ViewSide.OVERALL -> PrimaryButton(
                    text = "测整体",
                    onClick = { onMeasure(Side.BOTH) },
                    modifier = Modifier.width(168.dp),
                    height = 46.dp,
                    leadingDot = true,
                )
            }
        },
    )
}

@Composable
private fun RangeSwitch(
    use40k: Boolean,
    has40k: Boolean,
    onSelect: (Boolean) -> Unit,
    onUnavailable: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AppColors.segTrack)
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 两档等宽：左 20k 档
        Row(
            modifier = Modifier
                .weight(1f)
                .height(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (!use40k) AppColors.accentSoft else Color.Transparent)
                .clickable { onSelect(false) }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!use40k) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(AppColors.accentDark))
                Spacer(Modifier.width(6.dp))
            }
            Text(
                "20 – 20 kHz",
                fontSize = 12.5.sp,
                fontWeight = if (!use40k) FontWeight.Bold else FontWeight.Medium,
                color = if (!use40k) AppColors.accentDark else AppColors.sub,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (!use40k) {
                Text("48k", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = AppColors.accentDark)
            }
        }
        Spacer(Modifier.width(4.dp))
        // 右 40k 档：有数据时可切；否则灰显 + 两行说明「需 96k 硬件」
        if (has40k) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (use40k) AppColors.accentSoft else Color.Transparent)
                    .clickable { onSelect(true) }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (use40k) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(AppColors.accentDark))
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    "20 – 40 kHz",
                    fontSize = 12.5.sp,
                    fontWeight = if (use40k) FontWeight.Bold else FontWeight.Medium,
                    color = if (use40k) AppColors.accentDark else AppColors.sub,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (use40k) {
                    Text("96k", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = AppColors.accentDark)
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onUnavailable)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "20 – 40 kHz",
                        fontSize = 12.sp,
                        lineHeight = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = AppColors.faint,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(1.dp))
                    Text(
                        "需 96k 硬件",
                        fontSize = 9.5.sp,
                        lineHeight = 12.sp,
                        color = AppColors.faint,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun MeasurementRow(
    m: Measurement,
    isSelected: Boolean,
    isNew: Boolean,
    isRef: Boolean,
    onToggle: () -> Unit,
    onMore: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onToggle)
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CheckCircle(
            checked = isSelected,
            color = if (isRef) AppColors.amber else AppColors.accentDark,
            onClick = onToggle,
        )
        Spacer(Modifier.width(4.dp))
        Column(Modifier.weight(1f)) {
            Text(
                fmtDateTime(m.createdAt),
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.ink,
                style = TextStyle(fontFeatureSettings = "tnum"),
                maxLines = 1,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                "${m.side.label} · ${m.sweepCount} 次扫频 · ${qualityText(m)}",
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                color = AppColors.sub,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (m.notes.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Notes, contentDescription = "有备注", tint = AppColors.faint, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(3.dp))
                    Text(m.notes, fontSize = 11.sp, lineHeight = 15.sp, color = AppColors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (isNew || isRef) {
            Spacer(Modifier.width(4.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (isNew) PillBadge("本次", AppColors.accentSoft, AppColors.accentDark)
                if (isRef) PillBadge("参考", AppColors.amberSoft, AppColors.amberDeep)
            }
        }
        Spacer(Modifier.width(2.dp))
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .clickable(onClick = onMore),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.MoreHoriz, contentDescription = "更多操作", tint = AppColors.faint, modifier = Modifier.size(19.dp))
        }
    }
}

// =====================================================================
// 图表数据组装
// =====================================================================

private fun safeFileName(name: String): String {
    val cleaned = name.replace(Regex("""[\\/:*?"<>|\s]+"""), "_").trim('_', '.')
    return cleaned.ifBlank { "headphone" }.take(40)
}

/** 按当前视图组装图表数据：CURVE = 主曲线（+ 参考）；DIFF = 差值虚线（墨色）。 */
private fun buildChartSpec(chart: ChartUi, diff: Boolean): ChartSpec? {
    if (!chart.hasData) return null
    val freq: List<Double>
    val series: List<ChartSeries>
    if (diff) {
        val f = chart.diffFreq ?: return null
        val v = chart.diffDb ?: return null
        if (f.isEmpty() || f.size != v.size) return null
        freq = f
        series = listOf(
            ChartSeries(
                id = "diff",
                label = "差值（当前 − 参考）",
                values = v,
                ci = chart.diffCi95?.takeIf { it.size == v.size },
                color = AppColors.ink,
                style = ChartSeriesStyle.COMPARE,
            )
        )
    } else {
        freq = chart.freq
        if (freq.isEmpty() || chart.mean.size != freq.size) return null
        val list = ArrayList<ChartSeries>(2)
        list.add(
            ChartSeries(
                id = "mean",
                label = if (chart.referenceDb != null) "本次" else "均值",
                values = chart.mean,
                ci = chart.ci95.takeIf { it.size == freq.size },
                color = AppColors.accentDark,
                style = ChartSeriesStyle.PRIMARY,
            )
        )
        val ref = chart.referenceDb
        if (ref != null && ref.size == freq.size) {
            list.add(
                ChartSeries(
                    id = "reference",
                    label = chart.referenceLabel ?: "参考",
                    values = ref,
                    ci = chart.referenceCi95?.takeIf { it.size == freq.size },
                    color = AppColors.amber,
                    style = ChartSeriesStyle.REFERENCE,
                )
            )
        }
        series = list
    }

    var lo = Double.POSITIVE_INFINITY
    var hi = Double.NEGATIVE_INFINITY
    series.forEach { s ->
        s.values.forEachIndexed { i, v ->
            if (!v.isNaN() && !v.isInfinite()) {
                val ci = s.ci?.getOrNull(i)?.takeIf { !it.isNaN() && !it.isInfinite() } ?: 0.0
                lo = minOf(lo, v - ci)
                hi = maxOf(hi, v + ci)
            }
        }
    }
    val yMin: Double
    val yMax: Double
    if (lo > hi) {
        yMin = -24.0
        yMax = 12.0
    } else if (diff) {
        val m = maxOf(kotlin.math.abs(lo), kotlin.math.abs(hi), 4.0)
        val step = if (m <= 9.0) 3.0 else 6.0
        val top = kotlin.math.ceil((m + 0.6) / step) * step
        yMin = -top
        yMax = top
    } else {
        val step = 2.0
        var y0 = kotlin.math.floor((lo - 1.0) / step) * step
        var y1 = kotlin.math.ceil((hi + 1.0) / step) * step
        if (y1 - y0 < 20.0) {
            val mid = (y0 + y1) / 2.0
            y0 = kotlin.math.floor((mid - 10.0) / step) * step
            y1 = y0 + 20.0
        }
        yMin = y0
        yMax = y1
    }
    return ChartSpec(freq = freq, series = series, yMin = yMin, yMax = yMax, unit = "dB")
}
