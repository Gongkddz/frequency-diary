package io.github.gongkddz.freqdiary.dsp

import io.github.gongkddz.freqdiary.core.Measurement
import io.github.gongkddz.freqdiary.core.SweepConfig
import io.github.gongkddz.freqdiary.core.SweepDirection

/** 单次扫频的分析结果（在 Dsp.freqGrid(cfg) 网格上，dB re 1 kHz）。 */
data class SweepAnalysis(
    val direction: SweepDirection,
    val db: DoubleArray,
    val snrDb: DoubleArray,
    val irPeakIndex: Int,
    val clipCount: Int,
    val qualityFlags: List<String>,
)

/** 聚合曲线：mean 为均值，ci95 为 95% 置信半宽（t 分布）。 */
data class AggCurve(
    val freq: List<Double>,
    val mean: List<Double>,
    val ci95: List<Double>,
    val n: Int,
    val snrDb: List<Double>? = null,
)

/**
 * DSP 核心（纯 Kotlin，无 Android 依赖）。
 * 接口签名已固定，由 dsp 实现并写 JVM 单测。
 *
 * 实现与 bt-fr-meter/notes/research-method.md、prototype/sweep_proto.py 一致：
 *  - Farina 指数扫频；线性卷积去卷积（自写 radix-2 FFT，纯 Kotlin 双精度）；
 *  - 主峰 argmax；窗 [peak-20 ms, peak+150 ms]（前 1.5 ms / 后 20 ms 余弦沿）；
 *  - rfft 幅度 -> 1/3 oct 功率平均（每个网格点 ±1/6 oct 内 17 个对数等距频点平均）-> 1 kHz 归零；
 *  - DOWN 用同一个 UP 扫频按时间反转生成，逆滤波取 `reverse(playedDown) * exp(+t*ln(f1/f0)/T)`，
 *    与 UP 共享同一套代码路径（等价于把录音反转后用 UP 逆滤波）。
 *
 * 约定（与 AudioEngine 对齐）：
 *  - 每次录音前 ≥0.3 s 为播放前导（静音），分析用**录音最前 0.30 s** 估底噪 PSD（Welch，Hann，50% 重叠）；
 *  - 录音尾音 ≥1 s；总延迟未知（A2DP 缓冲+编解码+声学），靠互相关/主峰自动对齐，时移只影响相位；
 *  - 扫频时长/频段/采样率/播放峰值全部来自 cfg；1/3 oct 平滑与归一化不使用任何 Android API。
 */
object Dsp {
    /** 频率网格点数（对数等间隔，f0..f1）。 */
    const val GRID_SIZE = 320

    // ---- 分析参数（与 research-method.md 推荐默认一致）----
    private const val FADE_S = 0.020              // 扫频淡入/淡出
    private const val WIN_PRE_S = 0.020           // 窗起点 = 主峰 - 20 ms
    private const val WIN_POST_S = 0.150          // 窗终点 = 主峰 + 150 ms
    private const val WIN_FADE_IN_S = 0.0015      // 窗前沿余弦 1.5 ms
    private const val WIN_FADE_OUT_S = 0.020      // 窗后沿余弦 20 ms
    private const val NOISE_SEG_S = 0.30          // 用录音最前 0.30 s 预录段估底噪（约定前导 ≥0.3 s）
    private const val NOISE_SEG_TARGET_S = 0.085  // Welch 段长约 85 ms（48k→4096，96k→8192）
    private const val MIN_SPEC_FFT = 32768        // 窗内 IR 的 rfft 至少补零到 2^15（频率插值更平滑）
    private const val SMOOTH_POINTS = 17          // 1/3 oct 带内平均的采样点数
    private const val SNR_CAP_DB = 120.0          // 无噪声（底噪为 0）时 SNR 的上限，避免 Infinity
    private const val SNR_FLOOR_DB = 0.0          // 带内 SNR 下限（信号带功率不可能低于噪声带功率时的地板）
    private const val SNR_FLAG_MIN_DB = 12.0      // 质量标记：100 Hz–10 kHz 内最低带内 SNR < 12 dB
    private const val WEAK_PEAK_DBFS = -40.0      // 质量标记：录音峰值 < -40 dBFS
    private const val CLIP_SAMPLE = 32767         // |x| >= 32767 计为削波
    private const val FLAG_CLIP = "削波"
    private const val FLAG_WEAK = "信号过弱"
    private const val FLAG_LOW_SNR = "信噪比偏低"
    private const val FLAG_BAND_LO = 100.0
    private const val FLAG_BAND_HI = 10000.0
    private const val DB_FLOOR = 1e-300

    private val workspace = Workspace()

    // 逆滤波缓存：同一 cfg 的多次 analyze 复用（AudioEngine 每轮 5 次扫频 + 可能重试）
    private data class SweepKey(
        val f0: Double, val f1: Double, val seconds: Double, val sampleRate: Int, val playPeakDbfs: Double,
    )

    private var invKey: SweepKey? = null
    private var invUp: DoubleArray = DoubleArray(0)
    private var invDown: DoubleArray = DoubleArray(0)

    /** 对数频率网格 f0..f1，GRID_SIZE 个点。 */
    fun freqGrid(cfg: SweepConfig): DoubleArray {
        require(cfg.f0 > 0.0 && cfg.f1 > cfg.f0) { "invalid sweep band: ${cfg.f0}..${cfg.f1}" }
        val lnRatio = Math.log(cfg.f1 / cfg.f0)
        return DoubleArray(GRID_SIZE) { i ->
            if (i == GRID_SIZE - 1) cfg.f1
            else cfg.f0 * Math.exp(lnRatio * i / (GRID_SIZE - 1))
        }
    }

    /** 一次扫频播放的采样点数。 */
    fun sweepSamples(cfg: SweepConfig): Int {
        require(cfg.seconds > 0.0 && cfg.sampleRate > 0) { "invalid sweep timing: ${cfg.seconds}s @ ${cfg.sampleRate}Hz" }
        val n = Math.round(cfg.seconds * cfg.sampleRate)
        require(n > 0L && n < Int.MAX_VALUE) { "invalid sweep samples: $n" }
        return n.toInt()
    }

    /**
     * 生成播放用的对数扫频（ShortArray，20 ms 淡入淡出，峰值 = cfg.playPeakDbfs）。
     * DOWN 方向为时间反转的扫频；必须与 analyze() 的逆滤波一致。
     */
    fun generateSweep(cfg: SweepConfig, dir: SweepDirection): ShortArray {
        require(cfg.f0 > 0.0 && cfg.f1 > cfg.f0) { "invalid sweep band: ${cfg.f0}..${cfg.f1}" }
        val n = sweepSamples(cfg)
        val fs = cfg.sampleRate.toDouble()
        val dur = n / fs                                  // 用实际采样点数对应的时长，保证末样本相位一致
        val lnr = Math.log(cfg.f1 / cfg.f0)
        val k = 2.0 * Math.PI * cfg.f0 * dur / lnr
        val amp = 32767.0 * Math.pow(10.0, cfg.playPeakDbfs / 20.0)
        val fade = minOf(Math.round(FADE_S * fs).toInt(), n / 2)
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i / fs
            var v = Math.sin(k * (Math.exp(t * lnr / dur) - 1.0))
            if (fade > 0) {
                if (i < fade) v *= 0.5 - 0.5 * Math.cos(Math.PI * i / fade)
                else if (i >= n - fade) v *= 0.5 + 0.5 * Math.cos(Math.PI * (i - (n - fade)) / fade)
            }
            out[i] = Math.round(v * amp).coerceIn(-32768L, 32767L).toInt().toShort()
        }
        return if (dir == SweepDirection.UP) out else out.reversedArray()
    }

    /**
     * 对一段录音做去卷积并提取响应。
     * 录音为单声道 ShortArray，包含完整扫频与尾音；起止位置任意（时移只影响相位）。
     *
     * @param recording 16-bit PCM 单声道；最前 0.30 s 约定为播放前导（仅底噪），之后为扫频+尾音。
     */
    @Synchronized
    fun analyze(recording: ShortArray, cfg: SweepConfig, dir: SweepDirection): SweepAnalysis {
        require(recording.isNotEmpty()) { "empty recording" }
        val fs = cfg.sampleRate.toDouble()
        val n = recording.size
        ensureInverse(cfg)
        val m = invUp.size
        val nfftConv = nextPow2(n + m - 1)
        val fftCap = maxOf(nfftConv, MIN_SPEC_FFT)
        val ws = workspace
        ws.ensureFft(fftCap)

        // ---------- 1) 底噪 PSD：录音最前 0.30 s，Welch（Hann，50% 重叠），单位 = |FFT|^2 的“每 Hz”当量 ----------
        val noiseLen = minOf(n, Math.round(NOISE_SEG_S * fs).toInt())
        val nseg = chooseNoiseSegLen(fs, noiseLen)
        var noiseSegs = 0
        if (nseg >= 32 && noiseLen >= nseg) {
            ws.ensureNoise(nseg)
            val w = ws.noiseWin
            var wsum = 0.0
            for (i in 0 until nseg) {
                w[i] = 0.5 - 0.5 * Math.cos(2.0 * Math.PI * i / nseg)
                wsum += w[i] * w[i]
            }
            val acc = ws.noisePsd
            java.util.Arrays.fill(acc, 0, nseg / 2 + 1, 0.0)
            val hop = maxOf(1, nseg / 2)
            var s = 0
            while (s + nseg <= noiseLen) {
                var mean = 0.0
                for (i in 0 until nseg) mean += recording[s + i].toDouble()
                mean /= nseg
                for (i in 0 until nseg) {
                    ws.re[i] = (recording[s + i].toDouble() - mean) * w[i]
                    ws.im[i] = 0.0
                }
                fft(ws, nseg, inverse = false)
                for (k in 0..nseg / 2) {
                    val p = ws.re[k] * ws.re[k] + ws.im[k] * ws.im[k]
                    acc[k] += p
                }
                noiseSegs++
                s += hop
            }
            // 约定：纯噪声段的 E|Z(f)|^2 = D_z(f) * fs * sum(w^2)
            val norm = 1.0 / (noiseSegs * fs * wsum)
            for (k in 0..nseg / 2) acc[k] *= norm
        }

        // ---------- 2) 线性去卷积：一次复数 FFT 同时装下 rec 与 inv（打包实数法），再求积并逆变换 ----------
        val inv = if (dir == SweepDirection.UP) invUp else invDown
        for (i in 0 until nfftConv) {
            ws.re[i] = if (i < n) recording[i].toDouble() else 0.0
            ws.im[i] = if (i < m) inv[i] else 0.0
        }
        fft(ws, nfftConv, inverse = false)
        val invPow = ws.invPow
        val half = nfftConv / 2
        // k = 0（R、I 为实数）
        val z0r = ws.re[0]
        val z0i = ws.im[0]
        invPow[0] = z0i * z0i
        ws.re[0] = z0r * z0i
        ws.im[0] = 0.0
        // k = N/2（R、I 为实数）
        val zhr = ws.re[half]
        val zhi = ws.im[half]
        invPow[half] = zhi * zhi
        ws.re[half] = zhr * zhi
        ws.im[half] = 0.0
        // k = 1 .. N/2-1：R[k] = (Z[k] + conj(Z[N-k]))/2，I[k] = (Z[k] - conj(Z[N-k]))/(2i)，P[k] = R[k]*I[k]
        for (k in 1 until half) {
            val ar = ws.re[k]
            val ai = ws.im[k]
            val br = ws.re[nfftConv - k]
            val bi = ws.im[nfftConv - k]
            val rr = 0.5 * (ar + br)
            val ri = 0.5 * (ai - bi)
            val irr = 0.5 * (ai + bi)
            val iri = -0.5 * (ar - br)
            invPow[k] = irr * irr + iri * iri
            val pr = rr * irr - ri * iri
            val pi = rr * iri + ri * irr
            ws.re[k] = pr
            ws.im[k] = pi
            ws.re[nfftConv - k] = pr
            ws.im[nfftConv - k] = -pi
        }
        fft(ws, nfftConv, inverse = true)
        // 结果：ws.re[0 .. n+m-2] 为线性卷积 IR（ws.im 理论上为 0）
        val validLen = minOf(nfftConv, n + m - 1)
        var peak = 0
        var peakAbs = -1.0
        for (i in 0 until validLen) {
            val a = Math.abs(ws.re[i])
            if (a > peakAbs) {
                peakAbs = a
                peak = i
            }
        }

        // ---------- 3) 取窗（主峰 -20 ms .. +150 ms，前 1.5 ms / 后 20 ms 余弦沿）----------
        val pre = Math.round(WIN_PRE_S * fs).toInt()
        val post = Math.round(WIN_POST_S * fs).toInt()
        val start = maxOf(0, peak - pre)
        val end = minOf(validLen, peak + post)
        val lw = end - start
        val fadeIn = minOf(Math.round(WIN_FADE_IN_S * fs).toInt(), lw / 2)
        val fadeOut = minOf(Math.round(WIN_FADE_OUT_S * fs).toInt(), lw / 2)
        var wsum = 0.0
        for (i in 0 until lw) {
            var w = 1.0
            if (fadeIn > 0 && i < fadeIn) w = 0.5 - 0.5 * Math.cos(Math.PI * i / fadeIn)
            if (fadeOut > 0 && i >= lw - fadeOut) w = 0.5 + 0.5 * Math.cos(Math.PI * (i - (lw - fadeOut)) / fadeOut)
            ws.re[i] = ws.re[start + i] * w
            ws.im[i] = 0.0
            wsum += w * w
        }
        val nfftSpec = nextPow2(maxOf(lw, MIN_SPEC_FFT))
        for (i in lw until nfftSpec) {
            ws.re[i] = 0.0
            ws.im[i] = 0.0
        }
        fft(ws, nfftSpec, inverse = false)
        ws.ensureSpec(nfftSpec)
        val specPow = ws.specPow
        for (k in 0..nfftSpec / 2) specPow[k] = ws.re[k] * ws.re[k] + ws.im[k] * ws.im[k]

        // ---------- 4) 网格上做 1/3 oct 功率平均 + 带内 SNR ----------
        val grid = freqGrid(cfg)
        val dbRaw = DoubleArray(GRID_SIZE)
        val snrOut = DoubleArray(GRID_SIZE)
        val lnBandLo = Math.log(2.0) * (-1.0 / 6.0)
        val lnBandSpan = Math.log(2.0) / 3.0           // ln(hi/lo) = ln(2^(1/3))
        val dfSpec = fs / nfftSpec
        val maxSpec = nfftSpec / 2
        val dfNoise = if (noiseSegs > 0) fs / nseg else 0.0
        val maxNoise = nseg / 2
        val dfInv = fs / nfftConv
        val maxInv = nfftConv / 2
        val noiseScale = if (noiseSegs > 0) fs * wsum else 0.0
        for (g in 0 until GRID_SIZE) {
            val fc = grid[g]
            val lo = fc * Math.exp(lnBandLo)
            var sigSum = 0.0
            var noiseSum = 0.0
            for (q in 0 until SMOOTH_POINTS) {
                val f = lo * Math.exp(lnBandSpan * q / (SMOOTH_POINTS - 1))
                sigSum += interpPow(specPow, dfSpec, maxSpec, f)
                if (noiseSegs > 0) {
                    val dz = interpPow(ws.noisePsd, dfNoise, maxNoise, f)
                    val ip = interpPow(invPow, dfInv, maxInv, f)
                    noiseSum += dz * ip
                }
            }
            val sigPow = sigSum / SMOOTH_POINTS
            dbRaw[g] = 10.0 * Math.log10(maxOf(sigPow, DB_FLOOR))
            if (noiseSegs > 0) {
                val noisePow = noiseScale * noiseSum / SMOOTH_POINTS
                snrOut[g] = when {
                    !noisePow.isFinite() || noisePow <= 0.0 -> SNR_CAP_DB
                    else -> {
                        // 带内 SNR = 实测带功率 / 噪声带功率（线性功率比，dB）。
                        // 实测带功率含噪声本身：高 SNR（>=20 dB）时高估 < 0.05 dB；低 SNR 时自然趋近 0 dB。
                        val ratio = sigPow / noisePow
                        (10.0 * Math.log10(maxOf(ratio, 1e-12))).coerceIn(SNR_FLOOR_DB, SNR_CAP_DB)
                    }
                }
            } else {
                snrOut[g] = SNR_CAP_DB
            }
        }

        // ---------- 5) 以 1 kHz 处（插值）归零 ----------
        val lnF0 = Math.log(cfg.f0)
        val lnF1 = Math.log(cfg.f1)
        val ln1k = Math.log(1000.0)
        val refDb = when {
            ln1k in lnF0..lnF1 -> {
                val pos = (ln1k - lnF0) / (lnF1 - lnF0) * (GRID_SIZE - 1)
                val i = Math.floor(pos).toInt().coerceIn(0, GRID_SIZE - 2)
                val frac = pos - i
                dbRaw[i] + (dbRaw[i + 1] - dbRaw[i]) * frac
            }
            1000.0 < cfg.f0 -> dbRaw[0]
            else -> dbRaw[GRID_SIZE - 1]
        }
        val db = DoubleArray(GRID_SIZE) { dbRaw[it] - refDb }

        // ---------- 6) 削波计数 / 质量标记 ----------
        var clipCount = 0
        var recPeak = 0
        for (v in recording) {
            val a = Math.abs(v.toInt())
            if (a > recPeak) recPeak = a
            if (a >= CLIP_SAMPLE) clipCount++
        }
        val peakDbfs = if (recPeak > 0) 20.0 * Math.log10(recPeak / 32767.0) else Double.NEGATIVE_INFINITY
        val flags = ArrayList<String>(3)
        if (clipCount > 0) flags.add(FLAG_CLIP)
        if (peakDbfs < WEAK_PEAK_DBFS) flags.add(FLAG_WEAK)
        var minSnr = Double.POSITIVE_INFINITY
        for (g in 0 until GRID_SIZE) {
            val f = grid[g]
            if (f >= FLAG_BAND_LO && f <= FLAG_BAND_HI) minSnr = minOf(minSnr, snrOut[g])
        }
        if (minSnr < SNR_FLAG_MIN_DB) flags.add(FLAG_LOW_SNR)

        return SweepAnalysis(
            direction = dir,
            db = db,
            snrDb = snrOut,
            irPeakIndex = peak,
            clipCount = clipCount,
            qualityFlags = flags,
        )
    }

    /**
     * 同一测量内多次扫频的聚合：逐点均值 + 95% t 置信区间。
     * sweepsDb: 每次扫频在 freq 网格上的 dB 曲线；snrDb: 每次的信噪比（可选，用于取平均/最小值）。
     * n = 扫频次数 k；ci95 = t(0.975, k-1) * sd / sqrt(k)（样本标准差，k=1 时为 0）；
     * snrDb 若提供则逐点对有限值取算术平均（全部非有限则 NaN）。
     */
    fun aggregateSweeps(
        sweepsDb: List<DoubleArray>,
        freq: DoubleArray,
        snrDb: List<DoubleArray>? = null,
    ): AggCurve {
        val n = freq.size
        val k = sweepsDb.size
        if (k == 0) {
            return AggCurve(freq.toList(), List(n) { Double.NaN }, List(n) { 0.0 }, 0, null)
        }
        for (s in sweepsDb) require(s.size == n) { "sweepsDb row size ${s.size} != freq size $n" }
        if (snrDb != null) require(snrDb.size == k) { "snrDb count ${snrDb.size} != sweeps count $k" }
        val mean = DoubleArray(n)
        val ci = DoubleArray(n)
        val t = tCrit975(k - 1)
        for (i in 0 until n) {
            var sum = 0.0
            for (s in sweepsDb) sum += s[i]
            val m = sum / k
            mean[i] = m
            if (k > 1) {
                var ss = 0.0
                for (s in sweepsDb) {
                    val d = s[i] - m
                    ss += d * d
                }
                val sd = Math.sqrt(ss / (k - 1))
                ci[i] = t * sd / Math.sqrt(k.toDouble())
            }
        }
        val snr = if (snrDb == null) null else DoubleArray(n) { i ->
            var sum = 0.0
            var cnt = 0
            for (s in snrDb) {
                val v = s.getOrElse(i) { Double.NaN }
                if (v.isFinite()) {
                    sum += v
                    cnt++
                }
            }
            if (cnt > 0) sum / cnt else Double.NaN
        }
        return AggCurve(freq.toList(), mean.toList(), ci.toList(), k, snr?.toList())
    }

    /**
     * 多次测量的聚合：先对每次测量内的扫频取均值，再在测量之间做 t 统计
     * （把重新佩戴/不同日期的差异计入灰带）。n = 测量次数。
     *
     * 行为：
     *  - K = 1：回退 aggregateSweeps(该测量 sweepsDb, freq)（n = 该测量的扫频次数，ci 为扫频间 t 区间），
     *          snrDb 直接取该测量自带的 snrDb（它已是测量内各次扫频的平均）；
     *  - K >= 2：每个测量先求扫频均值，再对 K 个均值求均值与 ci95 = t(0.975,K-1)*sd/sqrt(K)，n = K；
     *  - snrDb：各测量 snrDb 逐点取**算术平均**（忽略 NaN；全 NaN 则 NaN），与 K=1 的口径一致（均为测量级 snr 的平均）；
     *  - freq：取第一个测量的 freq（各测量网格应一致，长度不一致抛 IllegalArgumentException）。
     */
    fun aggregateMeasurements(ms: List<Measurement>): AggCurve {
        if (ms.isEmpty()) return AggCurve(emptyList(), emptyList(), emptyList(), 0, null)
        val first = ms[0]
        val freq = first.freq.toDoubleArray()
        val n = freq.size
        if (ms.size == 1) {
            val sweeps = first.sweepsDb.map { row -> DoubleArray(n) { i -> row.getOrElse(i) { Double.NaN } } }
            val base = aggregateSweeps(sweeps, freq, null)
            val snr = List(n) { i -> first.snrDb.getOrElse(i) { Double.NaN } }
            return base.copy(snrDb = snr)
        }
        val k = ms.size
        val means = Array(k) { DoubleArray(n) }
        for ((j, m) in ms.withIndex()) {
            require(m.freq.size == n) { "measurement #$j freq size ${m.freq.size} != $n" }
            require(m.sweepsDb.isNotEmpty()) { "measurement #$j has no sweeps" }
            for (row in m.sweepsDb) {
                require(row.size == n) { "measurement #$j sweep size ${row.size} != $n" }
                for (i in 0 until n) means[j][i] += row[i]
            }
            val cnt = m.sweepsDb.size
            for (i in 0 until n) means[j][i] /= cnt
        }
        val t = tCrit975(k - 1)
        val mean = DoubleArray(n)
        val ci = DoubleArray(n)
        for (i in 0 until n) {
            var sum = 0.0
            for (j in 0 until k) sum += means[j][i]
            val m = sum / k
            mean[i] = m
            var ss = 0.0
            for (j in 0 until k) {
                val d = means[j][i] - m
                ss += d * d
            }
            ci[i] = t * Math.sqrt(ss / (k - 1)) / Math.sqrt(k.toDouble())
        }
        val snr = DoubleArray(n) { i ->
            var sum = 0.0
            var cnt = 0
            for (m in ms) {
                val v = m.snrDb.getOrNull(i) ?: continue
                if (v.isFinite()) {
                    sum += v
                    cnt++
                }
            }
            if (cnt > 0) sum / cnt else Double.NaN
        }
        return AggCurve(freq.toList(), mean.toList(), ci.toList(), k, snr.toList())
    }

    /** 整体 = 左右功率平均；CI 按功率权重传播。snrDb = null，n = min(nL, nR)，freq = left.freq。 */
    fun overall(left: AggCurve, right: AggCurve): AggCurve {
        val n = left.freq.size
        require(right.freq.size == n) { "overall: left freq ${left.freq.size} != right freq ${right.freq.size}" }
        require(left.mean.size == n && right.mean.size == n) { "overall: mean size mismatch" }
        val mean = DoubleArray(n)
        val ci = DoubleArray(n)
        for (i in 0 until n) {
            val l = left.mean[i]
            val r = right.mean[i]
            val pL = Math.pow(10.0, l / 10.0)
            val pR = Math.pow(10.0, r / 10.0)
            val sum = pL + pR
            val cl = left.ci95.getOrElse(i) { Double.NaN }
            val cr = right.ci95.getOrElse(i) { Double.NaN }
            if (sum.isFinite() && sum > 0.0) {
                mean[i] = 10.0 * Math.log10(sum / 2.0)
                val wL = pL / sum
                val wR = 1.0 - wL
                ci[i] = Math.sqrt((wL * cl) * (wL * cl) + (wR * cr) * (wR * cr))
            } else {
                mean[i] = Double.NaN
                ci[i] = Double.NaN
            }
        }
        return AggCurve(left.freq.toList(), mean.toList(), ci.toList(), minOf(left.n, right.n), null)
    }

    /** 差值 A - B；CI 取 sqrt(ciA^2 + ciB^2)（独立近似）。n = min，freq = a.freq，snrDb = null。 */
    fun difference(a: AggCurve, b: AggCurve): AggCurve {
        val n = a.freq.size
        require(b.freq.size == n) { "difference: a freq ${a.freq.size} != b freq ${b.freq.size}" }
        require(a.mean.size == n && b.mean.size == n) { "difference: mean size mismatch" }
        val mean = DoubleArray(n)
        val ci = DoubleArray(n)
        for (i in 0 until n) {
            mean[i] = a.mean[i] - b.mean[i]
            val ca = a.ci95.getOrElse(i) { Double.NaN }
            val cb = b.ci95.getOrElse(i) { Double.NaN }
            ci[i] = Math.sqrt(ca * ca + cb * cb)
        }
        return AggCurve(a.freq.toList(), mean.toList(), ci.toList(), minOf(a.n, b.n), null)
    }

    // =====================================================================================
    // 内部控制：逆滤波缓存、FFT、Welch、插值、t 分位数
    // =====================================================================================

    /** 生成并缓存 UP / DOWN 两种逆滤波（长度 = sweepSamples；与 generateSweep 的量化样本严格一致）。 */
    private fun ensureInverse(cfg: SweepConfig) {
        val key = SweepKey(cfg.f0, cfg.f1, cfg.seconds, cfg.sampleRate, cfg.playPeakDbfs)
        if (key == invKey && invUp.isNotEmpty()) return
        val n = sweepSamples(cfg)
        val fs = cfg.sampleRate.toDouble()
        val dur = n / fs
        val lnr = Math.log(cfg.f1 / cfg.f0)
        val refUp = generateSweep(cfg, SweepDirection.UP)     // 量化后的实际播放波形
        val up = DoubleArray(n)
        val down = DoubleArray(n)
        for (i in 0 until n) {
            val t = i / fs
            // UP: reverse(x_up) * exp(-t*lnr/T)；DOWN: x_down = reverse(x_up)，inv = reverse(x_down)*exp(+t*lnr/T) = x_up * exp(+t*lnr/T)
            up[i] = refUp[n - 1 - i].toDouble() * Math.exp(-t * lnr / dur)
            down[i] = refUp[i].toDouble() * Math.exp(t * lnr / dur)
        }
        invUp = up
        invDown = down
        invKey = key
    }

    /** 原地 radix-2 FFT（双精度）。ws 的旋转因子表按最大尺寸缓存；支持任意 ≤ 最大尺寸的 2 的幂。 */
    private fun fft(ws: Workspace, n: Int, inverse: Boolean) {
        val re = ws.re
        val im = ws.im
        // 位反转置换
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        val maxN = ws.fftN
        val cosTab = ws.cosTab
        val sinTab = ws.sinTab
        var len = 2
        while (len <= n) {
            val half = len shr 1
            val step = maxN / len
            var start = 0
            while (start < n) {
                for (jj in 0 until half) {
                    val idx = jj * step
                    val wr = cosTab[idx]
                    val wi = if (inverse) sinTab[idx] else -sinTab[idx]
                    val i0 = start + jj
                    val i1 = i0 + half
                    val r1 = re[i1]
                    val m1 = im[i1]
                    val tr = wr * r1 - wi * m1
                    val ti = wr * m1 + wi * r1
                    val r0 = re[i0]
                    val m0 = im[i0]
                    re[i0] = r0 + tr
                    im[i0] = m0 + ti
                    re[i1] = r0 - tr
                    im[i1] = m0 - ti
                }
                start += len
            }
            len = len shl 1
        }
        if (inverse) {
            val inv = 1.0 / n
            for (i in 0 until n) {
                re[i] *= inv
                im[i] *= inv
            }
        }
    }

    private fun nextPow2(v: Int): Int {
        var p = 1
        while (p < v) p = p shl 1
        return p
    }

    /** Welch 段长：目标 ~85 ms 的 2 的幂；预录段不够长时向下取。 */
    private fun chooseNoiseSegLen(fs: Double, avail: Int): Int {
        var seg = 1
        val want = Math.round(NOISE_SEG_TARGET_S * fs).toInt()
        while (seg < want) seg = seg shl 1
        while (seg > avail && seg > 32) seg = seg shr 1
        return if (seg <= avail) seg else 0
    }

    /** 在频点 f 处对功率谱数组做线性插值（频点间距 df，有效下标 0..maxIdx）。 */
    private fun interpPow(a: DoubleArray, df: Double, maxIdx: Int, f: Double): Double {
        if (f <= 0.0) return a[0]
        val pos = f / df
        if (pos >= maxIdx) return a[maxIdx]
        val i = pos.toInt()
        val frac = pos - i
        val i1 = if (i + 1 <= maxIdx) i + 1 else maxIdx
        val a0 = a[i]
        return a0 + (a[i1] - a0) * frac
    }

    /**
     * t 分布 0.975 分位数（双侧 95% 置信）。df=1..30 用表值；df>30 用 Cornish–Fisher 展开
     * （z=1.959964，误差 < 1e-4 @ df≥30），df<=0 返回 0。
     */
    private fun tCrit975(df: Int): Double {
        if (df <= 0) return 0.0
        val table = doubleArrayOf(
            12.706204736, 4.302652730, 3.182446305, 2.776445105, 2.570581836,
            2.446911851, 2.364624252, 2.306004135, 2.262157163, 2.228138852,
            2.200985160, 2.178812830, 2.160368656, 2.144786688, 2.131449546,
            2.119905299, 2.109815578, 2.100922040, 2.093024054, 2.085963447,
            2.079613845, 2.073873068, 2.068657610, 2.063898562, 2.059538553,
            2.055529439, 2.051830516, 2.048407142, 2.045229642, 2.042272456,
        )
        if (df <= 30) return table[df - 1]
        val z = 1.959963984540054
        val z2 = z * z
        val z3 = z2 * z
        val z5 = z3 * z2
        val z7 = z5 * z2
        val dfd = df.toDouble()
        // Cornish–Fisher: t = z + (z^3+z)/(4df) + (5z^5+16z^3+3z)/(96df^2) + (3z^7+19z^5+17z^3-15z)/(384df^3)
        return z + (z3 + z) / (4.0 * dfd) +
            (5.0 * z5 + 16.0 * z3 + 3.0 * z) / (96.0 * dfd * dfd) +
            (3.0 * z7 + 19.0 * z5 + 17.0 * z3 - 15.0 * z) / (384.0 * dfd * dfd * dfd)
    }

    /** 可复用工作区：FFT 数组/旋转因子表、逆滤波功率谱、噪声 PSD、窗内频谱功率；只增不减。 */
    private class Workspace {
        var fftN = 0
        var re = DoubleArray(0)
        var im = DoubleArray(0)
        var cosTab = DoubleArray(0)
        var sinTab = DoubleArray(0)
        var invPow = DoubleArray(0)
        var specPow = DoubleArray(0)
        var noisePsd = DoubleArray(0)
        var noiseWin = DoubleArray(0)

        fun ensureFft(n: Int) {
            if (n <= fftN) return
            fftN = n
            re = DoubleArray(n)
            im = DoubleArray(n)
            invPow = DoubleArray(n / 2 + 1)
            cosTab = DoubleArray(n / 2)
            sinTab = DoubleArray(n / 2)
            for (k in 0 until n / 2) {
                val a = 2.0 * Math.PI * k / n
                cosTab[k] = Math.cos(a)
                sinTab[k] = Math.sin(a)
            }
        }

        fun ensureSpec(n: Int) {
            val need = n / 2 + 1
            if (specPow.size < need) specPow = DoubleArray(need)
        }

        fun ensureNoise(n: Int) {
            val need = n / 2 + 1
            if (noisePsd.size < need) noisePsd = DoubleArray(need)
            if (noiseWin.size < n) noiseWin = DoubleArray(n)
        }
    }
}
