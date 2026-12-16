package io.github.gongkddz.freqdiary.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import io.github.gongkddz.freqdiary.core.SweepConfig
import io.github.gongkddz.freqdiary.core.SweepDirection
import io.github.gongkddz.freqdiary.dsp.Dsp
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.sqrt

/** 当前音频路由与能力快照。 */
data class AudioRouteInfo(
    val outputName: String = "",
    val isA2dp: Boolean = false,
    val inputName: String = "",
    val isBuiltinMic: Boolean = false,
    val isUsb: Boolean = false,
    val sampleRate: Int = 48000,
    val sourceUsed: String = "",
    val supportedInputRates: List<Int> = emptyList(),
    val supportedOutputRates: List<Int> = emptyList(),
    val mediaVolume: Int = 0,
    val mediaVolumeMax: Int = 0,
) {
    /** 输出与输入共同支持的最高采样率。 */
    fun bestCommonRate(prefer: Int = 48000): Int {
        val common = supportedInputRates.filter { it in supportedOutputRates && it >= 44100 }.sorted()
        if (common.isEmpty()) return prefer
        return common.maxOrNull() ?: prefer
    }
}

/** 测量进度。phase: "prep" | "level" | "sweep" | "done"；index 从 1 开始。 */
data class ProgressEvent(
    val phase: String,
    val index: Int = 0,
    val total: Int = 0,
    val message: String = "",
)

/** 一次测量采集的原始数据与元数据（分析交给 Dsp）。 */
data class CaptureResult(
    val recordings: List<ShortArray>,
    val directions: List<SweepDirection>,
    val usedConfig: SweepConfig,
    val route: AudioRouteInfo,
    val qualityFlags: List<String> = emptyList(),
    val ambientDbfs: Double = Double.NaN,
    val recordedPeakDbfs: Double = Double.NaN,
    val elapsedMs: Long = 0,
    val cancelled: Boolean = false,
)

interface AudioEngine {
    /** 探测当前路由（A2DP 输出、内置/USB 麦、采样率、可用音源）。快速，可主线程调用。 */
    fun probeRoute(rangeId: String = "20k"): AudioRouteInfo

    /**
     * 阻塞执行一次完整测量：准备 → 底噪 → 自动最大不失真电平 → 逐次播放/录音。
     * 在后台线程调用；onProgress 也来自后台线程。
     * 抛异常表示失败（由调用方显示错误）。
     */
    fun measure(cfg: SweepConfig, onProgress: (ProgressEvent) -> Unit): CaptureResult

    /** 请求取消当前测量（measure 应尽快返回 cancelled=true）。 */
    fun cancel()

    fun release()
}

/**
 * Android 实现（AudioTrack + AudioRecord），由 android 队友实现。
 * 约定：
 *  - 输出用 USAGE_MEDIA + A2DP 设备（setPreferredDevice + getRoutedDevice 回读校验）；
 *  - 录音音源 UNPROCESSED → VOICE_RECOGNITION → MIC 回退，绝不用 VOICE_COMMUNICATION / SCO；
 *  - 选完音源后 AudioRecord（单声道 PCM16），优先钉住内置麦；失败时退回默认输入；
 *  - 先录 ≥1 s 底噪估 ambientDbfs；自动电平：不修改系统媒体音量（只读，避免 MIUI 安全音量弹窗），
 *    只用数字播放峰值（-30..0 dBFS）调录音峰值到约 -6 dBFS、不削波；达不到时接受并温和提示，
 *    最终 playPeakDbfs 回写进 usedConfig（并用于 generateSweep）；
 *  - 每次扫频独立录音（含 ≥0.3 s 前导与 ≥1 s 尾音），交替上/下扫按 alternating 与 sweepCount 决定；
 *  - 质量标记：削波、非 A2DP 输出、路由变化、音源回退等（中文短标签）。
 *  - 40k 档只有输入/输出都支持 96k 时才用 96k，否则用 48k 并在 flags 里说明。
 */
class AudioEngineImpl(context: Context) : AudioEngine {
    private val appContext = context.applicationContext
    private val am = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    @Volatile private var cancelRequested = false
    @Volatile private var focusLost = false
    private val stateLock = Any()
    @Volatile private var activeRecord: AudioRecord? = null
    @Volatile private var activeTrack: AudioTrack? = null

    // ---------------- 对外接口 ----------------

    override fun probeRoute(rangeId: String): AudioRouteInfo {
        return try {
            buildSnapshot(rangeId).info
        } catch (t: Throwable) {
            Log.w(TAG, "probeRoute 失败: ${t.javaClass.simpleName}: ${t.message}")
            AudioRouteInfo()
        }
    }

    /**
     * 阻塞执行一次完整测量。取消约定：cancel() 置标志后，本方法在 1–2 s 内停止采集并返回
     * cancelled=true 的结果（已完成的扫频会带上；未完成的扫频丢弃）；资源在 finally 中释放。
     * 失败抛异常（消息为中文，可直接显示给用户）；音频焦点被抢占时抛异常（不算取消）。
     */
    override fun measure(cfg: SweepConfig, onProgress: (ProgressEvent) -> Unit): CaptureResult {
        val measureStart = SystemClock.elapsedRealtime()
        synchronized(stateLock) {
            cancelRequested = false
            focusLost = false
        }
        val total = cfg.sweepCount.coerceAtLeast(1)
        val flags = LinkedHashSet<String>()
        val recordings = ArrayList<ShortArray>()
        val directions = ArrayList<SweepDirection>()
        var ambientDbfs = Double.NaN
        var maxPeak = 0
        var appliedPlayPeak = cfg.playPeakDbfs
        var sampleRate = cfg.sampleRate
        var sourceName = ""
        var record: AudioRecord? = null
        var track: AudioTrack? = null
        var focusRequest: AudioFocusRequest? = null
        var snapshot: RouteSnapshot? = null
        var trackRouted: AudioDeviceInfo? = null
        var inputRouted: AudioDeviceInfo? = null
        var initialOutType: Int? = null
        var initialInType: Int? = null
        var nonA2dpFlagged = false
        var outRouteChangedFlagged = false
        var inRouteChangedFlagged = false
        var error: Throwable? = null
        var cancelled = false

        fun emit(phase: String, index: Int, message: String) {
            try {
                onProgress(ProgressEvent(phase, index, total, message))
            } catch (t: Throwable) {
                // 进度回调失败不应中断音频线程
                Log.w(TAG, "进度回调异常: ${t.javaClass.simpleName}")
            }
        }

        fun safeTrackRouted(tr: AudioTrack?): AudioDeviceInfo? =
            try { tr?.routedDevice } catch (_: Throwable) { null }

        fun safeRecordRouted(rec: AudioRecord?): AudioDeviceInfo? =
            try { rec?.routedDevice } catch (_: Throwable) { null }

        /** 回读实际路由并打质量标记（非 A2DP、路由变化）。 */
        fun noteRoutes() {
            val out = safeTrackRouted(track)
            if (out != null) trackRouted = out
            val inp = safeRecordRouted(record)
            if (inp != null) inputRouted = inp

            val outType = trackRouted?.type ?: snapshot?.outputDevice?.type
            if (outType != null) {
                if (initialOutType == null) initialOutType = outType
                if (!nonA2dpFlagged && !isBluetoothAudio(outType)) {
                    nonA2dpFlagged = true
                    flags.add("非 A2DP 输出（实际：${typeLabel(outType)}）")
                }
                val init = initialOutType
                if (!outRouteChangedFlagged && init != null && outType != init) {
                    outRouteChangedFlagged = true
                    flags.add("路由变化：输出 ${typeLabel(init)}→${typeLabel(outType)}")
                }
            }
            val inType = inputRouted?.type ?: snapshot?.inputDevice?.type
            if (inType != null) {
                if (initialInType == null) initialInType = inType
                val initIn = initialInType
                if (!inRouteChangedFlagged && initIn != null && inType != initIn) {
                    inRouteChangedFlagged = true
                    flags.add("路由变化：输入 ${typeLabel(initIn)}→${typeLabel(inType)}")
                }
            }
        }

        try {
            emit("prep", 0, "检查音频路由与权限…")
            if (appContext.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                throw SecurityException("未授予录音权限（RECORD_AUDIO），请在系统设置中允许麦克风权限后重试。")
            }
            if (am.mode != AudioManager.MODE_NORMAL) {
                throw IllegalStateException("手机当前处于通话/通信音频模式（mode=${am.mode}），请结束通话后再测量。")
            }
            @Suppress("DEPRECATION")
            if (am.isBluetoothScoOn) {
                throw IllegalStateException("蓝牙通话（SCO）通道正在使用，请挂断后重试。")
            }

            val snap = buildSnapshot(cfg.rangeId)
            snapshot = snap
            sampleRate = snap.info.sampleRate
            initialOutType = snap.outputDevice?.type
            initialInType = snap.inputDevice?.type
            Log.i(
                TAG,
                "measure 开始: range=${cfg.rangeId}, 输出=${typeLabelOrNull(snap.outputDevice)}, A2DP=${snap.a2dpDevice != null}, " +
                    "输入=${typeLabelOrNull(snap.inputDevice)}, 计划采样率=$sampleRate, 音源候选=${snap.info.sourceUsed}, " +
                    "媒体音量=${snap.info.mediaVolume}/${snap.info.mediaVolumeMax}, 输出采样率=${snap.info.supportedOutputRates}, 输入采样率=${snap.info.supportedInputRates}"
            )
            if (cfg.rangeId == "40k" && sampleRate != 96000) {
                flags.add("40k 档未获得 96 kHz（实际 $sampleRate Hz），20 kHz 以上未覆盖")
            }
            if (cfg.rangeId != "40k" && sampleRate != cfg.sampleRate) {
                flags.add("采用采样率 ${sampleRate} Hz（请求 ${cfg.sampleRate} Hz）")
            }
            // 没有 A2DP 输出设备：直接打标记（后续若实际路由不同，由 noteRoutes 补充/更新信息）
            if (snap.a2dpDevice == null) {
                val t = snap.outputDevice?.type
                if (t != null && !isBluetoothAudio(t)) {
                    nonA2dpFlagged = true
                    flags.add("非 A2DP 输出（实际：${typeLabel(t)}）")
                }
            }

            // 音频焦点（USAGE_MEDIA）：丢失焦点视为本次测量被打断；失败不阻塞测量
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            val focusHandler = Handler(Looper.getMainLooper())
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs)
                .setAcceptsDelayedFocusGain(false)
                .setWillPauseWhenDucked(false)
                .setOnAudioFocusChangeListener({ change ->
                    if (change == AudioManager.AUDIOFOCUS_LOSS ||
                        change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT ||
                        change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK
                    ) {
                        focusLost = true
                        Log.w(TAG, "音频焦点丢失: change=$change")
                    }
                }, focusHandler)
                .build()
            focusRequest = req
            val focusGranted = am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            if (!focusGranted) flags.add("未获得音频焦点（可能与其他应用混音）")
            Log.i(TAG, "音频焦点: ${if (focusGranted) "已获得" else "未获得（继续测量）"}")

            // 系统媒体音量保持用户当前值：不调用 setStreamVolume。
            // 原因（真机实测）：向 150 拉满会被 MIUI「安全音量警告」弹窗（SafeWarningActivity）拦截，
            // 音量读回不变且弹窗会抢焦点/干扰测量。自动电平只调数字播放峰值 playPeakDbfs。
            val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val volNow = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            Log.i(TAG, "媒体音量保持用户当前值: $volNow / $maxVol（不修改系统音量）")

            // 录音通道：音源回退 + 钉首选输入
            emit("prep", 0, "打开录音通道（音源：${snap.info.sourceUsed}）…")
            val recSetup = createRecord(snap, sampleRate, flags)
            record = recSetup.record
            synchronized(stateLock) { activeRecord = recSetup.record }
            sourceName = recSetup.sourceName
            inputRouted = recSetup.routedDevice
            Log.i(TAG, "录音通道就绪: source=$sourceName, sr=$sampleRate, routed=${typeLabelOrNull(inputRouted)}")

            // 播放通道：USAGE_MEDIA + 钉 A2DP
            emit("prep", 0, "打开播放通道（A2DP）…")
            val trSetup = createTrack(sampleRate, snap, flags)
            track = trSetup.track
            synchronized(stateLock) { activeTrack = trSetup.track }
            val channels = trSetup.channels
            trackRouted = trSetup.routedDevice
            Log.i(TAG, "播放通道就绪: sr=$sampleRate, 声道=$channels, routed=${typeLabelOrNull(trackRouted)}, 播放声道=${channelMaskDesc(cfg.playChannels)}")
            if (channels == 1 && cfg.playChannels != 3) {
                flags.add("播放通道为单声道，左右声道无法分离")
            }
            if (channels >= 2 && cfg.playChannels == 3) {
                // 双声道同时播放：确认左右两路都有信号（approximate，只在日志里体现）
                Log.i(TAG, "播放声道: 双声道同时（左+右）")
            }
            noteRoutes()

            // 1) 环境底噪（≥1 s，不播放）
            emit("level", 0, "测量环境底噪（约 1.2 秒，请保持安静）…")
            val ambient = captureAmbient(recSetup.record, sampleRate,
                (sampleRate * 1200L / 1000L).toInt())
            ambientDbfs = rmsDbfs(ambient)
            Log.i(TAG, "环境底噪: RMS=${fmtDb(ambientDbfs)} dBFS, 采样=${ambient.size}")

            // 2) 自动最大不失真电平：媒体音量保持用户当前值，只调数字播放峰值逼近目标录音峰值
            var candidate = LEVEL_START_DBFS
            var lastCandidate = candidate
            var lastPeak = Double.NaN
            var lastClipped = false
            var accepted = false
            for (iter in 1..LEVEL_MAX_ITER) {
                throwIfAborted()
                lastCandidate = candidate
                emit("level", 0, "自动电平 $iter/$LEVEL_MAX_ITER（数字峰值 ${fmtDb(candidate)} dBFS）…")
                val probeCfg = cfg.copy(
                    f0 = PROBE_F0, f1 = PROBE_F1, seconds = PROBE_SECONDS,
                    sampleRate = sampleRate, playPeakDbfs = candidate,
                    sweepCount = 1, alternating = false,
                )
                val probeMono = generateSweepChecked(probeCfg, SweepDirection.UP)
                val probePcm = toTrackChannels(probeMono, channels, cfg.playChannels)
                val probeOut = captureAndPlay(
                    record = recSetup.record, track = trSetup.track, sr = sampleRate, channels = channels,
                    pcm = probePcm, leadInMs = PROBE_LEAD_MS, tailMs = PROBE_TAIL_MS, extraMs = PROBE_EXTRA_MS,
                )
                trackRouted = probeOut.trackRouted ?: trackRouted
                inputRouted = probeOut.recordRouted ?: inputRouted
                noteRoutes()
                val probeRec = probeOut.samples
                val peak = peakAbs(probeRec)
                val peakDb = peakDbfs(peak)
                val clipped = countClipped(probeRec) > 0
                lastPeak = peakDb
                lastClipped = clipped
                Log.i(
                    TAG,
                    "电平探测 #$iter: 数字峰值=${fmtDb(candidate)} dBFS -> 录音峰值=${fmtDb(peakDb)} dBFS, 削波=$clipped, 采样=${probeRec.size}"
                )
                if (!clipped && peakDb >= LEVEL_ACCEPT_LOW_DBFS && peakDb <= LEVEL_CEILING_DBFS) {
                    accepted = true
                    break
                }
                var delta = LEVEL_TARGET_DBFS - peakDb
                if (clipped) delta -= 3.0 else if (peakDb > LEVEL_CEILING_DBFS) delta -= 1.0
                val next = (candidate + delta).coerceIn(LEVEL_MIN_CANDIDATE_DBFS, LEVEL_MAX_CANDIDATE_DBFS)
                if (abs(next - candidate) < 0.05) {
                    Log.i(TAG, "电平探测已达候选边界: candidate=${fmtDb(candidate)}, peak=${fmtDb(peakDb)}")
                    candidate = next
                    break
                }
                candidate = next
            }
            if (lastPeak.isNaN()) {
                throw IllegalStateException("电平探测没有得到有效录音，无法确定播放电平；请检查麦克风是否被占用。")
            }
            val hot = lastClipped || lastPeak > LEVEL_CEILING_DBFS
            val reachedMax = lastCandidate >= LEVEL_MAX_CANDIDATE_DBFS - 0.05
            if (hot) {
                // 最后一轮仍削波/过冲：按线性估计降到目标再额外留 3 dB
                appliedPlayPeak = (lastCandidate + (LEVEL_TARGET_DBFS - lastPeak) - 3.0)
                    .coerceIn(LEVEL_MIN_CANDIDATE_DBFS, LEVEL_MAX_CANDIDATE_DBFS)
                flags.add("电平探测未完全收敛，已按保守值降低播放峰值")
            } else {
                appliedPlayPeak = (lastCandidate - FINAL_HEADROOM_DB)
                    .coerceIn(LEVEL_MIN_CANDIDATE_DBFS, LEVEL_MAX_CANDIDATE_DBFS)
                // 系统音量保持用户设置：达不到目标只给温和提示，不再抛错/中断。
                // 实测 -17.7 dBFS 的录音峰值配 -71.9 dBFS 底噪，DSP 侧 SNR 约 64 dB，完全够用，
                // 所以"录音电平偏低"只在探测峰值 < -26 dBFS 时提示；不再判不可测/抛异常。
                if (lastPeak < LEVEL_LOW_WARN_DBFS) {
                    flags.add("录音电平偏低（探测峰值约 ${fmtDb(lastPeak)} dBFS），可调高媒体或耳机音量后重测")
                } else if (lastPeak < LEVEL_ACCEPT_LOW_DBFS && reachedMax) {
                    // 数字电平已到 0 dBFS 上限，仍未到 -8 dBFS 的目标下限：接受本次测量，给中性提示
                    flags.add(
                        "数字播放电平已到 0 dBFS 上限，录音峰值约 ${fmtDb(lastPeak)} dBFS；本次仍可测量，" +
                            "想更接近 -6 dBFS 可调高媒体或耳机音量"
                    )
                }
            }
            Log.i(
                TAG,
                "自动电平完成: accepted=$accepted, 探测峰值=${fmtDb(lastPeak)} dBFS, 最终数字峰值=${fmtDb(appliedPlayPeak)} dBFS, " +
                    "候选范围=[${fmtDb(LEVEL_MIN_CANDIDATE_DBFS)}, ${fmtDb(LEVEL_MAX_CANDIDATE_DBFS)}] dBFS, 达到上限=$reachedMax, " +
                    "媒体音量(保持)=${am.getStreamVolume(AudioManager.STREAM_MUSIC)}/${am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}"
            )
            emit("level", 0, "电平已锁定（数字峰值 ${fmtDb(appliedPlayPeak)} dBFS），开始正式扫频…")

            val usedCfg = cfg.copy(
                playPeakDbfs = appliedPlayPeak,
                sampleRate = sampleRate,
                sweepCount = total,
            )

            // 3) 正式扫频：每次独立录音（前导 0.35 s + 扫频 + 尾音 1.25 s）
            for (i in 0 until total) {
                throwIfAborted()
                val dir = if (cfg.alternating && i % 2 == 1) SweepDirection.DOWN else SweepDirection.UP
                val dirLabel = if (dir == SweepDirection.UP) "上扫" else "下扫"
                emit("sweep", i + 1, "第 ${i + 1}/$total 次扫频（$dirLabel）…")
                val sweepStart = SystemClock.elapsedRealtime()
                val sweepMono = generateSweepChecked(usedCfg, dir)
                val sweepPcm = toTrackChannels(sweepMono, channels, cfg.playChannels)
                val outcome = captureAndPlay(
                    record = recSetup.record, track = trSetup.track, sr = sampleRate, channels = channels,
                    pcm = sweepPcm, leadInMs = LEAD_IN_MS, tailMs = TAIL_MS, extraMs = EXTRA_CAPTURE_MS,
                )
                trackRouted = outcome.trackRouted ?: trackRouted
                inputRouted = outcome.recordRouted ?: inputRouted
                noteRoutes()
                val rec = outcome.samples
                val peak = peakAbs(rec)
                if (peak > maxPeak) maxPeak = peak
                val clipped = countClipped(rec)
                if (clipped > 0) flags.add("削波（第 ${i + 1} 次扫频，$clipped 点达到满量程）")
                recordings.add(rec)
                directions.add(dir)
                Log.i(
                    TAG,
                    "扫频 #${i + 1}/$total 完成: dir=$dirLabel, 录音采样=${rec.size} (${fmtSec(rec.size, sampleRate)} s), " +
                        "峰值=${fmtDb(peakDbfs(peak))} dBFS, 削波点=$clipped, 用时=${SystemClock.elapsedRealtime() - sweepStart} ms, " +
                        "输出路由=${typeLabelOrNull(trackRouted)}, 输入路由=${typeLabelOrNull(inputRouted)}"
                )
            }
            if (directions.isNotEmpty() && peakDbfs(maxPeak) > LEVEL_CEILING_DBFS) {
                flags.add("录音峰值偏高（约 ${fmtDb(peakDbfs(maxPeak))} dBFS，超过 ${fmtDb(LEVEL_CEILING_DBFS)} dBFS 目标上限）")
            }
            emit("done", total, "测量完成")
        } catch (e: CancelledException) {
            cancelled = true
            Log.i(TAG, "measure 已取消: 已完成扫频 ${directions.size}/$total")
        } catch (e: FocusLostException) {
            error = IllegalStateException("音频焦点被其他应用抢占，测量已中止；请关闭其他播放/录音应用后重试。", e)
        } catch (t: Throwable) {
            if (cancelRequested) {
                // 例如 release() 在测量中释放资源导致的异常：按取消处理
                cancelled = true
                Log.i(TAG, "measure 中止（已请求取消，忽略异常 ${t.javaClass.simpleName}）")
            } else {
                error = t
                Log.e(TAG, "measure 失败: ${t.javaClass.simpleName}: ${t.message}")
            }
        } finally {
            try {
                synchronized(stateLock) {
                    activeRecord?.let { r ->
                        runCatching { r.stop() }
                        runCatching { r.release() }
                    }
                    activeTrack?.let { t ->
                        runCatching { t.stop() }
                        runCatching { t.release() }
                    }
                    activeRecord = null
                    activeTrack = null
                }
            } catch (_: Throwable) {
            }
            record = null
            track = null
            if (focusRequest != null) {
                try { am.abandonAudioFocusRequest(focusRequest) } catch (_: Throwable) {}
            }
            Log.i(TAG, "measure 结束: cancelled=$cancelled, 录音次数=${directions.size}, 用时=${SystemClock.elapsedRealtime() - measureStart} ms")
        }

        error?.let { throw it }

        val actualCount = directions.size
        val finalUsedCfg = cfg.copy(
            playPeakDbfs = appliedPlayPeak,
            sampleRate = sampleRate,
            sweepCount = actualCount,
        )
        val route = finalRoute(snapshot, sampleRate, sourceName, trackRouted, inputRouted)
        val recordedPeakDbfs = if (actualCount == 0) Double.NaN else peakDbfs(maxPeak)
        val result = CaptureResult(
            recordings = recordings.toList(),
            directions = directions.toList(),
            usedConfig = finalUsedCfg,
            route = route,
            qualityFlags = flags.toList(),
            ambientDbfs = ambientDbfs,
            recordedPeakDbfs = recordedPeakDbfs,
            elapsedMs = SystemClock.elapsedRealtime() - measureStart,
            cancelled = cancelled,
        )
        Log.i(
            TAG,
            "measure 返回: cancelled=$cancelled, 扫频=$actualCount/$total, ambient=${fmtDb(ambientDbfs)} dBFS, " +
                "recordedPeak=${fmtDb(recordedPeakDbfs)} dBFS, sr=$sampleRate, source=$sourceName, flags=$flags"
        )
        return result
    }

    override fun cancel() {
        cancelRequested = true
        Log.i(TAG, "cancel() 已请求")
    }

    override fun release() {
        cancelRequested = true
        try {
            synchronized(stateLock) {
                activeRecord?.let { r ->
                    runCatching { r.stop() }
                    runCatching { r.release() }
                }
                activeTrack?.let { t ->
                    runCatching { t.stop() }
                    runCatching { t.release() }
                }
                activeRecord = null
                activeTrack = null
            }
        } catch (_: Throwable) {
        }
        Log.i(TAG, "release() 完成")
    }

    // ---------------- 路由与设备 ----------------

    private data class RouteSnapshot(
        val info: AudioRouteInfo,
        val a2dpDevice: AudioDeviceInfo?,
        val outputDevice: AudioDeviceInfo?,
        val inputDevice: AudioDeviceInfo?,
    )

    /**
     * 只读枚举当前设备，不做任何音频写入。
     * 输出：优先 A2DP（或 LE 音频），没有则扬声器/听筒。
     * 输入：优先内置麦；没有内置麦时用 USB 麦（不选 SCO/蓝牙麦）。
     * 40k 档：输入、输出都支持 96 kHz 才取 96k，否则 48k；20k 档：48k 优先。
     */
    private fun buildSnapshot(rangeId: String): RouteSnapshot {
        val outs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
        val ins = am.getDevices(AudioManager.GET_DEVICES_INPUTS).toList()
        val a2dp = outs.firstOrNull { isBluetoothAudio(it.type) }
        val output = a2dp
            ?: outs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            ?: outs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
            ?: outs.firstOrNull()
        val builtin = ins.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
        val usb = ins.firstOrNull { it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET }
            ?: ins.firstOrNull { it.type == AudioDeviceInfo.TYPE_USB_HEADSET }
        val input = builtin ?: usb
        val outRates = output?.sampleRates?.toList()?.sorted()?.distinct() ?: emptyList()
        val inRates = input?.sampleRates?.toList()?.sorted()?.distinct() ?: emptyList()
        val sr = chooseSampleRate(rangeId, outRates, inRates)
        val vol = runCatching { am.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(0)
        val volMax = runCatching { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(0)
        val info = AudioRouteInfo(
            outputName = deviceLabel(output),
            isA2dp = a2dp != null,
            inputName = deviceLabel(input, "默认输入（未枚举到麦克风）"),
            isBuiltinMic = input?.type == AudioDeviceInfo.TYPE_BUILTIN_MIC,
            isUsb = input != null && isUsbInput(input.type),
            sampleRate = sr,
            sourceUsed = plannedSources().first().second,
            supportedInputRates = inRates,
            supportedOutputRates = outRates,
            mediaVolume = vol,
            mediaVolumeMax = volMax,
        )
        return RouteSnapshot(info, a2dp, output, input)
    }

    private fun chooseSampleRate(rangeId: String, outRates: List<Int>, inRates: List<Int>): Int {
        if (rangeId == "40k") {
            return if (96000 in outRates && 96000 in inRates) 96000 else 48000
        }
        val out48 = outRates.isEmpty() || 48000 in outRates
        val in48 = inRates.isEmpty() || 48000 in inRates
        if (out48 && in48) return 48000
        if (44100 in outRates && 44100 in inRates) return 44100
        return 48000
    }

    /** 音源优先级：UNPROCESSED（设备声明支持）→ VOICE_RECOGNITION → MIC；绝不使用 VOICE_COMMUNICATION。 */
    private fun plannedSources(): List<Pair<Int, String>> {
        val unprocessed = try {
            am.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
        } catch (_: Throwable) {
            false
        }
        val list = ArrayList<Pair<Int, String>>(3)
        if (unprocessed) list.add(MediaRecorder.AudioSource.UNPROCESSED to "UNPROCESSED")
        list.add(MediaRecorder.AudioSource.VOICE_RECOGNITION to "VOICE_RECOGNITION")
        list.add(MediaRecorder.AudioSource.MIC to "MIC")
        return list
    }

    private fun isBluetoothAudio(type: Int): Boolean =
        type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
            type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
            type == AudioDeviceInfo.TYPE_BLE_BROADCAST

    private fun isUsbInput(type: Int): Boolean =
        type == AudioDeviceInfo.TYPE_USB_DEVICE || type == AudioDeviceInfo.TYPE_USB_HEADSET

    private fun typeLabelOrNull(dev: AudioDeviceInfo?): String = dev?.let { typeLabel(it.type) } ?: "未知"

    private fun typeLabel(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "蓝牙 A2DP"
        AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_BLE_BROADCAST -> "蓝牙 LE 音频"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "手机扬声器"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE -> "手机扬声器（安全）"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "听筒"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "有线耳麦"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "有线耳机"
        AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL -> "有线音频"
        AudioDeviceInfo.TYPE_USB_DEVICE -> "USB 音频"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "USB 耳麦"
        AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB 配件"
        AudioDeviceInfo.TYPE_BUILTIN_MIC -> "内置麦克风"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "蓝牙 SCO"
        AudioDeviceInfo.TYPE_TELEPHONY -> "电话音频"
        AudioDeviceInfo.TYPE_FM -> "FM"
        AudioDeviceInfo.TYPE_FM_TUNER -> "FM 调谐器"
        AudioDeviceInfo.TYPE_REMOTE_SUBMIX -> "远程子混音"
        AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_HDMI_EARC -> "HDMI"
        AudioDeviceInfo.TYPE_DOCK, AudioDeviceInfo.TYPE_DOCK_ANALOG -> "底座"
        AudioDeviceInfo.TYPE_HEARING_AID -> "助听器"
        AudioDeviceInfo.TYPE_AUX_LINE -> "AUX"
        else -> "音频设备($type)"
    }

    /** 产品名 + 中文类型；没有产品名时只用中文类型；MAC 样式字符串会被替换。不把地址写进名称。 */
    private fun deviceLabel(dev: AudioDeviceInfo?, empty: String = "未检测到"): String {
        if (dev == null) return empty
        val type = typeLabel(dev.type)
        val raw = try { dev.productName?.toString() ?: "" } catch (_: Throwable) { "" }
        val name = sanitizeName(raw)
        return if (name.isBlank() || name.equals(type, ignoreCase = true)) type else "$name（$type）"
    }

    private fun sanitizeName(raw: String): String {
        var s = raw.trim()
        s = s.replace(Regex("(?i)([0-9a-f]{2}[:-]){5}[0-9a-f]{2}"), "蓝牙设备")
        if (s.length > 40) s = s.take(40) + "…"
        return s
    }

    private fun finalRoute(
        snapshot: RouteSnapshot?,
        sampleRate: Int,
        sourceName: String,
        trackRouted: AudioDeviceInfo?,
        inputRouted: AudioDeviceInfo?,
    ): AudioRouteInfo {
        val base = snapshot?.info ?: AudioRouteInfo()
        val vol = runCatching { am.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(base.mediaVolume)
        val volMax = runCatching { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(base.mediaVolumeMax)
        val outType = trackRouted?.type
        val inType = inputRouted?.type
        return base.copy(
            outputName = if (trackRouted != null) deviceLabel(trackRouted) else base.outputName,
            isA2dp = if (outType != null) isBluetoothAudio(outType) else base.isA2dp,
            inputName = if (inputRouted != null) deviceLabel(inputRouted) else base.inputName,
            isBuiltinMic = if (inType != null) inType == AudioDeviceInfo.TYPE_BUILTIN_MIC else base.isBuiltinMic,
            isUsb = if (inType != null) isUsbInput(inType) else base.isUsb,
            sampleRate = sampleRate,
            sourceUsed = sourceName.ifBlank { base.sourceUsed },
            mediaVolume = vol,
            mediaVolumeMax = volMax,
        )
    }

    // ---------------- 通道创建 ----------------

    private class RecordSetup(
        val record: AudioRecord,
        val sourceName: String,
        val routedDevice: AudioDeviceInfo?,
    )

    private class TrackSetup(
        val track: AudioTrack,
        val channels: Int,
        val routedDevice: AudioDeviceInfo?,
    )

    /**
     * 依次尝试 UNPROCESSED → VOICE_RECOGNITION → MIC；每个音源先钉首选输入（内置麦/USB 麦），
     * 失败再退回默认输入。不创建任何 AEC/NS/AGC 效果器。验证用的一次 start/stop 后立即停止，
     * 之后每次采集自行 start/stop。
     */
    private fun createRecord(snap: RouteSnapshot, sr: Int, flags: MutableSet<String>): RecordSetup {
        val sources = plannedSources()
        val preferred = snap.inputDevice
        val failures = ArrayList<String>()
        var securityFailure: SecurityException? = null
        for ((source, name) in sources) {
            val attempts = if (preferred != null) listOf(true, false) else listOf(false)
            for (usePreferred in attempts) {
                var rec: AudioRecord? = null
                try {
                    val fmt = AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sr)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .build()
                    val minBuf = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                    if (minBuf <= 0) throw IllegalStateException("AudioRecord.getMinBufferSize 返回 $minBuf")
                    val bufBytes = maxOf(minBuf * 2, sr * 2 * 250 / 1000) // ≥0.25 s，保证阻塞读不丢数据
                    val r = AudioRecord.Builder()
                        .setAudioSource(source)
                        .setAudioFormat(fmt)
                        .setBufferSizeInBytes(bufBytes)
                        .build()
                    rec = r
                    if (r.state != AudioRecord.STATE_INITIALIZED) {
                        throw IllegalStateException("AudioRecord 初始化失败（state=${r.state}）")
                    }
                    if (usePreferred && preferred != null) {
                        val ok = r.setPreferredDevice(preferred)
                        Log.i(TAG, "AudioRecord.setPreferredDevice(${typeLabel(preferred.type)}): $ok")
                    }
                    r.startRecording()
                    if (r.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                        throw IllegalStateException("AudioRecord 未能进入录音状态（recordingState=${r.recordingState}）")
                    }
                    val routed = try { r.routedDevice } catch (_: Throwable) { null }
                    val routedLabel = typeLabelOrNull(routed)
                    Log.i(
                        TAG,
                        "录音候选通过: source=$name, sr=$sr, 指定输入=${if (usePreferred && preferred != null) typeLabel(preferred.type) else "默认"}, routed=$routedLabel"
                    )
                    runCatching { r.stop() }
                    if (usePreferred && preferred != null && routed != null && routed.type != preferred.type) {
                        flags.add("输入路由与预期不同（实际：$routedLabel）")
                    }
                    if (routed?.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {
                        flags.add("输入被路由到蓝牙 SCO，可能干扰 A2DP 播放")
                    }
                    if (!usePreferred && preferred != null) {
                        flags.add("未能钉住首选输入（${typeLabel(preferred.type)}），已使用默认输入")
                    }
                    if (name != sources.first().second) {
                        flags.add("音源回退：${sources.first().second}→$name")
                    }
                    return RecordSetup(r, name, routed)
                } catch (e: SecurityException) {
                    securityFailure = e
                    failures.add("$name：权限不足（${e.message ?: "SecurityException"}）")
                    runCatching { rec?.release() }
                } catch (t: Throwable) {
                    failures.add("$name${if (usePreferred) "（指定输入）" else "（默认输入）"}：${t.message ?: t.javaClass.simpleName}")
                    runCatching { rec?.release() }
                }
            }
        }
        if (securityFailure != null) {
            throw SecurityException("无法开始录音：录音权限（RECORD_AUDIO）不足或被系统拒绝。", securityFailure)
        }
        throw IllegalStateException("无法创建可用的录音通道（采样率 $sr Hz）。已尝试：${failures.joinToString("；")}")
    }

    /**
     * 播放通道：USAGE_MEDIA + CONTENT_TYPE_MUSIC，MODE_STREAM，优先立体声（音乐输出/A2DP 常用），
     * 失败改单声道；先 pin 首选输出（A2DP），失败退回默认输出。创建后不立即 play，由采集流程 play。
     */
    private fun createTrack(sr: Int, snap: RouteSnapshot, flags: MutableSet<String>): TrackSetup {
        val preferred = snap.outputDevice
        val failures = ArrayList<String>()
        val channelOptions = listOf(2 to AudioFormat.CHANNEL_OUT_STEREO, 1 to AudioFormat.CHANNEL_OUT_MONO)
        for ((channels, mask) in channelOptions) {
            val attempts = if (preferred != null) listOf(true, false) else listOf(false)
            for (usePreferred in attempts) {
                var tr: AudioTrack? = null
                try {
                    val attrs = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                    val fmt = AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sr)
                        .setChannelMask(mask)
                        .build()
                    val minBuf = AudioTrack.getMinBufferSize(sr, mask, AudioFormat.ENCODING_PCM_16BIT)
                    if (minBuf <= 0) throw IllegalStateException("AudioTrack.getMinBufferSize 返回 $minBuf")
                    val bufBytes = maxOf(minBuf * 2, sr * channels * 2 * 200 / 1000) // ≥0.2 s，非阻塞写入按实时节奏
                    val t = AudioTrack.Builder()
                        .setAudioAttributes(attrs)
                        .setAudioFormat(fmt)
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .setBufferSizeInBytes(bufBytes)
                        .build()
                    tr = t
                    if (t.state != AudioTrack.STATE_INITIALIZED) {
                        throw IllegalStateException("AudioTrack 初始化失败（state=${t.state}）")
                    }
                    if (usePreferred && preferred != null) {
                        val ok = t.setPreferredDevice(preferred)
                        Log.i(TAG, "AudioTrack.setPreferredDevice(${typeLabel(preferred.type)}): $ok")
                    }
                    val routed = try { t.routedDevice } catch (_: Throwable) { null }
                    Log.i(
                        TAG,
                        "播放通道候选通过: sr=$sr, 声道=$channels, 指定输出=${if (usePreferred && preferred != null) typeLabel(preferred.type) else "默认"}, routed=${typeLabelOrNull(routed)}"
                    )
                    if (!usePreferred && preferred != null) {
                        flags.add("未能钉住首选输出（${typeLabel(preferred.type)}），已使用默认输出")
                    }
                    return TrackSetup(t, channels, routed)
                } catch (t: Throwable) {
                    failures.add("${channels} 声道${if (usePreferred) "（指定输出）" else "（默认输出）"}：${t.message ?: t.javaClass.simpleName}")
                    runCatching { tr?.release() }
                }
            }
        }
        throw IllegalStateException("无法创建可用的播放通道（采样率 $sr Hz）。已尝试：${failures.joinToString("；")}")
    }

    // ---------------- 采集/播放核心 ----------------

    private class ReadState {
        @Volatile var count: Int = 0
        @Volatile var error: Throwable? = null
    }

    private class CaptureOutcome(
        val samples: ShortArray,
        val trackRouted: AudioDeviceInfo?,
        val recordRouted: AudioDeviceInfo?,
    )

    private class CancelledException : RuntimeException("cancelled") {
        override fun fillInStackTrace(): Throwable = this
    }

    private class FocusLostException : RuntimeException("focus lost") {
        override fun fillInStackTrace(): Throwable = this
    }

    private fun throwIfAborted() {
        if (cancelRequested) throw CancelledException()
        if (focusLost) throw FocusLostException()
    }

    /** 可取消睡眠：每 50 ms 检查取消/焦点标志，保证 cancel() 后 1–2 s 内返回。 */
    private fun sleepAbortable(ms: Long) {
        var remaining = ms
        while (remaining > 0) {
            throwIfAborted()
            val step = minOf(remaining, CANCEL_POLL_MS)
            try {
                Thread.sleep(step)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                throw CancelledException()
            }
            remaining -= step
        }
        throwIfAborted()
    }

    private fun generateSweepChecked(cfg: SweepConfig, dir: SweepDirection): ShortArray {
        try {
            val s = Dsp.generateSweep(cfg, dir)
            if (s.isEmpty()) throw IllegalStateException("结果为空")
            return s
        } catch (t: Throwable) {
            throw IllegalStateException("生成扫频信号失败：${t.message ?: t.javaClass.simpleName}", t)
        }
    }

    private fun startRecordingChecked(record: AudioRecord) {
        try {
            record.startRecording()
        } catch (t: Throwable) {
            throw IllegalStateException("启动录音失败：${t.message ?: t.javaClass.simpleName}", t)
        }
        if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            throw IllegalStateException("录音未能启动（recordingState=${record.recordingState}）。")
        }
    }

    private fun startPlaybackChecked(track: AudioTrack) {
        try {
            track.play()
        } catch (t: Throwable) {
            throw IllegalStateException("启动播放失败：${t.message ?: t.javaClass.simpleName}", t)
        }
        if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
            throw IllegalStateException("播放未能启动（playState=${track.playState}）。")
        }
    }

    /** 录 ≥1 s 底噪（不播放）；只做阻塞读，结束后停止录音。 */
    private fun captureAmbient(record: AudioRecord, sr: Int, targetSamples: Int): ShortArray {
        val out = ShortArray(targetSamples)
        val buf = ShortArray(maxOf(1024, sr / 20))
        try {
            throwIfAborted()
            startRecordingChecked(record)
            var total = 0
            while (total < targetSamples) {
                throwIfAborted()
                val want = minOf(buf.size, targetSamples - total)
                val n = record.read(buf, 0, want, AudioRecord.READ_BLOCKING)
                if (n < 0) throw IllegalStateException("底噪采集读取失败（错误码 $n）。")
                if (n == 0) continue
                System.arraycopy(buf, 0, out, total, n)
                total += n
            }
            return out
        } finally {
            runCatching { record.stop() }
        }
    }

    /**
     * 一次"录音 + 播放"：阻塞读线程先开始录，前导 leadInMs 后 play，写出 pcm（MODE_STREAM 非阻塞写，
     * 按实时节奏），扫频时长到后再录 tailMs 后停止。录音容量 = leadIn + 扫频 + tail + extra，
     * 正式扫频参数下总容量 = (T + 2.8) s ≥ 任务要求的 (0.3+T+1.5+1) s。
     * 返回按实际读到的采样截断的单声道 PCM（含前导与尾音）。
     */
    private fun captureAndPlay(
        record: AudioRecord,
        track: AudioTrack,
        sr: Int,
        channels: Int,
        pcm: ShortArray,
        leadInMs: Long,
        tailMs: Long,
        extraMs: Long,
    ): CaptureOutcome {
        val frames = pcm.size / channels
        if (frames <= 0) throw IllegalStateException("播放信号为空（扫频生成失败）。")
        val sweepMs = frames * 1000.0 / sr
        val capacity = ceil((leadInMs + sweepMs + tailMs + extraMs) * sr / 1000.0)
            .toInt().coerceAtLeast(frames + 1024)
        val dest = ShortArray(capacity)
        val state = ReadState()
        val stop = AtomicBoolean(false)
        val reader = Thread({
            val buf = ShortArray(maxOf(1024, sr / 20))
            var total = 0
            try {
                while (!stop.get() && total < capacity) {
                    val want = minOf(buf.size, capacity - total)
                    val n = record.read(buf, 0, want, AudioRecord.READ_BLOCKING)
                    if (n < 0) {
                        // stop 之后的错误码是正常退出信号
                        if (!stop.get()) state.error = IllegalStateException("录音读取失败（错误码 $n）。")
                        break
                    }
                    if (n == 0) continue
                    System.arraycopy(buf, 0, dest, total, n)
                    total += n
                    state.count = total
                }
            } catch (t: Throwable) {
                if (!stop.get()) state.error = t
            } finally {
                state.count = total
            }
        }, "BtFrAudio-reader")
        reader.isDaemon = true
        var routedOut: AudioDeviceInfo? = null
        var routedIn: AudioDeviceInfo? = null

        try {
            throwIfAborted()
            startRecordingChecked(record)
            routedIn = try { record.routedDevice } catch (_: Throwable) { null }
            reader.start()
            // 前导：先录约 0.35 s 环境声
            sleepAbortable(leadInMs)
            throwIfAborted()
            startPlaybackChecked(track)
            routedOut = try { track.routedDevice } catch (_: Throwable) { null }
            val playStart = SystemClock.elapsedRealtime()
            val chunkShorts = 2048 * channels
            var offset = 0
            while (offset < pcm.size) {
                throwIfAborted()
                val n = track.write(pcm, offset, minOf(chunkShorts, pcm.size - offset), AudioTrack.WRITE_NON_BLOCKING)
                if (n < 0) throw IllegalStateException("播放写入失败（AudioTrack.write 返回 $n）。")
                if (n == 0) {
                    sleepAbortable(4)
                } else {
                    offset += n
                }
            }
            val writtenMs = SystemClock.elapsedRealtime() - playStart
            val remain = sweepMs.toLong() - writtenMs
            if (remain > 0) sleepAbortable(remain)
            // 尾音：扫频结束后再录约 1.25 s
            sleepAbortable(tailMs)
            // 播放进行中/刚结束时回读实际路由（停止后 getRoutedDevice 可能为 null）
            routedOut = (try { track.routedDevice } catch (_: Throwable) { null }) ?: routedOut
            routedIn = (try { record.routedDevice } catch (_: Throwable) { null }) ?: routedIn
        } finally {
            stop.set(true)
            runCatching { record.stop() }
            try {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.stop()
                    track.flush()
                }
            } catch (_: Throwable) {
            }
            try {
                reader.join(1500)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            if (reader.isAlive) Log.w(TAG, "录音读取线程 1.5 s 内未退出（仅保留已读数据）")
        }
        state.error?.let { throw it }
        val n = state.count.coerceIn(0, capacity)
        val samples = if (n >= capacity) dest else dest.copyOf(n)
        return CaptureOutcome(samples, routedOut, routedIn)
    }

    // ---------------- 数值与格式工具 ----------------

    private fun channelMaskDesc(mask: Int): String = when (mask) {
        1 -> "仅左声道"
        2 -> "仅右声道"
        3 -> "双声道同时"
        else -> "mask=$mask"
    }

    /**
     * 单声道扫频转播放声道。
     * playChannels 掩码：1=只左声道，2=只右声道，3=双声道同时。
     * 这样测左耳/右耳时是真正的单声道激励：只有对应一侧发声，麦克风放在耳机旁即可。
     */
    private fun toTrackChannels(mono: ShortArray, channels: Int, playChannels: Int): ShortArray {
        val leftOn = (playChannels and 1) != 0
        val rightOn = (playChannels and 2) != 0
        if (channels == 1) return if (leftOn || rightOn) mono else ShortArray(mono.size)
        val out = ShortArray(mono.size * channels)
        var j = 0
        for (s in mono) {
            var c = 0
            while (c < channels) {
                out[j++] = when {
                    c == 0 -> if (leftOn) s else 0
                    c == 1 -> if (rightOn) s else 0
                    else -> if (leftOn) s else 0 // >2 声道（少见）跟随左声道，避免全静音
                }
                c++
            }
        }
        return out
    }

    private fun peakAbs(samples: ShortArray): Int {
        var p = 0
        for (s in samples) {
            val v = s.toInt()
            val a = if (v < 0) -v else v
            if (a > p) p = a
        }
        return p
    }

    /** 削波点计数：达到满量程（±32767 及以上；含 -32768）。 */
    private fun countClipped(samples: ShortArray): Int {
        var c = 0
        for (s in samples) {
            val v = s.toInt()
            if (v >= CLIP_LEVEL || v <= -CLIP_LEVEL) c++
        }
        return c
    }

    private fun peakDbfs(peak: Int): Double =
        if (peak <= 0) -120.0 else 20.0 * log10(peak / 32768.0)

    private fun rmsDbfs(samples: ShortArray): Double {
        if (samples.isEmpty()) return Double.NaN
        var sum = 0.0
        for (s in samples) {
            val v = s.toDouble()
            sum += v * v
        }
        val rms = sqrt(sum / samples.size)
        return if (rms <= 0.0) -120.0 else 20.0 * log10(rms / 32768.0)
    }

    private fun fmtDb(v: Double): String =
        if (v.isNaN() || v.isInfinite()) "—" else String.format(Locale.US, "%.1f", v)

    private fun fmtSec(samples: Int, sr: Int): String =
        String.format(Locale.US, "%.2f", samples.toDouble() / sr)

    private companion object {
        const val TAG = "BtFrAudio"
        const val CLIP_LEVEL = 32767

        // 正式扫频：前导 0.35 s、尾音 1.25 s、额外容量 1.2 s（总富余 2.8 s ≥ 0.3+1.5+1.0）
        const val LEAD_IN_MS = 350L
        const val TAIL_MS = 1250L
        const val EXTRA_CAPTURE_MS = 1200L

        // 电平探测用短扫频
        const val PROBE_F0 = 40.0
        const val PROBE_F1 = 16000.0
        const val PROBE_SECONDS = 1.5
        const val PROBE_LEAD_MS = 350L
        const val PROBE_TAIL_MS = 1200L
        const val PROBE_EXTRA_MS = 700L

        // 自动电平：不修改系统媒体音量，仅调数字播放峰值（范围 -30..0 dBFS）。
        // 从 -18 dBFS 起，目标录音峰值 -6 dBFS，接受区间 [-8, -3] dBFS；最多探测 3 次；
        // 最终播放峰值再减 0.75 dB 余量（防正式扫频峰值略高而削波）。
        // 到 0 dBFS 仍达不到目标：接受本次测量并给中性提示；探测峰值 < -26 dBFS 才提示"录音电平偏低"。
        const val LEVEL_START_DBFS = -18.0
        const val LEVEL_TARGET_DBFS = -6.0
        const val LEVEL_CEILING_DBFS = -3.0
        const val LEVEL_ACCEPT_LOW_DBFS = -8.0
        const val LEVEL_LOW_WARN_DBFS = -26.0
        const val LEVEL_MAX_ITER = 3
        const val FINAL_HEADROOM_DB = 0.75
        const val LEVEL_MIN_CANDIDATE_DBFS = -30.0
        const val LEVEL_MAX_CANDIDATE_DBFS = 0.0

        const val CANCEL_POLL_MS = 50L
    }
}
