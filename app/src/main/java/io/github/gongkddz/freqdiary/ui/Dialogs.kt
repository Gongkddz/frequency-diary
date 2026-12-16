package io.github.gongkddz.freqdiary.ui

import android.app.DatePickerDialog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.gongkddz.freqdiary.core.Measurement
import io.github.gongkddz.freqdiary.core.Project
import io.github.gongkddz.freqdiary.core.ProjectEvent
import io.github.gongkddz.freqdiary.core.fmt1
import io.github.gongkddz.freqdiary.core.fmtDate
import io.github.gongkddz.freqdiary.core.fmtDateTime
import java.util.Calendar
import kotlin.math.roundToInt

// =====================================================================
// 弹层容器
// =====================================================================

/** 居中对话框容器：大圆角白卡，自动避开输入法。 */
@Composable
fun AppDialog(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.ime)
                .padding(horizontal = 22.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = AppColors.card,
                shadowElevation = 18.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(22.dp),
                    content = content,
                )
            }
        }
    }
}

/** 底部弹层容器：顶部大圆角、拖拽条、避开导航栏与输入法。 */
@Composable
fun AppBottomSheet(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            var shown by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { shown = true }
            AnimatedVisibility(
                visible = shown,
                enter = slideInVertically(initialOffsetY = { it / 4 }, animationSpec = tween(220)) + fadeIn(tween(180)),
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    color = AppColors.card,
                    shadowElevation = 22.dp,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .imePadding()
                            .verticalScroll(rememberScrollState())
                            .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier
                                .width(38.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(50))
                                .background(AppColors.borderStrong)
                        )
                        Spacer(Modifier.height(14.dp))
                        Column(Modifier.fillMaxWidth(), content = content)
                    }
                }
            }
        }
    }
}

@Composable
fun SheetHeader(
    title: String,
    subtitle: String? = null,
    onClose: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = AppColors.ink)
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(subtitle, fontSize = 12.5.sp, lineHeight = 18.sp, color = AppColors.sub)
            }
        }
        if (onClose != null) {
            Spacer(Modifier.width(8.dp))
            CircleIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = "关闭",
                onClick = onClose,
                size = 34.dp,
                iconSize = 17.dp,
                container = AppColors.surfaceAlt,
                tint = AppColors.sub,
                showBorder = false,
            )
        }
    }
}

@Composable
fun SheetActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = AppColors.ink,
    iconTint: Color = AppColors.sub,
    iconBg: Color = AppColors.surfaceAlt,
    trailing: String? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(iconBg), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = tint, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, fontSize = 12.sp, color = AppColors.faint)
    }
}

// =====================================================================
// 确认框
// =====================================================================

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    cancelLabel: String = "取消",
    danger: Boolean = true,
) {
    AppDialog(onDismiss = onDismiss) {
        Box(
            Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(if (danger) AppColors.dangerSoft else AppColors.accentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (danger) Icons.Rounded.Delete else Icons.Rounded.Info,
                contentDescription = null,
                tint = if (danger) AppColors.danger else AppColors.accentDark,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(title, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = AppColors.ink)
        Spacer(Modifier.height(8.dp))
        Text(message, fontSize = 13.5.sp, lineHeight = 21.sp, color = AppColors.sub)
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton(cancelLabel, onDismiss, Modifier.weight(1f), height = 48.dp)
            if (danger) {
                DangerButton(confirmLabel, onConfirm, Modifier.weight(1f), height = 48.dp)
            } else {
                PrimaryButton(confirmLabel, onConfirm, Modifier.weight(1f), height = 48.dp)
            }
        }
    }
}

// =====================================================================
// 新建 / 编辑耳机
// =====================================================================

@Composable
fun ProjectFormDialog(
    initial: Project?,
    onDismiss: () -> Unit,
    onSubmit: (name: String, brand: String, model: String, type: String, notes: String) -> Unit,
    detectHeadphone: (() -> DetectedHeadphone?)? = null,
) {
    val key = initial?.id
    // 新建时自动读取当前已连接的蓝牙耳机（A2DP 输出），预填名称/品牌/型号；用户可改
    val autoDetected = remember(key) { if (initial == null) detectHeadphone?.invoke() else null }
    var detected by remember(key) { mutableStateOf(autoDetected) }
    var name by remember(key) { mutableStateOf(initial?.name?.takeIf { it.isNotBlank() } ?: autoDetected?.name ?: "") }
    var brand by remember(key) { mutableStateOf(initial?.brand ?: autoDetected?.brand ?: "") }
    var model by remember(key) { mutableStateOf(initial?.model ?: autoDetected?.model ?: "") }
    var notes by remember(key) { mutableStateOf(initial?.notes ?: "") }
    var nameError by remember(key) { mutableStateOf<String?>(null) }
    val types = remember(key) {
        (listOf("入耳式", "半入耳", "头戴式", "其他") + listOfNotNull(initial?.type?.takeIf { it.isNotBlank() })).distinct()
    }
    var type by remember(key) { mutableStateOf(initial?.type?.takeIf { it.isNotBlank() } ?: "入耳式") }
    val shape = RoundedCornerShape(50)

    AppDialog(onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (initial == null) "新建耳机" else "编辑耳机",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.ink,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    if (initial == null) "给它建一份档案，之后的测量都会记在它名下。" else "修改名称、品牌型号或备注。",
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = AppColors.sub,
                )
            }
            Spacer(Modifier.width(8.dp))
            CircleIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = "关闭",
                onClick = onDismiss,
                size = 32.dp,
                iconSize = 16.dp,
                container = AppColors.surfaceAlt,
                tint = AppColors.sub,
                showBorder = false,
            )
        }
        Spacer(Modifier.height(18.dp))

        FieldLabel("名称", required = true, error = nameError)
        Spacer(Modifier.height(7.dp))
        AppTextField(
            value = name,
            onValueChange = {
                name = it
                if (nameError != null && it.isNotBlank()) nameError = null
            },
            placeholder = "例如：Redmi Buds 6 Pro",
            isError = nameError != null,
        )
        if (detectHeadphone != null) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val d = detected
                val hint = when {
                    d == null -> "未检测到已连接的蓝牙耳机"
                    !d.readable -> "检测到蓝牙耳机，但读不到名称，请手动填写"
                    else -> "已读取当前蓝牙耳机：${d.name}"
                }
                Text(
                    hint,
                    fontSize = 11.5.sp,
                    color = if (d?.readable == true) AppColors.accentDark else AppColors.sub,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "读取当前耳机",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.accentDark,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            val r = detectHeadphone.invoke()
                            detected = r
                            if (r != null && r.readable) {
                                name = r.name
                                brand = r.brand
                                model = r.model
                                nameError = null
                            }
                        }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
        }
        Spacer(Modifier.height(14.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                FieldLabel("品牌")
                Spacer(Modifier.height(7.dp))
                AppTextField(brand, { brand = it }, "如 Redmi", modifier = Modifier.fillMaxWidth())
            }
            Column(Modifier.weight(1f)) {
                FieldLabel("型号")
                Spacer(Modifier.height(7.dp))
                AppTextField(model, { model = it }, "如 Buds 6 Pro", modifier = Modifier.fillMaxWidth())
            }
        }
        Spacer(Modifier.height(14.dp))

        FieldLabel("类型")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            types.forEach { t ->
                val sel = t == type
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(shape)
                        .background(if (sel) AppColors.accentSoft else AppColors.surfaceAlt)
                        .border(1.dp, if (sel) AppColors.accent.copy(alpha = 0.4f) else AppColors.border, shape)
                        .clickable { type = t },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        t,
                        fontSize = 12.5.sp,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                        color = if (sel) AppColors.accentDark else AppColors.sub,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))

        FieldLabel("备注")
        Spacer(Modifier.height(7.dp))
        AppTextField(
            value = notes,
            onValueChange = { notes = it },
            placeholder = "可选：购买时间、耳塞套、用途…",
            singleLine = false,
            minLines = 2,
            maxLines = 4,
        )
        Spacer(Modifier.height(20.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton("取消", onDismiss, Modifier.weight(1f), height = 50.dp)
            PrimaryButton(
                text = if (initial == null) "创建耳机" else "保存",
                onClick = {
                    if (name.isBlank()) {
                        nameError = "请填写名称"
                    } else {
                        nameError = null
                        onSubmit(name, brand, model, type, notes)
                    }
                },
                modifier = Modifier.weight(1.35f),
                height = 50.dp,
            )
        }
    }
}

// =====================================================================
// 备注编辑
// =====================================================================

@Composable
fun NotesDialog(
    title: String,
    subtitle: String? = null,
    initial: String,
    placeholder: String = "写下备注，例如佩戴方式、耳塞套、当时的环境…",
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AppDialog(onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = AppColors.ink)
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(subtitle, fontSize = 12.5.sp, color = AppColors.sub)
                }
            }
            Spacer(Modifier.width(8.dp))
            CircleIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = "关闭",
                onClick = onDismiss,
                size = 32.dp,
                iconSize = 16.dp,
                container = AppColors.surfaceAlt,
                tint = AppColors.sub,
                showBorder = false,
            )
        }
        Spacer(Modifier.height(16.dp))
        AppTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = placeholder,
            singleLine = false,
            minLines = 3,
            maxLines = 6,
        )
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton("取消", onDismiss, Modifier.weight(1f), height = 48.dp)
            PrimaryButton("保存备注", { onSave(text) }, Modifier.weight(1f), height = 48.dp)
        }
    }
}

// =====================================================================
// 单条测量操作单
// =====================================================================

@Composable
fun MeasurementActionSheet(
    measurement: Measurement,
    isReference: Boolean,
    isSelected: Boolean,
    selectedCount: Int,
    onSelectOnly: () -> Unit,
    onToggleSelect: () -> Unit,
    onSetReference: () -> Unit,
    onClearReference: () -> Unit,
    onEditNotes: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    AppBottomSheet(onDismiss) {
        SheetHeader(
            title = "${measurement.side.label} · ${fmtDateTime(measurement.createdAt)}",
            subtitle = "${measurement.sweepCount} 次扫频 · ${qualityText(measurement)}",
            onClose = onDismiss,
        )
        if (measurement.notes.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AppColors.surfaceAlt)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(Icons.Rounded.Edit, null, tint = AppColors.faint, modifier = Modifier.padding(top = 1.dp).size(14.dp))
                Spacer(Modifier.width(8.dp))
                Text(measurement.notes, fontSize = 12.5.sp, lineHeight = 19.sp, color = AppColors.sub)
            }
        }
        Spacer(Modifier.height(8.dp))

        // 左耳 / 右耳 / 整体都支持多选与设参考（整体为双声道直测记录）
        if (!(isSelected && selectedCount <= 1)) {
            SheetActionRow(
                icon = Icons.Rounded.CheckCircle,
                label = "仅看这一次",
                onClick = onSelectOnly,
                iconTint = AppColors.accentDark,
                iconBg = AppColors.accentSoft,
            )
        }
        SheetActionRow(
            icon = if (isSelected) Icons.Rounded.Close else Icons.Rounded.Add,
            label = if (isSelected) "从当前对比中移除" else "加入当前对比",
            onClick = onToggleSelect,
            iconTint = AppColors.sub,
        )
        if (isReference) {
            SheetActionRow(
                icon = Icons.Rounded.Close,
                label = "取消参考",
                onClick = onClearReference,
                iconTint = AppColors.amber,
                iconBg = AppColors.amberSoft,
            )
        } else {
            SheetActionRow(
                icon = Icons.Rounded.CheckCircle,
                label = "设为参考",
                onClick = onSetReference,
                iconTint = AppColors.amber,
                iconBg = AppColors.amberSoft,
            )
        }
        SheetActionRow(
            icon = Icons.Rounded.Edit,
            label = if (measurement.notes.isBlank()) "添加备注" else "编辑备注",
            onClick = onEditNotes,
            iconTint = AppColors.sub,
        )
        ThinDivider(Modifier.padding(vertical = 6.dp))
        SheetActionRow(
            icon = Icons.Rounded.Delete,
            label = "删除这次测量",
            onClick = onDelete,
            tint = AppColors.danger,
            iconTint = AppColors.danger,
            iconBg = AppColors.dangerSoft,
        )
        Spacer(Modifier.height(4.dp))
    }
}

// =====================================================================
// 事件记录弹层（列表 + 内嵌添加表单，单弹层完成）
// =====================================================================

@Composable
fun EventsSheet(
    events: List<ProjectEvent>,
    onAdd: (title: String, note: String, date: Long) -> Unit,
    onDelete: (eventId: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var adding by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(todayNoon()) }
    var titleError by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current

    AppBottomSheet(onDismiss) {
        if (!adding) {
            SheetHeader(
                title = "事件记录",
                subtitle = "换耳塞套、固件更新、维修……记下来，之后对比时能对上号。",
                onClose = onDismiss,
            )
            Spacer(Modifier.height(12.dp))
            if (events.isEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(AppColors.surfaceAlt)
                        .padding(vertical = 22.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    SoftIconBox(Icons.Rounded.Event, size = 42.dp, iconSize = 21.dp)
                    Spacer(Modifier.height(10.dp))
                    Text("还没有事件记录", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = AppColors.ink)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "记下变化发生的日期，回头就能分清曲线的变化是耳机老化还是换了配件。",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = AppColors.sub,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                events.forEachIndexed { index, event ->
                    EventRow(
                        event = event,
                        pendingDelete = pendingDelete == event.id,
                        onDeleteClick = { pendingDelete = if (pendingDelete == event.id) null else event.id },
                        onConfirmDelete = {
                            onDelete(event.id)
                            pendingDelete = null
                        },
                        onCancelDelete = { pendingDelete = null },
                    )
                    if (index != events.lastIndex) ThinDivider()
                }
            }
            Spacer(Modifier.height(14.dp))
            PrimaryButton(
                text = "添加事件",
                onClick = {
                    title = ""
                    note = ""
                    date = todayNoon()
                    titleError = false
                    pendingDelete = null
                    adding = true
                },
                modifier = Modifier.fillMaxWidth(),
                leadingIcon = Icons.Rounded.Add,
                height = 48.dp,
            )
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircleIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回事件列表",
                    onClick = { adding = false },
                    size = 34.dp,
                    iconSize = 18.dp,
                    container = AppColors.surfaceAlt,
                    tint = AppColors.ink,
                    showBorder = false,
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("添加事件", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = AppColors.ink)
                    Text("默认记为今天，可改日期", fontSize = 12.sp, color = AppColors.sub)
                }
                CircleIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "关闭",
                    onClick = onDismiss,
                    size = 34.dp,
                    iconSize = 17.dp,
                    container = AppColors.surfaceAlt,
                    tint = AppColors.sub,
                    showBorder = false,
                )
            }
            Spacer(Modifier.height(16.dp))
            FieldLabel("事件", required = true, error = if (titleError) "请填写事件标题" else null)
            Spacer(Modifier.height(7.dp))
            AppTextField(
                value = title,
                onValueChange = {
                    title = it
                    if (titleError && it.isNotBlank()) titleError = false
                },
                placeholder = "如：更换耳塞套、升级固件、换新手机",
                isError = titleError,
            )
            Spacer(Modifier.height(14.dp))
            FieldLabel("日期")
            Spacer(Modifier.height(7.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(AppColors.surfaceAlt)
                    .border(1.dp, AppColors.border, RoundedCornerShape(14.dp))
                    .clickable {
                        val cal = Calendar.getInstance().apply { timeInMillis = date }
                        DatePickerDialog(
                            context,
                            { _, year, month, day ->
                                val c = Calendar.getInstance()
                                c.set(year, month, day, 12, 0, 0)
                                c.set(Calendar.MILLISECOND, 0)
                                date = c.timeInMillis
                            },
                            cal.get(Calendar.YEAR),
                            cal.get(Calendar.MONTH),
                            cal.get(Calendar.DAY_OF_MONTH),
                        ).show()
                    }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Event, contentDescription = null, tint = AppColors.sub, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(9.dp))
                Text(fmtDate(date), fontSize = 15.sp, color = AppColors.ink, modifier = Modifier.weight(1f))
                Text("点击修改", fontSize = 11.5.sp, color = AppColors.faint)
            }
            Spacer(Modifier.height(14.dp))
            FieldLabel("备注")
            Spacer(Modifier.height(7.dp))
            AppTextField(
                value = note,
                onValueChange = { note = it },
                placeholder = "可选：具体型号、原因…",
                singleLine = false,
                minLines = 2,
                maxLines = 4,
            )
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("取消", { adding = false }, Modifier.weight(1f), height = 50.dp)
                PrimaryButton(
                    text = "保存事件",
                    onClick = {
                        if (title.isBlank()) {
                            titleError = true
                        } else {
                            onAdd(title, note, date)
                            adding = false
                        }
                    },
                    modifier = Modifier.weight(1f),
                    height = 50.dp,
                )
            }
        }
    }
}

@Composable
private fun EventRow(
    event: ProjectEvent,
    pendingDelete: Boolean,
    onDeleteClick: () -> Unit,
    onConfirmDelete: () -> Unit,
    onCancelDelete: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.width(54.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(fmtDate(event.date), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = AppColors.sub, maxLines = 1)
            Spacer(Modifier.height(5.dp))
            Box(Modifier.size(8.dp).clip(CircleShape).background(AppColors.accent))
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(event.title, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = AppColors.ink, lineHeight = 20.sp)
            if (event.note.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(event.note, fontSize = 12.sp, lineHeight = 18.sp, color = AppColors.sub)
            }
            if (pendingDelete) {
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(AppColors.dangerSoft)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("删除这条事件？", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = AppColors.danger, modifier = Modifier.weight(1f))
                    Text(
                        "取消",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.sub,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onCancelDelete).padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                    Text(
                        "删除",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppColors.danger,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onConfirmDelete).padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier
                .size(32.dp)
                .clip(CircleShape)
                .clickable(onClick = onDeleteClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (pendingDelete) Icons.Rounded.Close else Icons.Rounded.Delete,
                contentDescription = if (pendingDelete) "取消删除" else "删除事件",
                tint = if (pendingDelete) AppColors.sub else AppColors.faint,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

// =====================================================================
// 测量结果摘要弹层
// =====================================================================

@Composable
fun ResultSheet(
    measurement: Measurement,
    projectName: String,
    onDone: () -> Unit,
    onRetake: () -> Unit,
    onDismiss: () -> Unit,
) {
    val stats = remember(measurement.id) { measurementStats(measurement) }
    val rep = stats.first
    val snr = stats.second
    val flags = measurement.qualityFlags
    val tip = when {
        flags.isNotEmpty() ->
            "本次带有质量提示：${flags.joinToString("、")}。已保存到记录，建议查看后必要时重测。"
        snr != null && snr < 20.0 ->
            "部分频段信噪比偏低（最低 ${snr.roundToInt()} dB）。换更安静的环境，或确认耳机音量后再测一次会更稳。"
        rep != null && rep > 1.5 ->
            "重复性一般（±${rep.fmt1()} dB）。可能是佩戴不稳或环境变化，重新戴好后再测一次会更可靠。"
        else ->
            "本次没有削波或异常提示，已加入测量记录。灰带只反映重复测量误差，不含系统误差。"
    }

    // 直接盖在页面最上层（不依赖 Dialog 窗口）：测量完成时 App 在后台、回到前台后仍会显示。
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val scrimAlpha by animateFloatAsState(if (shown) 1f else 0f, animationSpec = tween(200), label = "resultScrim")
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0xFF14181F).copy(alpha = 0.45f * scrimAlpha))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
        )
        AnimatedVisibility(
            visible = shown,
            enter = slideInVertically(initialOffsetY = { it / 3 }, animationSpec = tween(260)) + fadeIn(tween(180)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = AppColors.card,
                shadowElevation = 22.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 18.dp),
                ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(46.dp).clip(CircleShape).background(AppColors.accentSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = AppColors.accentDark, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("${measurement.side.label}测量完成", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = AppColors.ink)
                Spacer(Modifier.height(3.dp))
                Text(
                    listOf(projectName, fmtDateTime(measurement.createdAt)).filter { it.isNotBlank() }.joinToString(" · "),
                    fontSize = 12.5.sp,
                    color = AppColors.sub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            CircleIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = "关闭",
                onClick = onDismiss,
                size = 34.dp,
                iconSize = 17.dp,
                container = AppColors.surfaceAlt,
                tint = AppColors.sub,
                showBorder = false,
            )
        }
        Spacer(Modifier.height(16.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ResultStatCard(
                label = "重复性",
                value = rep?.let { "±${it.fmt1()}" } ?: "—",
                unit = if (rep != null) "dB" else null,
                caption = "95% 置信带",
                modifier = Modifier.weight(1f),
            )
            ResultStatCard(
                label = "最低信噪比",
                value = snr?.let { "${it.roundToInt()}" } ?: "—",
                unit = if (snr != null) "dB" else null,
                caption = "100 Hz–10 kHz",
                modifier = Modifier.weight(1f),
            )
            ResultStatCard(
                label = "扫频次数",
                value = "${measurement.sweepCount}",
                unit = "次",
                caption = "上下交替",
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(14.dp))

        Text("质量标记", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = AppColors.sub, letterSpacing = 0.3.sp)
        Spacer(Modifier.height(7.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (flags.isEmpty()) {
                PillBadge("无质量异常", AppColors.accentSoft, AppColors.accentDark, dot = true)
            } else {
                flags.forEach { flag -> PillBadge(flag, AppColors.amberSoft, AppColors.amberDeep, dot = true) }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            buildString {
                append("播放：")
                append(measurement.side.channelDesc)
                append(" · 输出：")
                append(measurement.outputRoute.ifBlank { "—" })
                append(" · 输入：")
                append(measurement.inputRoute.ifBlank { "—" })
                if (measurement.mediaVolumeMax > 0) {
                    append(" · 媒体音量 ")
                    append(measurement.mediaVolume)
                    append("/")
                    append(measurement.mediaVolumeMax)
                }
            },
            fontSize = 11.5.sp,
            lineHeight = 17.sp,
            color = AppColors.faint,
        )
        Spacer(Modifier.height(14.dp))

        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(if (flags.isEmpty()) AppColors.infoSoft else AppColors.amberSoft)
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                if (flags.isEmpty()) Icons.Rounded.Info else Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = if (flags.isEmpty()) AppColors.accentDark else AppColors.amberDeep,
                modifier = Modifier.padding(top = 1.dp).size(16.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                tip,
                fontSize = 12.5.sp,
                lineHeight = 19.sp,
                color = if (flags.isEmpty()) AppColors.inkSoft else AppColors.amberDeep,
            )
        }
        Spacer(Modifier.height(18.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton("重测", onRetake, Modifier.weight(1f), height = 52.dp)
            PrimaryButton("完成", onDone, Modifier.weight(1.4f), height = 52.dp, trailingArrow = true)
        }
                }
            }
        }
    }
}

@Composable
private fun ResultStatCard(
    label: String,
    value: String,
    unit: String?,
    caption: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(AppColors.surfaceAlt)
            .padding(horizontal = 11.dp, vertical = 10.dp),
    ) {
        Text(label, fontSize = 11.sp, color = AppColors.sub, fontWeight = FontWeight.Medium, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = AppColors.ink, style = TextStyle(fontFeatureSettings = "tnum"), maxLines = 1)
            if (unit != null) {
                Spacer(Modifier.width(2.dp))
                Text(unit, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = AppColors.sub, modifier = Modifier.padding(bottom = 2.dp))
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(caption, fontSize = 10.sp, color = AppColors.faint, maxLines = 1)
    }
}

/** 从单次测量里算 100 Hz–10 kHz 的重复性（最大 95% 置信半宽）与最低信噪比。 */
private fun measurementStats(m: Measurement): Pair<Double?, Double?> {
    val ids = m.freq.indices.filter { m.freq[it] in 100.0..10000.0 }
    val rep = ids.mapNotNull { i -> m.ci95.getOrNull(i)?.takeIf { !it.isNaN() && !it.isInfinite() } }.maxOrNull()
    val snr = ids.mapNotNull { i -> m.snrDb.getOrNull(i)?.takeIf { !it.isNaN() && !it.isInfinite() } }.minOrNull()
    return rep to snr
}
