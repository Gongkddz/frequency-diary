package io.github.gongkddz.freqdiary.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

// ---------- 配色（浅色主题；卡片白底由页面提供） ----------
private val GridColor = Color(0xFFEDF0F3)
private val AxisTextColor = Color(0xFF9AA2AD)
private val PrimaryDefault = Color(0xFF0B6F64)
private val RefAmber = Color(0xFFC97A2B)
private val CompareSlate = Color(0xFF7A8491)
private val BandGray = Color(0xFF7F8A98)
private val CrosshairColor = Color(0xFF8A939D)
private val PillBg = Color(0xFF1E252B)
private val ShadeTextColor = Color(0xFFB0793C)
private val LegendTextColor = Color(0xFF39424D)
private val LegendHiddenColor = Color(0xFFB4BBC4)
private val EmptyTextColor = Color(0xFF9AA2AD)

private val TickStyle = TextStyle(color = AxisTextColor, fontSize = 10.5.sp, fontWeight = FontWeight.Normal)
private val PillTitleStyle = TextStyle(color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
private val PillSubStyle = TextStyle(color = Color(0xFFDCE2E8), fontSize = 11.sp, fontWeight = FontWeight.Normal)
private val ShadeLabelStyle = TextStyle(color = ShadeTextColor, fontSize = 9.5.sp, fontWeight = FontWeight.Medium)

/** 曲线实际颜色：调用方没改默认色时按 style 给配色；改过则尊重调用方。 */
private fun ChartSeries.displayColor(): Color = when {
    color != PrimaryDefault -> color
    style == ChartSeriesStyle.REFERENCE -> RefAmber
    style == ChartSeriesStyle.COMPARE -> CompareSlate
    else -> PrimaryDefault
}

private fun ChartSeries.bandColor(): Color = when (style) {
    // 填充只做底色（保持克制），上下界靠虚线描边表达，窄带也能看清。
    ChartSeriesStyle.PRIMARY -> BandGray.copy(alpha = 0.16f)
    ChartSeriesStyle.REFERENCE -> displayColor().copy(alpha = 0.12f)
    ChartSeriesStyle.COMPARE -> displayColor().copy(alpha = 0.10f)
}

/** 置信带上下界虚线颜色：主曲线用中性灰，参考/对比用曲线色降饱和（低 alpha）。 */
private fun ChartSeries.bandEdgeColor(): Color = when (style) {
    ChartSeriesStyle.PRIMARY -> Color(0xFF9AA2AD)
    ChartSeriesStyle.REFERENCE -> displayColor().copy(alpha = 0.55f)
    ChartSeriesStyle.COMPARE -> displayColor().copy(alpha = 0.50f)
}

private data class PillRow(val text: String, val dot: Color?)

/**
 * 交互式频响图（Compose Canvas，无第三方图表库）。
 *
 * 契约（不得改签名）：
 *  - 横轴：对数频率 xMin..xMax；纵轴：线性 dB，按 100 Hz–10 kHz 主频段内的数据 ± ci 自适应（无数据退回全部频点），
 *    取 5 dB 整数倍、至少 24 dB 跨度、上下留 4 dB；超出纵轴的曲线/灰带裁剪到绘图区，读数胶囊仍显示真实值；
 *  - 每个 series：实线折线；style PRIMARY 最粗、REFERENCE 细、COMPARE 虚线；
 *    ci != null 时画淡填充带 + 上下界细虚线（窄带也能看到边界）；
 *  - 单指左右拖动：竖十字线 + 曲线上圆点 + 顶部读数浮层（频率、主曲线 dB ± ci，其他可见 series 逐行）；
 *  - 双指：捏合缩放 X（对数频率轴）+ 平移；双击复位；点图例可切换 series 显隐（图例由图表内部顶部绘制）；
 *  - shadeFrom != null 时，shadeFrom..xMax 区域淡琥珀底色 + 虚线边界 + shadeLabel；
 *  - 松手后保留读数；轻点图表内选择频点，再点同一频点/点图表外清除；竖直滑动不消费事件，交给页面滚动；
 *  - onSelect 在十字线移动/清除时回调。
 *
 * 视觉：浅色主题（白底卡片内），网格 #EDF0F3，坐标文字 #9AA2AD，读数浮层深色圆角胶囊白字。
 * 组件自身不画卡片背景与标题，由页面套 Card/标题。
 */
@Composable
fun ResponseChart(
    spec: ChartSpec,
    modifier: Modifier = Modifier,
    xMin: Double = 20.0,
    xMax: Double = 20000.0,
    shadeFrom: Double? = null,
    shadeLabel: String? = null,
    heightDp: Dp = 330.dp,
    onSelect: (ChartSelection?) -> Unit = {},
) {
    // 防呆：非法/颠倒的范围回退到 20 Hz–20 kHz。
    val safeXMin = if (xMin.isFinite() && xMin > 0.0) xMin else 20.0
    val safeXMax = if (xMax.isFinite() && xMax > safeXMin * 1.1) xMax else safeXMin * 1000.0

    val freq = spec.freq
    val hasData = freq.isNotEmpty() && spec.series.any { it.values.isNotEmpty() }

    // 隐藏的 series id（图例点按切换）。
    var hiddenIds by remember { mutableStateOf(emptySet<String>()) }
    // 当前可见 X 范围（对数刻度下的线性值，viewLo < viewHi）。
    var viewLo by remember { mutableStateOf(safeXMin) }
    var viewHi by remember { mutableStateOf(safeXMax) }
    // 选中的频点下标；null = 无十字线。
    var selected by remember { mutableStateOf<Int?>(null) }

    val yRange = remember(spec) { ChartMath.computeYRange(spec) }
    val xTicks = remember(viewLo, viewHi, safeXMin, safeXMax) {
        ChartMath.freqTicks(viewLo, viewHi, safeXMin, safeXMax)
    }

    val latestSpec by rememberUpdatedState(spec)
    val latestOnSelect by rememberUpdatedState(onSelect)

    fun buildSelection(index: Int?): ChartSelection? {
        val sp = latestSpec
        if (index == null || index !in sp.freq.indices || sp.freq.isEmpty()) return null
        val values = HashMap<String, Double>(sp.series.size)
        val cis = HashMap<String, Double?>(sp.series.size)
        for (s in sp.series) {
            values[s.id] = s.values.getOrNull(index) ?: Double.NaN
            cis[s.id] = s.ci?.getOrNull(index)?.takeIf { it.isFinite() }
        }
        return ChartSelection(index = index, freq = sp.freq[index], values = values, ci = cis)
    }

    // 频点表 / X 范围变化：复位缩放与选中（切左右耳、切 20–20k/20–40k 时回到全览）。
    LaunchedEffect(freq, safeXMin, safeXMax) {
        viewLo = safeXMin
        viewHi = safeXMax
        if (selected != null) {
            selected = null
            latestOnSelect(null)
        }
    }
    // 数据/曲线变化：保留选中下标；若越界则清除，否则用新数据重新回调一次（参考曲线显隐等）。
    LaunchedEffect(spec) {
        val sel = selected
        if (sel != null) {
            if (sel in spec.freq.indices) latestOnSelect(buildSelection(sel))
            else {
                selected = null
                latestOnSelect(null)
            }
        }
    }

    val textMeasurer = rememberTextMeasurer(cacheSize = 96)
    // 复用绘制缓冲，避免每帧分配大数组（点数 320，留足到 1024 防异常数据）。
    val scratch = remember { Array(4) { FloatArray(1024) } }

    if (!hasData) {
        Box(modifier.height(heightDp).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text("暂无数据", color = EmptyTextColor, fontSize = 13.sp)
        }
        return
    }

    Column(modifier = modifier.height(heightDp).fillMaxWidth()) {
        ChartLegend(
            spec = spec,
            hiddenIds = hiddenIds,
            onToggle = { id ->
                hiddenIds = if (id in hiddenIds) hiddenIds - id else hiddenIds + id
            },
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .pointerInput(safeXMin, safeXMax) {
                    val touchSlop = viewConfiguration.touchSlop
                    val doubleTapSlop = 48.dp.toPx()
                    val doubleTapTimeout = viewConfiguration.doubleTapTimeoutMillis
                    val minSpanLog = min(log10(2.0), log10(safeXMax / safeXMin))
                    val maxSpanLog = log10(safeXMax / safeXMin)
                    val minLogLo = log10(safeXMin)
                    val maxLogHi = log10(safeXMax)
                    var lastTapDownTime = 0L
                    var lastTapX = 0f
                    var lastTapY = 0f

                    fun emit(index: Int?) {
                        if (selected != index) {
                            selected = index
                            latestOnSelect(buildSelection(index))
                        }
                    }

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startX = down.position.x
                        val startY = down.position.y
                        val downTime = down.uptimeMillis
                        var tapX = startX
                        var tapY = startY

                        // mode: 0 未定 / 1 水平拖动 / 2 双指缩放平移
                        var mode = 0
                        var multi = false
                        var bail = false

                        // 双指基线
                        var pinchSpan0 = 1f
                        var pinchLogSpan0 = 0.0
                        var pinchAnchorLog = 0.0

                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }

                            if (pressed.isEmpty()) {
                                val last = event.changes.firstOrNull()
                                if (last != null) {
                                    tapX = last.position.x
                                    tapY = last.position.y
                                }
                                break
                            }

                            if (pressed.size >= 2) {
                                if (mode != 2) {
                                    // 第二根手指落下：进入缩放/平移；以当前双指中点为锚，锚点频率在缩放中保持贴住手指。
                                    multi = true
                                    mode = 2
                                    val a = pressed[0].position
                                    val b = pressed[1].position
                                    pinchSpan0 = hypot(
                                        (b.x - a.x).toDouble(),
                                        (b.y - a.y).toDouble(),
                                    ).toFloat().coerceAtLeast(1f)
                                    pinchLogSpan0 = log10(viewHi / viewLo)
                                    val rect = ChartMath.plotRect(size.width.toFloat(), size.height.toFloat(), this)
                                    val cx = (a.x + b.x) / 2f
                                    val frac = ((cx - rect.left) / rect.width).coerceIn(0f, 1f)
                                    pinchAnchorLog = log10(viewLo) + frac * pinchLogSpan0
                                }
                                val a = pressed[0].position
                                val b = pressed[1].position
                                val span = hypot(
                                    (b.x - a.x).toDouble(),
                                    (b.y - a.y).toDouble(),
                                ).toFloat().coerceAtLeast(1f)
                                val cx = (a.x + b.x) / 2f
                                val rect = ChartMath.plotRect(size.width.toFloat(), size.height.toFloat(), this)
                                val frac = ((cx - rect.left) / rect.width).coerceIn(0f, 1f)
                                val newSpan = (pinchLogSpan0 * (pinchSpan0 / span)).coerceIn(minSpanLog, maxSpanLog)
                                if (newSpan >= maxSpanLog - 1e-6) {
                                    viewLo = safeXMin
                                    viewHi = safeXMax
                                } else {
                                    val loLimit = minLogLo
                                    val hiLimit = max(loLimit, maxLogHi - newSpan)
                                    val newLo = (pinchAnchorLog - frac * newSpan).coerceIn(loLimit, hiLimit)
                                    viewLo = 10.0.pow(newLo)
                                    viewHi = 10.0.pow(newLo + newSpan)
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                                continue
                            }

                            if (mode == 2) {
                                // 双指变单指：忽略余下手指直到全部抬起，避免缩放后突然跳十字线。
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                                continue
                            }

                            val c = pressed[0]
                            val x = c.position.x
                            val y = c.position.y
                            tapX = x
                            tapY = y

                            if (mode == 0) {
                                val dx = x - startX
                                val dy = y - startY
                                if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                                    if (abs(dx) > abs(dy)) {
                                        mode = 1
                                    } else {
                                        // 竖直滑动：不消费任何事件，交还父级滚动。
                                        bail = true
                                        break
                                    }
                                }
                            }
                            if (mode == 1) {
                                c.consume()
                                val rect = ChartMath.plotRect(size.width.toFloat(), size.height.toFloat(), this)
                                val sp = latestSpec
                                if (sp.freq.isNotEmpty()) {
                                    val clampedX = x.coerceIn(rect.left, rect.right)
                                    val target = ChartMath.xToFreq(clampedX, viewLo, viewHi, rect.left, rect.width)
                                    val idx = ChartMath.nearestIndex(sp.freq, target)
                                    emit(idx)
                                }
                            }
                        }

                        if (bail || multi || mode != 0) {
                            // 滚动/缩放后不把抬起当成轻点，避免误触发双击复位。
                            lastTapDownTime = 0L
                            return@awaitEachGesture
                        }

                        // ---- 轻点 / 双击 ----
                        val rect = ChartMath.plotRect(size.width.toFloat(), size.height.toFloat(), this)
                        val isDouble = downTime - lastTapDownTime in 0..doubleTapTimeout &&
                            hypot((tapX - lastTapX).toDouble(), (tapY - lastTapY).toDouble()) <= doubleTapSlop
                        if (isDouble) {
                            // 双击复位：回到全览并清除读数。
                            lastTapDownTime = 0L
                            viewLo = safeXMin
                            viewHi = safeXMax
                            emit(null)
                        } else {
                            lastTapDownTime = downTime
                            lastTapX = startX
                            lastTapY = startY
                            val pad = 8.dp.toPx()
                            val inPlot = tapX >= rect.left - pad && tapX <= rect.right + pad &&
                                tapY >= rect.top - pad && tapY <= rect.bottom + pad
                            val sp = latestSpec
                            if (inPlot && sp.freq.isNotEmpty()) {
                                val clampedX = tapX.coerceIn(rect.left, rect.right)
                                val target = ChartMath.xToFreq(clampedX, viewLo, viewHi, rect.left, rect.width)
                                val idx = ChartMath.nearestIndex(sp.freq, target)
                                // 点已选中频点附近 = 清除；否则选中。
                                val current = selected
                                if (current != null && current == idx) {
                                    emit(null)
                                } else {
                                    emit(idx)
                                }
                            } else {
                                emit(null)
                            }
                        }
                    }
                },
        ) {
            val rect = ChartMath.plotRect(size.width, size.height, this)
            val plotW = rect.width
            val plotH = rect.height
            val yLo = yRange.yLo
            val yHi = yRange.yHi
            val ySpan = (yHi - yLo).coerceAtLeast(1e-9)
            val logLo = log10(viewLo)
            val logViewSpan = (log10(viewHi) - logLo).coerceAtLeast(1e-9)

            fun xAt(f: Double): Float =
                rect.left + (((log10(f) - logLo) / logViewSpan) * plotW).toFloat()

            fun yAt(v: Double): Float =
                rect.bottom - (((v - yLo) / ySpan) * plotH).toFloat()

            val gridW = 0.75.dp.toPx()
            val hairW = 1.dp.toPx()
            val unit = spec.unit.ifBlank { "dB" }
            val visibleSeries = spec.series.filter { it.id !in hiddenIds }

            // ---- 1. 网格 ----
            for (t in yRange.ticks) {
                val y = yAt(t)
                if (y < rect.top - 0.5f || y > rect.bottom + 0.5f) continue
                drawLine(GridColor, Offset(rect.left, y), Offset(rect.right, y), strokeWidth = gridW)
            }
            for (f in xTicks) {
                val x = xAt(f)
                if (x < rect.left - 0.5f || x > rect.right + 0.5f) continue
                drawLine(GridColor, Offset(x, rect.top), Offset(x, rect.bottom), strokeWidth = gridW)
            }

            // ---- 2. 10k 参考区遮罩（淡琥珀底 + 虚线边界 + 标签）----
            if (shadeFrom != null && shadeFrom.isFinite() && shadeFrom > 0.0 && shadeFrom < safeXMax && shadeFrom <= viewHi) {
                val boundaryX = if (shadeFrom <= viewLo) rect.left else xAt(shadeFrom)
                if (boundaryX < rect.right) {
                    drawRect(
                        color = RefAmber.copy(alpha = 0.07f),
                        topLeft = Offset(boundaryX, rect.top),
                        size = Size(rect.right - boundaryX, plotH),
                    )
                }
                if (shadeFrom in viewLo..viewHi) {
                    drawLine(
                        color = RefAmber.copy(alpha = 0.55f),
                        start = Offset(xAt(shadeFrom), rect.top),
                        end = Offset(xAt(shadeFrom), rect.bottom),
                        strokeWidth = hairW,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()), 0f),
                    )
                }
                val label = shadeLabel
                if (!label.isNullOrBlank()) {
                    val lay = textMeasurer.measure(
                        AnnotatedString(label),
                        style = ShadeLabelStyle,
                        maxLines = 1,
                        softWrap = false,
                    )
                    val lx = (rect.right - 4.dp.toPx() - lay.size.width)
                        .coerceAtLeast(max(boundaryX + 3.dp.toPx(), rect.left + 3.dp.toPx()))
                    drawText(lay, topLeft = Offset(lx, rect.top + 5.dp.toPx()))
                }
            }

            // ---- 3. 灰带 + 曲线（裁剪到绘图区）----
            clipRect(rect.left, rect.top, rect.right, rect.bottom) {
                // 3a. 置信带：先画全部灰带，再画全部曲线，避免参考线被主曲线灰带盖住。
                for (s in visibleSeries) {
                    val ci = s.ci ?: continue
                    val n0 = min(freq.size, min(s.values.size, ci.size))
                    if (n0 < 2) continue
                    val ax = scratch[0]
                    val ay = scratch[1]
                    val bx = scratch[2]
                    val by = scratch[3]
                    var n = 0
                    for (i in 0 until n0) {
                        val f = freq[i]
                        val v = s.values[i]
                        val c = ci[i]
                        if (!f.isFinite() || f <= 0.0 || !v.isFinite() || !c.isFinite()) continue
                        val x = xAt(f)
                        if (x < rect.left - plotW || x > rect.right + plotW) continue
                        if (n >= ax.size) break
                        ax[n] = x
                        ay[n] = yAt(v + c)
                        bx[n] = x
                        by[n] = yAt(v - c)
                        n++
                    }
                    if (n >= 2) {
                        // 上界、下界各一条平滑路径：既用于闭合填充，也用于虚线描边。
                        val upper = Path()
                        appendSmooth(upper, ax, ay, n, reverse = false, moveFirst = true)
                        val lower = Path()
                        appendSmooth(lower, bx, by, n, reverse = false, moveFirst = true)
                        val fill = Path()
                        fill.addPath(upper)
                        fill.lineTo(bx[n - 1], by[n - 1])
                        appendSmooth(fill, bx, by, n, reverse = true, moveFirst = false)
                        fill.close()
                        drawPath(fill, color = s.bandColor())

                        // 上下界细虚线（约 1dp ≈ 3px）：置信带只有 ±0.1~0.9 dB 时也能看到边界。
                        val edge = s.bandEdgeColor()
                        val edgeStroke = Stroke(
                            width = 1.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()), 0f),
                        )
                        drawPath(upper, color = edge, style = edgeStroke)
                        drawPath(lower, color = edge, style = edgeStroke)
                    }
                }

                // 3b. 折线
                for (s in visibleSeries) {
                    val n0 = min(freq.size, s.values.size)
                    if (n0 == 0) continue
                    // 只取可见范围左右各留一点余量的点（对数坐标下数据升序）。
                    var start = 0
                    while (start < n0 && !(freq[start].isFinite() && freq[start] >= viewLo * 0.6)) start++
                    var end = n0 - 1
                    while (end >= start && !(freq[end].isFinite() && freq[end] <= viewHi * 1.6)) end--
                    if (end < start) continue

                    val sx = scratch[0]
                    val sy = scratch[1]
                    val color = s.displayColor()
                    val strokeW = when (s.style) {
                        ChartSeriesStyle.PRIMARY -> 2.2.dp.toPx()
                        else -> 1.6.dp.toPx()
                    }
                    val effect = if (s.style == ChartSeriesStyle.COMPARE) {
                        PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 5.dp.toPx()), 0f)
                    } else {
                        null
                    }
                    var i = start
                    while (i <= end) {
                        var n = 0
                        while (i <= end) {
                            val f = freq[i]
                            val v = s.values[i]
                            if (!f.isFinite() || f <= 0.0 || !v.isFinite()) break
                            if (n >= sx.size) break
                            sx[n] = xAt(f)
                            sy[n] = yAt(v)
                            n++
                            i++
                        }
                        if (n > 0) {
                            val p = Path()
                            appendSmooth(p, sx, sy, n, reverse = false, moveFirst = true)
                            drawPath(
                                path = p,
                                color = color,
                                style = Stroke(
                                    width = strokeW,
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                    pathEffect = effect,
                                ),
                            )
                        }
                        i++
                    }
                }

                // ---- 4. 十字线、选中点、读数胶囊 ----
                val sel = selected
                if (sel != null && sel in freq.indices) {
                    val sf = freq[sel]
                    if (sf.isFinite() && sf >= viewLo * 0.999 && sf <= viewHi * 1.001) {
                        val cx = xAt(sf)
                        drawLine(
                            color = CrosshairColor,
                            start = Offset(cx, rect.top),
                            end = Offset(cx, rect.bottom),
                            strokeWidth = hairW,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()), 0f),
                        )

                        val primarySeries = visibleSeries.firstOrNull { it.style == ChartSeriesStyle.PRIMARY }
                            ?: visibleSeries.firstOrNull()

                        // 选中点：白底 + 曲线色描边圆环
                        for (s in visibleSeries) {
                            val v = s.values.getOrNull(sel) ?: continue
                            if (!v.isFinite()) continue
                            val y = yAt(v)
                            if (y < rect.top - 2f || y > rect.bottom + 2f) continue
                            val color = s.displayColor()
                            val isPrimary = s.style == ChartSeriesStyle.PRIMARY
                            val r = if (isPrimary) 5.dp.toPx() else 3.6.dp.toPx()
                            val sw = if (isPrimary) 2.2.dp.toPx() else 1.8.dp.toPx()
                            drawCircle(Color.White, radius = r, center = Offset(cx, y))
                            drawCircle(color, radius = r, center = Offset(cx, y), style = Stroke(width = sw))
                        }

                        // 读数胶囊内容
                        val freqText = ChartMath.fmtFreqReadout(sf)
                        val rows = ArrayList<PillRow>(visibleSeries.size)
                        val primaryValue = primarySeries?.values?.getOrNull(sel)?.takeIf { it.isFinite() }
                        if (primarySeries != null && primaryValue != null) {
                            val sb = StringBuilder()
                            sb.append(freqText).append("  ").append(ChartMath.fmtDbSigned(primaryValue)).append(' ').append(unit)
                            val ci = primarySeries.ci?.getOrNull(sel)?.takeIf { it.isFinite() && it >= 0.0 }
                            if (ci != null) sb.append("  ").append(ChartMath.fmtCi(ci))
                            rows.add(PillRow(sb.toString(), null))
                        } else {
                            rows.add(PillRow(freqText, null))
                        }
                        for (s in visibleSeries) {
                            if (s === primarySeries) continue
                            val v = s.values.getOrNull(sel) ?: continue
                            if (!v.isFinite()) continue
                            val sb = StringBuilder()
                            sb.append(s.label).append("  ").append(ChartMath.fmtDbSigned(v)).append(' ').append(unit)
                            val ci = s.ci?.getOrNull(sel)?.takeIf { it.isFinite() && it >= 0.0 }
                            if (ci != null) sb.append("  ").append(ChartMath.fmtCi(ci))
                            rows.add(PillRow(sb.toString(), s.displayColor()))
                        }

                        val padH = 10.dp.toPx()
                        val padV = 6.dp.toPx()
                        val gap = 2.dp.toPx()
                        val dotSpace = 11.dp.toPx()
                        val maxTextW = (plotW - 8.dp.toPx() - padH * 2f - dotSpace).toInt().coerceAtLeast(24)
                        val constraints = Constraints(maxWidth = maxTextW)
                        val titleLayout = textMeasurer.measure(
                            AnnotatedString(rows[0].text),
                            style = PillTitleStyle,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            constraints = constraints,
                        )
                        val extra = ArrayList<Pair<PillRow, androidx.compose.ui.text.TextLayoutResult>>(rows.size - 1)
                        for (ri in 1 until rows.size) {
                            val r = rows[ri]
                            val lay = textMeasurer.measure(
                                AnnotatedString(r.text),
                                style = PillSubStyle,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                constraints = constraints,
                            )
                            extra.add(r to lay)
                        }
                        var contentW = titleLayout.size.width.toFloat()
                        var contentH = titleLayout.size.height.toFloat()
                        for ((r, lay) in extra) {
                            val w = (if (r.dot != null) dotSpace else 0f) + lay.size.width
                            if (w > contentW) contentW = w
                            contentH += gap + lay.size.height
                        }
                        val pillW = contentW + padH * 2f
                        val pillH = contentH + padV * 2f

                        val topY = rect.top + 5.dp.toPx()
                        val bottomY = rect.bottom - pillH - 5.dp.toPx()
                        val anchorY = primaryValue?.let { yAt(it) }
                        // 选中点在顶部会被胶囊挡住时，胶囊改放绘图区底部。
                        val preferBottom = anchorY != null && anchorY < topY + pillH + 16.dp.toPx()
                        val pillYMin = rect.top + 2.dp.toPx()
                        val pillYMax = max(pillYMin, rect.bottom - pillH - 2.dp.toPx())
                        val pillY = (if (preferBottom) bottomY else topY).coerceIn(pillYMin, pillYMax)
                        val pillXMin = rect.left + 2.dp.toPx()
                        val pillXMax = max(pillXMin, rect.right - pillW - 2.dp.toPx())
                        val pillX = (cx - pillW / 2f).coerceIn(pillXMin, pillXMax)

                        drawRoundRect(
                            color = PillBg.copy(alpha = 0.97f),
                            topLeft = Offset(pillX, pillY),
                            size = Size(pillW, pillH),
                            cornerRadius = CornerRadius(9.dp.toPx(), 9.dp.toPx()),
                        )
                        var ty = pillY + padV
                        drawText(titleLayout, topLeft = Offset(pillX + padH, ty))
                        ty += titleLayout.size.height
                        for ((r, lay) in extra) {
                            ty += gap
                            val dot = r.dot
                            val textX = if (dot != null) {
                                drawCircle(
                                    color = dot,
                                    radius = 2.6.dp.toPx(),
                                    center = Offset(pillX + padH + 3.dp.toPx(), ty + lay.size.height / 2f),
                                )
                                pillX + padH + dotSpace
                            } else {
                                pillX + padH
                            }
                            drawText(lay, topLeft = Offset(textX, ty))
                            ty += lay.size.height
                        }
                    }
                }
            }

            // ---- 5. 坐标文字（绘图区外，不裁剪）----
            for (t in yRange.ticks) {
                val lay = textMeasurer.measure(
                    AnnotatedString(ChartMath.fmtDbAxis(t)),
                    style = TickStyle,
                    maxLines = 1,
                    softWrap = false,
                )
                val y = (yAt(t) - lay.size.height / 2f).coerceIn(0f, max(0f, size.height - lay.size.height))
                drawText(
                    lay,
                    topLeft = Offset(max(1.dp.toPx(), rect.left - 6.dp.toPx() - lay.size.width), y),
                )
            }
            run {
                val lay = textMeasurer.measure(
                    AnnotatedString("dB"),
                    style = TickStyle,
                    maxLines = 1,
                    softWrap = false,
                )
                drawText(
                    lay,
                    topLeft = Offset(max(1.dp.toPx(), rect.left - 6.dp.toPx() - lay.size.width), 1.dp.toPx()),
                )
            }
            for (f in xTicks) {
                val lay = textMeasurer.measure(
                    AnnotatedString(ChartMath.fmtFreqAxis(f)),
                    style = TickStyle,
                    maxLines = 1,
                    softWrap = false,
                )
                val xMinPx = 2.dp.toPx()
                val xMaxPx = max(xMinPx, size.width - lay.size.width - 2.dp.toPx())
                val x = (xAt(f) - lay.size.width / 2f).coerceIn(xMinPx, xMaxPx)
                drawText(lay, topLeft = Offset(x, rect.bottom + 7.dp.toPx()))
            }
        }
    }
}

/** 图例：顶部一行，点按显隐；有置信带时追加一个不可点的「95% 置信带」灰块提示。 */
@Composable
private fun ChartLegend(
    spec: ChartSpec,
    hiddenIds: Set<String>,
    onToggle: (String) -> Unit,
) {
    val scroll = rememberScrollState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp)
            .padding(horizontal = 2.dp)
            .horizontalScroll(scroll),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        for (s in spec.series) {
            val hidden = s.id in hiddenIds
            val color = s.displayColor()
            val interaction = remember(s.id) { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                    ) { onToggle(s.id) }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .then(
                            if (hidden) {
                                Modifier.border(1.2.dp, Color(0xFFB9C0C8), CircleShape)
                            } else {
                                Modifier.background(color, CircleShape)
                            },
                        ),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = s.label,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (hidden) LegendHiddenColor else LegendTextColor,
                    textDecoration = if (hidden) TextDecoration.LineThrough else null,
                    maxLines = 1,
                )
            }
        }
        if (spec.series.any { it.ci != null }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(width = 16.dp, height = 9.dp)
                        .background(Color(0xFFD3D9E0), RoundedCornerShape(2.dp)),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "95% 置信带",
                    fontSize = 12.sp,
                    color = Color(0xFF8A929C),
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * 用 Catmull-Rom 样条把点列拼成平滑三次贝塞尔路径。
 * reverse=true 时从末尾往开头走（画置信带下界用）；moveFirst=false 时从当前路径点继续。
 */
private fun appendSmooth(
    path: Path,
    xs: FloatArray,
    ys: FloatArray,
    n: Int,
    reverse: Boolean,
    moveFirst: Boolean,
) {
    if (n <= 0) return
    fun xi(k: Int): Int = if (reverse) n - 1 - k else k
    val x0 = xs[xi(0)]
    val y0 = ys[xi(0)]
    if (moveFirst) path.moveTo(x0, y0) else path.lineTo(x0, y0)
    if (n == 1) {
        // 单点也画出一个小圆点（配合圆头描边）。
        path.lineTo(x0 + 0.01f, y0)
        return
    }
    for (k in 0 until n - 1) {
        val iPrev = xi(max(0, k - 1))
        val iCur = xi(k)
        val iNext = xi(k + 1)
        val iNext2 = xi(min(n - 1, k + 2))
        val xPrev = xs[iPrev]
        val yPrev = ys[iPrev]
        val xCur = xs[iCur]
        val yCur = ys[iCur]
        val xNext = xs[iNext]
        val yNext = ys[iNext]
        val xNext2 = xs[iNext2]
        val yNext2 = ys[iNext2]
        val c1x = xCur + (xNext - xPrev) / 6f
        val c1y = yCur + (yNext - yPrev) / 6f
        val c2x = xNext - (xNext2 - xCur) / 6f
        val c2y = yNext - (yNext2 - yCur) / 6f
        path.cubicTo(c1x, c1y, c2x, c2y, xNext, yNext)
    }
}
