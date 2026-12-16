package io.github.gongkddz.freqdiary.core

/**
 * 测量侧别 = 实际播放声道：
 *  LEFT 只让左声道响；RIGHT 只让右声道响；BOTH 双声道同时响（整体）。
 *  麦克风在耳机旁/两耳中间即可分别收到对应声道的声音。
 */
enum class Side(val label: String) {
    LEFT("左耳"), RIGHT("右耳"), BOTH("整体");

    /** 播放声道掩码：1=左，2=右，3=双声道。 */
    val playChannels: Int
        get() = when (this) {
            LEFT -> 1
            RIGHT -> 2
            BOTH -> 3
        }

    /** 写进结果/备注的描述。 */
    val channelDesc: String
        get() = when (this) {
            LEFT -> "仅左声道"
            RIGHT -> "仅右声道"
            BOTH -> "双声道同时"
        }
}

/** 图表查看的侧别（整体 = 左右功率平均）。 */
enum class ViewSide(val label: String) {
    LEFT("左耳"), RIGHT("右耳"), OVERALL("整体")
}

enum class SweepDirection { UP, DOWN }

/** 一次测量的扫频参数（决定数据如何生成与解释）。 */
data class SweepConfig(
    val rangeId: String = "20k",       // "20k" | "40k"
    val f0: Double = 20.0,
    val f1: Double = 20000.0,
    val seconds: Double = 5.0,
    val sampleRate: Int = 48000,
    val playPeakDbfs: Double = -18.0,  // 实际播放峰值（自动电平后回写）
    val sweepCount: Int = 5,
    val alternating: Boolean = true,
    /** 播放声道掩码：1=左，2=右，3=双声道（由 Side.playChannels 决定）。 */
    val playChannels: Int = 3,
)

data class ProjectEvent(
    val id: String,
    val date: Long,
    val title: String,
    val note: String = "",
)

/** 一个耳机项目。 */
data class Project(
    val id: String,
    val name: String,
    val brand: String = "",
    val model: String = "",
    val type: String = "入耳式",
    val notes: String = "",
    val createdAt: Long,
    val events: List<ProjectEvent> = emptyList(),
    /** side.name -> measurementId，该侧当前参考曲线。 */
    val references: Map<String, String> = emptyMap(),
)

/**
 * 一次测量会话（左耳或右耳）。
 * 频率网格 freq 上保存每次扫频的归一化响应 sweepsDb（dB re 1 kHz），
 * 以及聚合结果 meanDb / ci95（95% 置信半宽）和每点信噪比 snrDb。
 */
data class Measurement(
    val id: String,
    val projectId: String,
    val side: Side,
    val createdAt: Long,
    val config: SweepConfig,
    val freq: List<Double>,
    val sweepsDb: List<List<Double>>,
    val snrDb: List<Double>,
    val meanDb: List<Double>,
    val ci95: List<Double>,
    val mediaVolume: Int = 0,
    val mediaVolumeMax: Int = 0,
    val source: String = "",
    val outputRoute: String = "",
    val inputRoute: String = "",
    val codecNote: String = "",
    val ambientDbfs: Double = Double.NaN,
    val playPeakDbfs: Double = -18.0,
    val recordedPeakDbfs: Double = Double.NaN,
    val qualityFlags: List<String> = emptyList(),
    val notes: String = "",
    val elapsedMs: Long = 0,
) {
    val sweepCount: Int get() = sweepsDb.size
}

// ---------- 共享工具（纯 Kotlin，无 Android 依赖） ----------

fun Double.fmt1(): String = if (isNaN() || isInfinite()) "—" else String.format(java.util.Locale.US, "%.1f", this)
fun Double.fmt2(): String = if (isNaN() || isInfinite()) "—" else String.format(java.util.Locale.US, "%.2f", this)

/** 20 -> "20 Hz"；1200 -> "1.2 kHz"；20000 -> "20 kHz"；40000 -> "40 kHz"。 */
fun fmtFreq(f: Double): String {
    if (f < 1000) return "${Math.round(f)} Hz"
    val k = f / 1000.0
    return if (k < 10 && Math.abs(k * 10 - Math.round(k * 10)) > 0.05) "${String.format(java.util.Locale.US, "%.1f", k)} kHz"
    else "${Math.round(k)} kHz"
}

/** "12月16日 15:10" */
fun fmtDateTime(ts: Long): String {
    val c = java.util.Calendar.getInstance()
    c.timeInMillis = ts
    return String.format(
        java.util.Locale.US, "%d月%02d日 %02d:%02d",
        c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.DAY_OF_MONTH),
        c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE)
    )
}

/** "2026-12-16 15:10" 用于导出与事件。 */
fun fmtDateTimeFull(ts: Long): String {
    val c = java.util.Calendar.getInstance()
    c.timeInMillis = ts
    return String.format(
        java.util.Locale.US, "%04d-%02d-%02d %02d:%02d",
        c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.DAY_OF_MONTH),
        c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE)
    )
}

fun fmtDate(ts: Long): String = fmtDateTime(ts).substringBefore(" ")
