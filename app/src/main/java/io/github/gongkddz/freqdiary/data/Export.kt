package io.github.gongkddz.freqdiary.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import io.github.gongkddz.freqdiary.core.Measurement
import io.github.gongkddz.freqdiary.core.Project
import io.github.gongkddz.freqdiary.core.Side
import io.github.gongkddz.freqdiary.core.ViewSide
import io.github.gongkddz.freqdiary.core.fmtDateTime
import io.github.gongkddz.freqdiary.core.fmtDateTimeFull
import io.github.gongkddz.freqdiary.core.fmtFreq
import io.github.gongkddz.freqdiary.ui.ChartMode
import io.github.gongkddz.freqdiary.ui.ChartStats
import io.github.gongkddz.freqdiary.ui.ChartUi
import java.util.Locale
import kotlin.math.log10
import kotlin.math.roundToInt

/** CSV 与 PNG 导出（不依赖外部库）。 */
object Export {

    private fun num(v: Double?): String = when {
        v == null || v.isNaN() || v.isInfinite() -> ""
        else -> String.format(Locale.US, "%.3f", v)
    }

    fun csv(
        project: Project,
        all: List<Measurement>,
        side: ViewSide,
        chart: ChartUi,
        chartSide: ViewSide,
    ): String {
        val sb = StringBuilder()
        sb.appendLine("# bt-fr-meter 频响测量导出")
        sb.appendLine("# project: ${project.name} ${project.brand} ${project.model}".trim())
        sb.appendLine("# side: ${side.label}")
        sb.appendLine("# generated: ${fmtDateTimeFull(System.currentTimeMillis())}")
        sb.appendLine("# mode: ${if (chartSide == ViewSide.OVERALL) "overall" else "single-side"}")
        sb.appendLine("# note: 未校准相对曲线，dB re 1 kHz；ci95 为 95% 置信半宽，仅反映重复测量误差，不含系统误差")
        sb.appendLine("# measurements: ${chart.stats.measurementCount} 次测量 / ${chart.stats.sweepCount} 次扫频")
        // 元数据：选中的测量（按时间）
        sb.appendLine("# columns: freq_hz,mean_db,ci95_db,snr_db,reference_db,reference_ci95_db,diff_db,diff_ci95_db")
        val n = chart.freq.size
        for (i in 0 until n) {
            val f = chart.freq[i]
            sb.append(fmtNum(f, 3)).append(',')
            sb.append(num(chart.mean.getOrNull(i))).append(',')
            sb.append(num(chart.ci95.getOrNull(i))).append(',')
            sb.append(num(chart.snrDb.getOrNull(i))).append(',')
            sb.append(num(chart.referenceDb?.getOrNull(i))).append(',')
            sb.append(num(chart.referenceCi95?.getOrNull(i))).append(',')
            sb.append(num(chart.diffDb?.getOrNull(i))).append(',')
            sb.append(num(chart.diffCi95?.getOrNull(i)))
            sb.appendLine()
        }
        return sb.toString()
    }

    private fun fmtNum(v: Double, digits: Int): String = String.format(Locale.US, "%.${digits}f", v)

    /**
     * 生成一张浅色风格频响图 PNG（1080 x 980）。
     * 只画当前选中的聚合曲线 + 参考 + 灰带；用于分享/归档。
     */
    fun png(
        context: Context,
        project: Project,
        side: ViewSide,
        chart: ChartUi,
        chartSide: ViewSide,
        mode: ChartMode,
    ): Bitmap {
        val W = 1080
        val H = 980
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        cv.drawColor(Color.parseColor("#F3F5F7"))
        val ink = Color.parseColor("#14181F")
        val sub = Color.parseColor("#7B8390")
        val faint = Color.parseColor("#9AA2AD")
        val accent = Color.parseColor("#0B6F64")
        val amber = Color.parseColor("#C77A2A")
        val grid = Color.parseColor("#EDF0F3")
        val white = Color.WHITE

        fun paint(color: Int, size: Float, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT): Paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                textSize = size
                textAlign = align
                typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
            }

        // card
        val card = RectF(36f, 36f, W - 36f, H - 36f)
        cv.drawRoundRect(card, 36f, 36f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = white })

        cv.drawText(project.name, 80f, 112f, paint(ink, 44f, true))
        val subTitle = "${side.label} · ${fmtDateTime(System.currentTimeMillis())} · 未校准相对曲线"
        cv.drawText(subTitle, 80f, 158f, paint(sub, 25f))

        val plotL = 128f
        val plotR = W - 80f
        val plotT = 250f
        val plotB = 760f

        // 频率 / dB 范围
        val xMin = 20.0
        val xMax = chart.coverageMaxFreq.coerceAtLeast(20000.0)
        val yMin = chart.yMinForExport()
        val yMax = chart.yMaxForExport()
        fun mx(f: Double): Float = (plotL + (log10(f / xMin) / log10(xMax / xMin)) * (plotR - plotL)).toFloat()
        fun my(db: Double): Float = (plotB - ((db - yMin) / (yMax - yMin)) * (plotB - plotT)).toFloat()

        // 网格
        val gridPaint = paint(grid, 1f)
        gridPaint.strokeWidth = 2.5f
        val yStep = 10.0
        var yv = yMin
        while (yv <= yMax + 0.001) {
            cv.drawLine(plotL, my(yv), plotR, my(yv), gridPaint)
            val label = if (yv > 0) "+${yv.roundToInt()}" else yv.roundToInt().toString()
            cv.drawText(label, plotL - 16f, my(yv) + 8f, paint(faint, 22f, align = Paint.Align.RIGHT))
            yv += yStep
        }
        val ticks = listOf(20.0, 50.0, 100.0, 200.0, 500.0, 1000.0, 2000.0, 5000.0, 10000.0, 20000.0).filter { it <= xMax }
        for (f in ticks) {
            val x = mx(f)
            cv.drawLine(x, plotT, x, plotB, gridPaint)
            val label = fmtFreq(f).replace(" ", "\u00A0")
            cv.drawText(label, x, plotB + 38f, paint(faint, 22f, align = Paint.Align.CENTER))
        }
        cv.drawText("dB", plotL - 46f, plotT - 16f, paint(faint, 20f))

        // 10k 以上遮罩
        if (xMax > 10000.0) {
            val shade = Paint().apply { color = Color.argb(14, 199, 122, 42) }
            cv.drawRect(mx(10000.0), plotT, plotR, plotB, shade)
            cv.drawText("10 kHz 以上 · 编码受限", mx(10000.0) + 10f, plotT + 26f, paint(Color.parseColor("#B08A5A"), 20f))
        }

        fun drawBand(freq: List<Double>, mean: List<Double>, ci: List<Double>?, color: Int) {
            if (ci == null || ci.size != mean.size) return
            val path = Path()
            var started = false
            for (i in freq.indices) {
                val m = mean.getOrNull(i) ?: continue
                val c = ci.getOrNull(i) ?: continue
                if (m.isNaN() || c.isNaN()) continue
                val x = mx(freq[i])
                val yTop = my((m + c).coerceIn(yMin, yMax))
                if (!started) { path.moveTo(x, yTop); started = true } else path.lineTo(x, yTop)
            }
            if (!started) return
            for (i in freq.indices.reversed()) {
                val m = mean.getOrNull(i) ?: continue
                val c = ci.getOrNull(i) ?: continue
                if (m.isNaN() || c.isNaN()) continue
                path.lineTo(mx(freq[i]), my((m - c).coerceIn(yMin, yMax)))
            }
            path.close()
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
            cv.drawPath(path, p)
        }

        fun drawCurve(freq: List<Double>, vals: List<Double>, color: Int, width: Float, dashed: Boolean = false) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                style = Paint.Style.STROKE
                strokeWidth = width
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
            }
            if (dashed) p.pathEffect = android.graphics.DashPathEffect(floatArrayOf(14f, 10f), 0f)
            val path = Path()
            var started = false
            for (i in freq.indices) {
                val v = vals.getOrNull(i) ?: continue
                if (v.isNaN()) continue
                val x = mx(freq[i])
                val y = my(v.coerceIn(yMin, yMax))
                if (!started) { path.moveTo(x, y); started = true } else path.lineTo(x, y)
            }
            cv.drawPath(path, p)
        }

        // 主曲线（或差值）
        if (mode == ChartMode.DIFF && chart.diffDb != null && chart.diffFreq != null) {
            drawBand(chart.diffFreq, chart.diffDb, chart.diffCi95, Color.argb(64, 128, 138, 152))
            drawCurve(chart.diffFreq, chart.diffDb, ink, 5f)
        } else {
            drawBand(chart.freq, chart.mean, chart.ci95, Color.argb(64, 128, 138, 152))
            if (chart.referenceFreq != null && chart.referenceDb != null) {
                drawCurve(chart.referenceFreq, chart.referenceDb, amber, 3.2f)
            }
            drawCurve(chart.freq, chart.mean, accent, 5.5f)
        }

        // 图例
        var lx = 80f
        val ly = 206f
        fun legend(color: Int, label: String, dashed: Boolean = false, band: Boolean = false) {
            if (band) {
                val p = Paint().apply { this.color = Color.argb(72, 128, 138, 152) }
                cv.drawRoundRect(RectF(lx, ly - 11f, lx + 26f, ly + 11f), 6f, 6f, p)
            } else {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = color; strokeWidth = 4f; style = Paint.Style.STROKE
                    if (dashed) pathEffect = android.graphics.DashPathEffect(floatArrayOf(10f, 8f), 0f)
                }
                cv.drawLine(lx, ly, lx + 32f, ly, p)
            }
            cv.drawText(label, lx + 40f, ly + 8f, paint(sub, 23f))
            lx += 40f + paint(sub, 23f).measureText(label) + 34f
        }
        if (mode == ChartMode.DIFF) {
            legend(ink, "差值（当前 − 参考）")
            legend(0, "95% 置信带", band = true)
        } else {
            legend(accent, "当前")
            legend(0, "95% 置信带", band = true)
            if (chart.referenceDb != null) legend(amber, chart.referenceLabel ?: "参考")
        }

        // 页脚
        val stats: ChartStats = chart.stats
        val rep = stats.repeatabilityDb?.let { "±" + String.format(Locale.US, "%.1f dB", it) } ?: "—"
        val snr = stats.snrMinDb?.let { String.format(Locale.US, "%.0f dB", it) } ?: "—"
        cv.drawText("重复性 $rep   信噪比(最低) $snr   扫频 ${stats.sweepCount} 次   系统误差 未量化", 80f, 856f, paint(sub, 24f))
        cv.drawText("灰带 = 95% 置信区间，仅反映重复测量误差；麦克风未校准，系统误差不计入，仅做相对比较。", 80f, 900f, paint(faint, 21f))
        cv.drawText("bt-fr-meter · ${fmtDateTimeFull(System.currentTimeMillis())}", 80f, 936f, paint(faint, 19f))
        return bmp
    }

    // 图表纵轴范围：按数据自适应，至少 24 dB 跨度
    private fun ChartUi.yMinForExport(): Double {
        val vals = mutableListOf<Double>()
        vals.addAll(mean); referenceDb?.let { vals.addAll(it) }; diffDb?.let { vals.addAll(it) }
        val mn = vals.filter { !it.isNaN() }.minOrNull() ?: -12.0
        val mx = vals.filter { !it.isNaN() }.maxOrNull() ?: 6.0
        val pad = 4.0
        var lo = Math.floor((mn - pad) / 5.0) * 5.0
        var hi = Math.ceil((mx + pad) / 5.0) * 5.0
        if (hi - lo < 24.0) { val c = (hi + lo) / 2; lo = Math.floor((c - 12.0) / 5.0) * 5.0; hi = Math.ceil((c + 12.0) / 5.0) * 5.0 }
        return lo
    }

    private fun ChartUi.yMaxForExport(): Double {
        val vals = mutableListOf<Double>()
        vals.addAll(mean); referenceDb?.let { vals.addAll(it) }; diffDb?.let { vals.addAll(it) }
        val mn = vals.filter { !it.isNaN() }.minOrNull() ?: -12.0
        val mx = vals.filter { !it.isNaN() }.maxOrNull() ?: 6.0
        val pad = 4.0
        var lo = Math.floor((mn - pad) / 5.0) * 5.0
        var hi = Math.ceil((mx + pad) / 5.0) * 5.0
        if (hi - lo < 24.0) { val c = (hi + lo) / 2; lo = Math.floor((c - 12.0) / 5.0) * 5.0; hi = Math.ceil((c + 12.0) / 5.0) * 5.0 }
        return hi
    }
}
