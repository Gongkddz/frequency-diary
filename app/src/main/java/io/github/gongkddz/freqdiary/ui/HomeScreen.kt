package io.github.gongkddz.freqdiary.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.gongkddz.freqdiary.core.Measurement
import io.github.gongkddz.freqdiary.core.Project
import io.github.gongkddz.freqdiary.core.Side

/** 首页：耳机项目列表 + 新建入口 + 空状态。 */
@Composable
fun HomeScreen(state: AppUiState, vm: AppViewModel) {
    var showNew by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Project?>(null) }
    val byProject = remember(state.measurements) { state.measurements.groupBy { it.projectId } }

    Box(Modifier.fillMaxSize().background(AppColors.bg)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            // 顶部标题区
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "频响日记",
                        fontSize = 30.sp,
                        lineHeight = 36.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppColors.ink,
                        letterSpacing = 0.6.sp,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(5.dp).clip(CircleShape).background(AppColors.accent))
                        Spacer(Modifier.width(7.dp))
                        Text("记录每一副耳机的声音", fontSize = 14.sp, color = AppColors.sub, letterSpacing = 0.2.sp)
                    }
                }
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .shadow(8.dp, CircleShape, clip = false, ambientColor = Color(0x3314A090), spotColor = Color(0x4014A090))
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(Color(0xFF14A193), Color(0xFF0B7A6D)))),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Headphones, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
                }
            }

            if (state.projects.isNotEmpty()) {
                Spacer(Modifier.height(22.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("我的耳机", style = AppText.section)
                    Spacer(Modifier.width(8.dp))
                    PillBadge("${state.projects.size} 副", AppColors.card, AppColors.sub, dot = false)
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${state.measurements.size} 次测量",
                        fontSize = 12.sp,
                        color = AppColors.faint,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                }
                Spacer(Modifier.height(11.dp))
            }

            if (state.projects.isEmpty()) {
                EmptyHome(Modifier.weight(1f).fillMaxWidth())
            } else {
                val navBottom = with(LocalDensity.current) { WindowInsets.navigationBars.getBottom(this).toDp() }
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 112.dp + navBottom),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(state.projects, key = { it.id }) { project ->
                        ProjectCard(
                            project = project,
                            measurements = byProject[project.id].orEmpty(),
                            onClick = { vm.openProject(project.id) },
                            onDeleteRequest = { pendingDelete = project },
                        )
                    }
                }
            }
        }

        BottomActionBar(Modifier.align(Alignment.BottomCenter)) {
            PrimaryButton(
                text = "新建耳机",
                onClick = { showNew = true },
                modifier = Modifier.fillMaxWidth(),
                leadingIcon = Icons.Rounded.Add,
            )
        }
    }

    if (showNew) {
        ProjectFormDialog(
            initial = null,
            onDismiss = { showNew = false },
            onSubmit = { name, brand, model, type, notes ->
                showNew = false
                vm.createProject(name, brand, model, type, notes)
            },
            detectHeadphone = { vm.detectConnectedA2dp() },
        )
    }

    pendingDelete?.let { project ->
        val count = byProject[project.id].orEmpty().size
        ConfirmDialog(
            title = "删除「${project.name}」？",
            message = if (count > 0) {
                "会同时删除它的 $count 次测量记录和全部事件记录，删除后无法恢复。"
            } else {
                "会删除这副耳机的档案，删除后无法恢复。"
            },
            confirmLabel = "删除",
            onConfirm = {
                pendingDelete = null
                vm.deleteProject(project.id)
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

@Composable
private fun EmptyHome(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(horizontal = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(0.75f))
        HeadphoneArt(diameter = 164.dp)
        Spacer(Modifier.height(22.dp))
        Text("还没有耳机", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = AppColors.ink, letterSpacing = 0.3.sp)
        Spacer(Modifier.height(9.dp))
        Text(
            "建一个项目，记录它的声音。\n以后每一次测量都会按时间留在这里。",
            fontSize = 13.sp,
            lineHeight = 21.sp,
            color = AppColors.sub,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(AppColors.card)
                .padding(horizontal = 13.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SoftIconBox(Icons.Rounded.GraphicEq, size = 22.dp, iconSize = 12.dp, tint = AppColors.accentDark, bg = AppColors.accentSoft)
            Spacer(Modifier.width(7.dp))
            Text("蓝牙耳机 + 手机麦克风，约 1 分钟测一次", fontSize = 11.5.sp, color = AppColors.sub, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.weight(1f))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProjectCard(
    project: Project,
    measurements: List<Measurement>,
    onClick: () -> Unit,
    onDeleteRequest: () -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    val haptic = LocalHapticFeedback.current
    val leftLatest = remember(measurements) {
        measurements.filter { it.side == Side.LEFT }.maxByOrNull { it.createdAt }
    }
    val rightLatest = remember(measurements) {
        measurements.filter { it.side == Side.RIGHT }.maxByOrNull { it.createdAt }
    }
    val bothLatest = remember(measurements) {
        measurements.filter { it.side == Side.BOTH }.maxByOrNull { it.createdAt }
    }

    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onDeleteRequest()
                },
            ),
        shape = shape,
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(AppColors.accentSoft, AppColors.accentSoft2))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Headphones, contentDescription = null, tint = AppColors.accentDark, modifier = Modifier.size(25.dp))
            }
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    project.name,
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                val meta = listOf(project.brand, project.model, project.type).filter { it.isNotBlank() }.joinToString(" · ")
                Text(
                    meta.ifBlank { "未填写品牌型号" },
                    fontSize = 12.5.sp,
                    color = AppColors.sub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(4.dp))
            if (measurements.isNotEmpty()) {
                Text(
                    "${measurements.size} 次测量",
                    fontSize = 11.sp,
                    color = AppColors.faint,
                    maxLines = 1,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
                Spacer(Modifier.width(2.dp))
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDeleteRequest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.MoreHoriz, contentDescription = "更多操作", tint = AppColors.faint, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.height(13.dp))
        if (leftLatest == null && rightLatest == null && bothLatest == null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = AppColors.faint, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text("还没有测量数据，点开后开始第一次测量", fontSize = 12.sp, color = AppColors.faint)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SideDateChip("左耳", leftLatest, AppColors.accentDark, AppColors.accentSoft)
                Spacer(Modifier.width(6.dp))
                SideDateChip("右耳", rightLatest, AppColors.amberDeep, AppColors.amberSoft)
                if (bothLatest != null) {
                    Spacer(Modifier.width(6.dp))
                    SideDateChip("整体", bothLatest, AppColors.inkSoft, Color(0xFFE9ECEF))
                }
            }
        }
    }
}

@Composable
private fun SideDateChip(label: String, latest: Measurement?, fg: Color, bg: Color) {
    val hasData = latest != null
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (hasData) bg else AppColors.surfaceAlt)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(if (hasData) fg else AppColors.faint.copy(alpha = 0.65f)))
        Spacer(Modifier.width(5.dp))
        Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = if (hasData) fg else AppColors.sub)
        Spacer(Modifier.width(4.dp))
        Text(
            latest?.let { fmtMonthDay(it.createdAt) } ?: "未测",
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = if (hasData) fg else AppColors.faint,
            style = TextStyle(fontFeatureSettings = "tnum"),
        )
    }
}
