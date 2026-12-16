package io.github.gongkddz.freqdiary.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** 曲线样式：主曲线（粗）、参考（细琥珀）、对比/差值（细虚线）。 */
enum class ChartSeriesStyle { PRIMARY, REFERENCE, COMPARE }

@Immutable
data class ChartSeries(
    val id: String,
    val label: String,
    /** 与 ChartSpec.freq 等长的 dB 值。 */
    val values: List<Double>,
    /** 与 values 等长的 95% 置信半宽；null 表示不画灰带。 */
    val ci: List<Double>? = null,
    val color: Color = Color(0xFF0B6F64),
    val style: ChartSeriesStyle = ChartSeriesStyle.PRIMARY,
)

@Immutable
data class ChartSpec(
    val freq: List<Double>,
    val series: List<ChartSeries>,
    val yMin: Double = -24.0,
    val yMax: Double = 12.0,
    val unit: String = "dB",
)

/** 图表选中频点（供页面可选使用；图表自身会画读数浮层）。 */
data class ChartSelection(
    val index: Int,
    val freq: Double,
    val values: Map<String, Double>,
    val ci: Map<String, Double?>,
)
