package io.github.gongkddz.freqdiary.ui

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** 纵轴范围（dB）与刻度。 */
internal data class ChartYRange(
    val yLo: Double,
    val yHi: Double,
    val step: Double,
    val ticks: List<Double>,
)

/**
 * 频响图的纯计算工具：对数频率映射、刻度生成、纵轴自适应、格式化。
 * 不持有 Compose 状态，绘制与手势共用，保证两者坐标一致。
 */
internal object ChartMath {
    const val MIN_SPAN_DB = 24.0
    const val PAD_DB = 4.0
    const val MIN_VISIBLE_OCTAVES = 1.0

    // 绘图区边距（dp）：左侧留给 dB 刻度文字，顶部留给 "dB"，底部留给频率文字，右侧留一点呼吸。
    const val LEFT_DP = 34f
    const val RIGHT_DP = 10f
    const val TOP_DP = 24f
    const val BOTTOM_DP = 22f

    /** 绘图矩形（Canvas 局部坐标）。手势与 Canvas 都调用它。 */
    fun plotRect(widthPx: Float, heightPx: Float, density: Density): Rect {
        return with(density) {
            val left = LEFT_DP.dp.toPx().coerceAtMost(widthPx * 0.35f)
            val right = (widthPx - RIGHT_DP.dp.toPx()).coerceAtLeast(left + 10f)
            val top = TOP_DP.dp.toPx().coerceAtMost(heightPx * 0.32f)
            val bottom = (heightPx - BOTTOM_DP.dp.toPx()).coerceAtLeast(top + 10f)
            Rect(left, top, right, bottom)
        }
    }

    /** 纵轴自适应用的主频段：只按 100 Hz–10 kHz 内的数据定纵轴，避免低频/10k 以上陡降把主频段压扁。 */
    const val PRIMARY_BAND_LO = 100.0
    const val PRIMARY_BAND_HI = 10000.0

    /**
     * 纵轴自适应：先只用 100 Hz–10 kHz 主频段内所有 series 的 v±ci 极值；
     * 若主频段没有有限数据，退回全部频点；仍无数据时用 spec.yMin/yMax 兜底。
     * 上下各留 4 dB，取 5 dB 整数倍，至少 24 dB 跨度。超出的曲线由绘制层裁剪到绘图区。
     */
    fun computeYRange(spec: ChartSpec): ChartYRange {
        var lo = Double.POSITIVE_INFINITY
        var hi = Double.NEGATIVE_INFINITY
        fun scan(useBand: Boolean) {
            for (s in spec.series) {
                val n = min(spec.freq.size, s.values.size)
                for (i in 0 until n) {
                    if (useBand) {
                        val f = spec.freq[i]
                        if (!f.isFinite() || f < PRIMARY_BAND_LO || f > PRIMARY_BAND_HI) continue
                    }
                    val v = s.values[i]
                    if (!v.isFinite()) continue
                    val c = s.ci?.getOrNull(i)?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
                    lo = min(lo, v - c)
                    hi = max(hi, v + c)
                }
            }
        }
        scan(useBand = true)
        if (!lo.isFinite() || !hi.isFinite()) scan(useBand = false)
        if (!lo.isFinite() || !hi.isFinite()) {
            var dlo = spec.yMin
            var dhi = spec.yMax
            if (!dlo.isFinite() || !dhi.isFinite() || dhi <= dlo) {
                dlo = -24.0
                dhi = 12.0
            }
            lo = dlo
            hi = dhi
        } else {
            lo -= PAD_DB
            hi += PAD_DB
        }
        var yLo = floor(lo / 5.0) * 5.0
        var yHi = ceil(hi / 5.0) * 5.0
        if (yHi - yLo < MIN_SPAN_DB) {
            val center = (yLo + yHi) / 2.0
            val half = MIN_SPAN_DB / 2.0
            yLo = floor((center - half) / 5.0) * 5.0
            yHi = ceil((center + half) / 5.0) * 5.0
        }
        val span = yHi - yLo
        val step = when {
            span <= 25.0 + 1e-9 -> 5.0
            span <= 60.0 -> 10.0
            span <= 110.0 -> 20.0
            span <= 210.0 -> 25.0
            else -> 50.0
        }
        val ticks = ArrayList<Double>()
        var t = ceil(yLo / step - 1e-9) * step
        while (t <= yHi + 1e-9) {
            ticks.add(t)
            t += step
        }
        return ChartYRange(yLo, yHi, step, ticks)
    }

    /**
     * 对数 X 轴刻度：固定倍率 1/2/5（=20/50/100/200/500/1k/2k/5k/10k/20k），
     * xMax 到 40k 时补 40k；放大后自动改用更细的倍率，避免只剩两三个标签。
     */
    fun freqTicks(viewLo: Double, viewHi: Double, xMin: Double, xMax: Double): List<Double> {
        val lo = max(viewLo, xMin)
        val hi = min(viewHi, xMax)
        if (!(hi > lo) || lo <= 0.0 || !lo.isFinite() || !hi.isFinite()) return emptyList()
        val decades = log10(hi / lo)
        val mults: DoubleArray = when {
            decades >= 1.35 -> doubleArrayOf(1.0, 2.0, 5.0)
            decades >= 0.65 -> doubleArrayOf(1.0, 1.5, 2.0, 3.0, 5.0, 7.0)
            else -> doubleArrayOf(1.0, 1.25, 1.5, 2.0, 2.5, 3.0, 4.0, 5.0, 6.0, 8.0)
        }
        val out = ArrayList<Double>(12)
        val d0 = floor(log10(lo)).toInt() - 1
        val d1 = ceil(log10(hi)).toInt() + 1
        for (d in d0..d1) {
            val base = 10.0.pow(d)
            for (m in mults) {
                val f = base * m
                if (f >= lo * 0.999 && f <= hi * 1.001) out.add(f)
            }
        }
        // 40k 档：粗刻度里没有 4 的倍率，单独补上。
        if (xMax >= 39999.0 && hi >= 39999.0 && out.none { abs(it - 40000.0) < 1.0 }) {
            out.add(40000.0)
        }
        out.sort()
        return out
    }

    fun freqToX(f: Double, viewLo: Double, viewHi: Double, left: Float, width: Float): Float {
        val l0 = log10(viewLo)
        val span = (log10(viewHi) - l0).coerceAtLeast(1e-9)
        return left + (((log10(f) - l0) / span) * width).toFloat()
    }

    fun xToFreq(x: Float, viewLo: Double, viewHi: Double, left: Float, width: Float): Double {
        if (width <= 0f) return viewLo
        val frac = ((x - left) / width).toDouble().coerceIn(0.0, 1.0)
        val l0 = log10(viewLo)
        return 10.0.pow(l0 + frac * (log10(viewHi) - l0))
    }

    /** 在升序频点表中找最接近 target 的下标；空表返回 -1。 */
    fun nearestIndex(freq: List<Double>, target: Double): Int {
        val n = freq.size
        if (n == 0) return -1
        if (!target.isFinite()) return 0
        var lo = 0
        var hi = n - 1
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (freq[mid] < target) lo = mid + 1 else hi = mid
        }
        if (lo > 0) {
            val dPrev = abs(freq[lo - 1] - target)
            val dCur = abs(freq[lo] - target)
            if (dPrev <= dCur) return lo - 1
        }
        return lo
    }

    /** 轴刻度文字：20 / 50 / 200 / 1k / 2k / 20k / 40k；细刻度 1.5k、1.25k。 */
    fun fmtFreqAxis(f: Double): String {
        if (!f.isFinite() || f <= 0.0) return ""
        return if (f >= 1000.0) {
            val k = f / 1000.0
            if (abs(k - k.roundToInt()) < 1e-6) "${k.roundToInt()}k" else trimZeros(String.format(Locale.US, "%.2f", k)) + "k"
        } else {
            if (abs(f - f.roundToInt()) < 1e-6) "${f.roundToInt()}" else trimZeros(String.format(Locale.US, "%.2f", f))
        }
    }

    /** 读数胶囊里的频率：1.2 kHz / 20 kHz / 860 Hz。 */
    fun fmtFreqReadout(f: Double): String {
        if (!f.isFinite() || f <= 0.0) return "--"
        return if (f >= 1000.0) {
            val k = f / 1000.0
            if (k >= 10.0) "${k.roundToInt()} kHz" else trimZeros(String.format(Locale.US, "%.1f", k)) + " kHz"
        } else if (f >= 100.0) {
            "${f.roundToInt()} Hz"
        } else {
            trimZeros(String.format(Locale.US, "%.1f", f)) + " Hz"
        }
    }

    /** 带符号 dB：+0.7 / -0.2 / 0.0。 */
    fun fmtDbSigned(v: Double): String {
        if (!v.isFinite()) return "--"
        val r = (v * 10.0).roundToInt() / 10.0
        if (r == 0.0) return "0.0"
        return String.format(Locale.US, "%+.1f", r)
    }

    /** 置信半宽：±0.8。 */
    fun fmtCi(ci: Double): String {
        if (!ci.isFinite() || ci < 0.0) return ""
        val r = (ci * 10.0).roundToInt() / 10.0
        return "±" + String.format(Locale.US, "%.1f", r)
    }

    /** Y 轴刻度文字：+10 / 0 / -10。 */
    fun fmtDbAxis(v: Double): String {
        val r = v.roundToInt()
        return when {
            r > 0 -> "+$r"
            r < 0 -> "$r"
            else -> "0"
        }
    }

    private fun trimZeros(s: String): String =
        if (s.contains('.')) s.trimEnd('0').trimEnd('.') else s
}
