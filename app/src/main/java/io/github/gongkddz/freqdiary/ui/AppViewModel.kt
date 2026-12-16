package io.github.gongkddz.freqdiary.ui

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import io.github.gongkddz.freqdiary.audio.AudioEngine
import io.github.gongkddz.freqdiary.audio.AudioEngineImpl
import io.github.gongkddz.freqdiary.audio.AudioRouteInfo
import io.github.gongkddz.freqdiary.core.Measurement
import io.github.gongkddz.freqdiary.core.Project
import io.github.gongkddz.freqdiary.core.ProjectEvent
import io.github.gongkddz.freqdiary.core.Side
import io.github.gongkddz.freqdiary.core.SweepConfig
import io.github.gongkddz.freqdiary.core.SweepDirection
import io.github.gongkddz.freqdiary.core.ViewSide
import io.github.gongkddz.freqdiary.data.Export
import io.github.gongkddz.freqdiary.data.Store
import io.github.gongkddz.freqdiary.dsp.AggCurve
import io.github.gongkddz.freqdiary.dsp.Dsp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.concurrent.Executors

sealed interface Screen {
    data object Home : Screen
    data class ProjectDetail(val projectId: String) : Screen
    data class Measure(val projectId: String, val side: Side) : Screen
    data object ErrorInfo : Screen
}

enum class ChartMode { CURVE, DIFF }

data class ChartStats(
    val repeatabilityDb: Double? = null,
    val snrMinDb: Double? = null,
    val sweepCount: Int = 0,
    val measurementCount: Int = 0,
    val flagged: Boolean = false,
    val calibrated: Boolean = false,
)

data class ChartUi(
    val freq: List<Double> = emptyList(),
    val mean: List<Double> = emptyList(),
    val ci95: List<Double> = emptyList(),
    val referenceFreq: List<Double>? = null,
    val referenceDb: List<Double>? = null,
    val referenceCi95: List<Double>? = null,
    val referenceLabel: String? = null,
    val diffFreq: List<Double>? = null,
    val diffDb: List<Double>? = null,
    val diffCi95: List<Double>? = null,
    val snrDb: List<Double> = emptyList(),
    val stats: ChartStats = ChartStats(),
    val hasData: Boolean = false,
    val selectedCount: Int = 0,
    val coverageMaxFreq: Double = 20000.0,
    val note: String = "",
)

data class MeasureUi(
    val projectId: String? = null,
    val side: Side = Side.LEFT,
    val running: Boolean = false,
    val phase: String = "",
    val progressIndex: Int = 0,
    val progressTotal: Int = 5,
    val message: String = "",
    val route: AudioRouteInfo = AudioRouteInfo(),
    val routeChecked: Boolean = false,
    val error: String? = null,
)

data class DetectedHeadphone(
    val name: String,
    val brand: String = "",
    val model: String = "",
    val readable: Boolean = true,
)

data class AppUiState(
    val projects: List<Project> = emptyList(),
    val measurements: List<Measurement> = emptyList(),
    val screen: Screen = Screen.Home,
    val selectedProjectId: String? = null,
    val viewSide: ViewSide = ViewSide.LEFT,
    val selectedIds: Set<String> = emptySet(),
    val chartMode: ChartMode = ChartMode.CURVE,
    val chart: ChartUi = ChartUi(),
    val measure: MeasureUi = MeasureUi(),
    val resultMeasurementId: String? = null,
    val banner: String? = null,
)

/**
 * 全局状态 + 测量流程编排（lead 维护）。
 * 界面通过 state 读取，通过方法触发动作；DSP 在 dsp.Dsp，音频在 audio.AudioEngineImpl。
 */
class AppViewModel(context: Context) {
    private val appContext = context.applicationContext
    private val store = Store(appContext)
    private val engine: AudioEngine = AudioEngineImpl(appContext)
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val saver = Executors.newSingleThreadExecutor()

    private val _state = MutableStateFlow(AppUiState())
    val state: StateFlow<AppUiState> = _state.asStateFlow()

    private val selectionBySide = mutableMapOf<ViewSide, Set<String>>()
    private var returnScreen: Screen = Screen.Home
    @Volatile private var cancelRequested = false

    init {
        val snap = store.load()
        val initial = AppUiState(
            projects = snap.projects.sortedByDescending { it.createdAt },
            measurements = snap.measurements,
        )
        _state.value = initial
    }

    // ---------------- 基础 ----------------

    private fun newId(): String = UUID.randomUUID().toString()

    private fun currentProject(state: AppUiState = _state.value): Project? =
        state.projects.firstOrNull { it.id == state.selectedProjectId }

    private fun measurementsOf(projectId: String, all: List<Measurement>): List<Measurement> =
        all.filter { it.projectId == projectId }.sortedByDescending { it.createdAt }

    private fun sideMeasurements(ms: List<Measurement>, side: ViewSide): List<Measurement> = when (side) {
        ViewSide.LEFT -> ms.filter { it.side == Side.LEFT }
        ViewSide.RIGHT -> ms.filter { it.side == Side.RIGHT }
        ViewSide.OVERALL -> ms.filter { it.side == Side.BOTH }
    }

    /** 更新状态 → 重算图表 → 持久化。 */
    private fun setState(transform: (AppUiState) -> AppUiState) {
        val next = transform(_state.value)
        val nextWithChart = next.copy(chart = computeChart(next))
        _state.value = nextWithChart
        persist(nextWithChart)
    }

    private fun persist(s: AppUiState) {
        val projects = s.projects
        val measurements = s.measurements
        saver.execute { runCatching { store.save(projects, measurements) } }
    }

    // ---------------- 导航 ----------------

    fun openProject(id: String) {
        val cur = _state.value
        if (cur.projects.none { it.id == id }) return
        val all = measurementsOf(id, cur.measurements)
        val leftLatest = all.filter { it.side == Side.LEFT }.maxByOrNull { it.createdAt }
        val rightLatest = all.filter { it.side == Side.RIGHT }.maxByOrNull { it.createdAt }
        val bothLatest = all.filter { it.side == Side.BOTH }.maxByOrNull { it.createdAt }
        selectionBySide.clear()
        if (leftLatest != null) selectionBySide[ViewSide.LEFT] = setOf(leftLatest.id)
        if (rightLatest != null) selectionBySide[ViewSide.RIGHT] = setOf(rightLatest.id)
        if (bothLatest != null) selectionBySide[ViewSide.OVERALL] = setOf(bothLatest.id)
        val viewSide = when {
            leftLatest != null -> ViewSide.LEFT
            rightLatest != null -> ViewSide.RIGHT
            bothLatest != null -> ViewSide.OVERALL
            else -> ViewSide.LEFT
        }
        val sel = selectionBySide[viewSide] ?: emptySet()
        setState {
            it.copy(
                screen = Screen.ProjectDetail(id),
                selectedProjectId = id,
                viewSide = viewSide,
                selectedIds = sel,
                chartMode = ChartMode.CURVE,
                measure = MeasureUi(),
                resultMeasurementId = null,
            )
        }
    }

    fun goHome() {
        setState { it.copy(screen = Screen.Home, resultMeasurementId = null, banner = null) }
    }

    fun openErrorInfo() {
        returnScreen = _state.value.screen
        setState { it.copy(screen = Screen.ErrorInfo) }
    }

    fun closeErrorInfo() {
        val back = returnScreen
        setState { it.copy(screen = if (back is Screen.ErrorInfo) Screen.Home else back) }
    }

    // ---------------- 耳机项目 ----------------

    fun createProject(name: String, brand: String, model: String, type: String, notes: String) {
        val p = Project(
            id = newId(),
            name = name.trim().ifEmpty { "未命名耳机" },
            brand = brand.trim(), model = model.trim(), type = type, notes = notes.trim(),
            createdAt = System.currentTimeMillis(),
        )
        setState { it.copy(projects = listOf(p) + it.projects) }
        openProject(p.id)
        // 刚建项目时 openProject 设置了 chart；不需要测量
    }

    fun updateProject(projectId: String, name: String, brand: String, model: String, type: String, notes: String) {
        setState { s ->
            s.copy(projects = s.projects.map {
                if (it.id == projectId) it.copy(
                    name = name.trim().ifEmpty { "未命名耳机" }, brand = brand.trim(),
                    model = model.trim(), type = type, notes = notes.trim(),
                ) else it
            })
        }
    }

    fun deleteProject(projectId: String) {
        setState { s ->
            s.copy(
                projects = s.projects.filterNot { it.id == projectId },
                measurements = s.measurements.filterNot { it.projectId == projectId },
                screen = if (s.selectedProjectId == projectId) Screen.Home else s.screen,
                selectedProjectId = if (s.selectedProjectId == projectId) null else s.selectedProjectId,
                resultMeasurementId = null,
            )
        }
    }

    fun addEvent(projectId: String, title: String, note: String, date: Long = System.currentTimeMillis()) {
        val t = title.trim()
        if (t.isEmpty()) return
        setState { s ->
            s.copy(projects = s.projects.map {
                if (it.id == projectId) it.copy(events = (it.events + ProjectEvent(newId(), date, t, note.trim())).sortedByDescending { e -> e.date })
                else it
            })
        }
    }

    fun deleteEvent(projectId: String, eventId: String) {
        setState { s ->
            s.copy(projects = s.projects.map {
                if (it.id == projectId) it.copy(events = it.events.filterNot { e -> e.id == eventId }) else it
            })
        }
    }

    // ---------------- 图表选择与参考 ----------------

    fun setViewSide(side: ViewSide) {
        val cur = _state.value
        if (cur.viewSide == side) return
        val project = currentProject(cur) ?: return
        selectionBySide[cur.viewSide] = cur.selectedIds
        val valid = sideMeasurements(measurementsOf(project.id, cur.measurements), side)
        val saved: Set<String>? = selectionBySide[side]?.filter { id -> valid.any { it.id == id } }?.toSet()
        val newSel = saved?.takeIf { it.isNotEmpty() }
            ?: valid.maxByOrNull { it.createdAt }?.let { setOf(it.id) }
            ?: emptySet()
        setState { it.copy(viewSide = side, selectedIds = newSel, chartMode = ChartMode.CURVE) }
    }

    fun toggleMeasurement(id: String) {
        val cur = _state.value
        val project = currentProject(cur) ?: return
        val valid = sideMeasurements(measurementsOf(project.id, cur.measurements), cur.viewSide)
        if (valid.none { it.id == id }) return
        val sel = cur.selectedIds.toMutableSet()
        if (!sel.add(id)) sel.remove(id)
        selectionBySide[cur.viewSide] = sel
        setState { it.copy(selectedIds = sel) }
    }

    /** 仅选中这一条（点击行非勾选区时可用）。 */
    fun selectOnly(id: String) {
        val cur = _state.value
        val project = currentProject(cur) ?: return
        val valid = sideMeasurements(measurementsOf(project.id, cur.measurements), cur.viewSide)
        if (valid.none { it.id == id }) return
        val sel = setOf(id)
        selectionBySide[cur.viewSide] = sel
        setState { it.copy(selectedIds = sel) }
    }

    fun setReference(id: String) {
        val cur = _state.value
        val project = currentProject(cur) ?: return
        val m = cur.measurements.firstOrNull { it.id == id && it.projectId == project.id } ?: return
        setState { s ->
            s.copy(projects = s.projects.map { p ->
                if (p.id != project.id) p else {
                    val refs = p.references.toMutableMap()
                    when (m.side) {
                        Side.LEFT -> refs["LEFT"] = id
                        Side.RIGHT -> refs["RIGHT"] = id
                        Side.BOTH -> refs["BOTH"] = id
                    }
                    p.copy(references = refs)
                }
            })
        }
    }

    fun clearReference() {
        val cur = _state.value
        val project = currentProject(cur) ?: return
        setState { s ->
            s.copy(projects = s.projects.map { p ->
                if (p.id != project.id) p else {
                    val refs = p.references.toMutableMap()
                    when (cur.viewSide) {
                        ViewSide.LEFT -> refs.remove("LEFT")
                        ViewSide.RIGHT -> refs.remove("RIGHT")
                        ViewSide.OVERALL -> refs.remove("BOTH")
                    }
                    p.copy(references = refs)
                }
            })
        }
    }

    fun setChartMode(mode: ChartMode) {
        setState { it.copy(chartMode = mode) }
    }

    // ---------------- 测量记录 ----------------

    fun updateMeasurementNotes(id: String, notes: String) {
        setState { s -> s.copy(measurements = s.measurements.map { if (it.id == id) it.copy(notes = notes.trim()) else it }) }
    }

    fun deleteMeasurement(id: String) {
        val cur = _state.value
        val m = cur.measurements.firstOrNull { it.id == id } ?: return
        val project = cur.projects.firstOrNull { it.id == m.projectId }
        setState { s ->
            val remaining = s.measurements.filterNot { it.id == id }
            val projects = s.projects.map { p ->
                if (p.id != m.projectId) p else p.copy(references = p.references.filterValues { it != id })
            }
            var sel = s.selectedIds - id
            if (sel.isEmpty()) {
                val latest = sideMeasurements(measurementsOf(m.projectId, remaining), s.viewSide).maxByOrNull { it.createdAt }
                sel = latest?.let { setOf(it.id) } ?: emptySet()
            }
            s.copy(measurements = remaining, projects = projects, selectedIds = sel, resultMeasurementId = if (s.resultMeasurementId == id) null else s.resultMeasurementId)
        }
        selectionBySide[cur.viewSide] = _state.value.selectedIds
        // project 变量未用，保留以免后续扩展时误删
        if (project == null) return
    }

    // ---------------- 测量流程 ----------------

    fun startMeasure(side: Side, projectId: String? = null) {
        val cur = _state.value
        val pid = projectId ?: cur.selectedProjectId ?: return
        if (cur.projects.none { it.id == pid }) return
        cancelRequested = false
        setState {
            it.copy(
                screen = Screen.Measure(pid, side),
                selectedProjectId = pid,
                resultMeasurementId = null,
                measure = MeasureUi(projectId = pid, side = side, running = false, routeChecked = false),
            )
        }
        worker.execute {
            val route = runCatching { engine.probeRoute("20k") }.getOrElse { AudioRouteInfo() }
            main.post {
                val s = _state.value
                if (s.screen is Screen.Measure) {
                    _state.value = s.copy(measure = s.measure.copy(route = route, routeChecked = true))
                }
            }
        }
    }

    fun beginMeasureRun() {
        val cur = _state.value
        val m = cur.measure
        val pid = m.projectId ?: return
        if (m.running) return
        cancelRequested = false
        _state.value = cur.copy(
            measure = m.copy(running = true, error = null, phase = "prep", message = "准备中…", progressIndex = 0, progressTotal = 5)
        )
        worker.execute { runMeasurement(pid, m.side) }
    }

    private fun runMeasurement(projectId: String, side: Side) {
        try {
            val cfg = SweepConfig(
                rangeId = "20k", f0 = 20.0, f1 = 20000.0, seconds = 8.0, sampleRate = 48000,
                playPeakDbfs = -18.0, sweepCount = 5, alternating = true,
                playChannels = side.playChannels,
            )
            val cap = engine.measure(cfg) { ev ->
                main.post {
                    val s = _state.value
                    if (s.measure.running) {
                        _state.value = s.copy(
                            measure = s.measure.copy(
                                phase = ev.phase, progressIndex = ev.index, progressTotal = ev.total, message = ev.message,
                            )
                        )
                    }
                }
            }
            if (cap.cancelled || cancelRequested) {
                main.post { finishCancelled(projectId) }
                return
            }
            val usedCfg = cap.usedConfig
            val grid = Dsp.freqGrid(usedCfg)
            val analyses = cap.recordings.mapIndexed { i, rec ->
                Dsp.analyze(rec, usedCfg, cap.directions.getOrElse(i) { SweepDirection.UP })
            }
            val sweepsDb = analyses.map { it.db }
            val snrList = analyses.map { it.snrDb }
            val agg = Dsp.aggregateSweeps(sweepsDb, grid, snrList)
            val flags = LinkedHashSet<String>()
            flags.addAll(cap.qualityFlags)
            analyses.forEach { flags.addAll(it.qualityFlags) }
            val now = System.currentTimeMillis()
            val measurement = Measurement(
                id = newId(), projectId = projectId, side = side, createdAt = now,
                config = usedCfg.copy(sweepCount = sweepsDb.size),
                freq = grid.toList(), sweepsDb = sweepsDb.map { it.toList() },
                snrDb = agg.snrDb ?: List(grid.size) { Double.NaN },
                meanDb = agg.mean, ci95 = agg.ci95,
                mediaVolume = cap.route.mediaVolume, mediaVolumeMax = cap.route.mediaVolumeMax,
                source = cap.route.sourceUsed, outputRoute = cap.route.outputName, inputRoute = cap.route.inputName,
                ambientDbfs = cap.ambientDbfs, playPeakDbfs = usedCfg.playPeakDbfs,
                recordedPeakDbfs = cap.recordedPeakDbfs, qualityFlags = flags.toList(), elapsedMs = cap.elapsedMs,
            )
            main.post { onMeasurementDone(measurement) }
        } catch (e: Throwable) {
            val msg = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
            main.post {
                if (cancelRequested) {
                    finishCancelled(projectId)
                } else {
                    val s = _state.value
                    _state.value = s.copy(
                        measure = s.measure.copy(running = false, phase = "", error = msg, message = "")
                    )
                }
            }
        }
    }

    private fun finishCancelled(projectId: String) {
        setState {
            it.copy(
                screen = Screen.ProjectDetail(projectId),
                selectedProjectId = projectId,
                measure = MeasureUi(),
            )
        }
    }

    private fun onMeasurementDone(m: Measurement) {
        val cur = _state.value
        val vs = when (m.side) {
            Side.LEFT -> ViewSide.LEFT
            Side.RIGHT -> ViewSide.RIGHT
            Side.BOTH -> ViewSide.OVERALL
        }
        val sel = setOf(m.id)
        selectionBySide[vs] = sel
        setState { s ->
            s.copy(
                measurements = s.measurements + m,
                screen = Screen.ProjectDetail(m.projectId),
                selectedProjectId = m.projectId,
                viewSide = vs,
                selectedIds = sel,
                chartMode = ChartMode.CURVE,
                measure = s.measure.copy(running = false, phase = "done", progressIndex = s.measure.progressTotal),
                resultMeasurementId = m.id,
            )
        }
    }

    fun cancelMeasure() {
        cancelRequested = true
        engine.cancel()
        val s = _state.value
        if (s.measure.running) _state.value = s.copy(measure = s.measure.copy(message = "正在取消…"))
    }

    fun leaveMeasure() {
        val m = _state.value.measure
        if (m.running) {
            cancelMeasure()
            return
        }
        val pid = m.projectId ?: _state.value.selectedProjectId ?: return
        setState { it.copy(screen = Screen.ProjectDetail(pid), selectedProjectId = pid, measure = MeasureUi()) }
    }

    fun dismissResult() {
        setState { it.copy(resultMeasurementId = null) }
    }

    fun retakeFromResult() {
        val cur = _state.value
        val m = cur.measurements.firstOrNull { it.id == cur.resultMeasurementId } ?: return
        startMeasure(m.side, m.projectId)
    }

    fun showBanner(msg: String) {
        setState { it.copy(banner = msg) }
    }

    fun clearBanner() {
        setState { it.copy(banner = null) }
    }

    // ---------------- 当前蓝牙耳机识别 ----------------

    /**
     * 读取当前已连接/激活的 A2DP 蓝牙耳机名称（来自 AudioManager 输出设备列表，无需用户输入）。
     * 没有 A2DP 输出时返回 null。名称是系统给的产品名，不是 MAC。
     */
    fun detectConnectedA2dp(): DetectedHeadphone? {
        return try {
            val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
            val a2dp = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
                ?: return null
            val raw = a2dp.productName?.toString()?.trim().orEmpty()
            // 名称不可读时（例如缺 BLUETOOTH_CONNECT 权限）返回空字符串，由 UI 提示用户手填
            val name = raw.takeIf { it.isNotEmpty() && it != "null" } ?: ""
            val parts = name.split(" ", limit = 2)
            val brand = if (parts.size == 2) parts[0] else ""
            val model = if (parts.size == 2) parts[1] else name
            DetectedHeadphone(name = name, brand = brand, model = model, readable = name.isNotEmpty())
        } catch (e: Exception) {
            null
        }
    }

    // ---------------- 导出 ----------------

    fun exportCsv(projectId: String, side: ViewSide): String? {
        val s = _state.value
        val project = s.projects.firstOrNull { it.id == projectId } ?: return null
        val ms = measurementsOf(projectId, s.measurements)
        return runCatching { Export.csv(project, ms, side, s.chart, s.viewSide) }.getOrNull()
    }

    fun exportPng(projectId: String, side: ViewSide): Bitmap? {
        val s = _state.value
        val project = s.projects.firstOrNull { it.id == projectId } ?: return null
        if (!s.chart.hasData) return null
        return runCatching { Export.png(appContext, project, side, s.chart, s.viewSide, s.chartMode) }.getOrNull()
    }

    // ---------------- 图表计算 ----------------

    private fun computeChart(state: AppUiState): ChartUi {
        val project = currentProject(state) ?: return ChartUi()
        val all = measurementsOf(project.id, state.measurements)
        return when (state.viewSide) {
            ViewSide.LEFT, ViewSide.RIGHT -> buildSideChart(project, all, state.viewSide, state.selectedIds, state.chartMode)
            ViewSide.OVERALL -> buildOverallChart(project, all, state.chartMode)
        }
    }

    private fun buildSideChart(
        project: Project, all: List<Measurement>, side: ViewSide,
        selectedIds: Set<String>, mode: ChartMode,
    ): ChartUi {
        val list = sideMeasurements(all, side)
        val sel = list.filter { it.id in selectedIds }
        if (sel.isEmpty()) {
            return ChartUi(hasData = false, selectedCount = 0, coverageMaxFreq = 20000.0, note = "还没有${side.label}数据")
        }
        val agg = Dsp.aggregateMeasurements(sel)
        val refKey = if (side == ViewSide.LEFT) "LEFT" else "RIGHT"
        val refM = list.firstOrNull { it.id == project.references[refKey] }
        val refAgg = refM?.let { Dsp.aggregateMeasurements(listOf(it)) }
        return assembleChart(agg, refAgg, refM?.createdAt, sel, mode)
    }

    private fun buildOverallChart(project: Project, all: List<Measurement>, mode: ChartMode): ChartUi {
        // 1) 优先用「整体」直测（双声道同时播放）的数据
        val bothList = sideMeasurements(all, ViewSide.OVERALL)
        if (bothList.isNotEmpty()) {
            val sel = bothList.filter { it.id in selectionBySide[ViewSide.OVERALL].orEmpty() }
                .ifEmpty { listOfNotNull(bothList.maxByOrNull { it.createdAt }) }
            val agg = Dsp.aggregateMeasurements(sel)
            val refM = bothList.firstOrNull { it.id == project.references["BOTH"] }
            val refAgg = refM?.let { Dsp.aggregateMeasurements(listOf(it)) }
            return assembleChart(agg, refAgg, refM?.createdAt, sel, mode)
                .copy(coverageMaxFreq = agg.freq.lastOrNull() ?: 20000.0)
        }
        // 2) 没有直测整体时：由左右耳当前选择做功率平均合成（注明来源）
        val leftList = sideMeasurements(all, ViewSide.LEFT)
        val rightList = sideMeasurements(all, ViewSide.RIGHT)
        fun pick(list: List<Measurement>, side: ViewSide): List<Measurement> {
            val saved = selectionBySide[side]?.filter { id -> list.any { it.id == id } }
            if (!saved.isNullOrEmpty()) return list.filter { it.id in saved }
            return list.maxByOrNull { it.createdAt }?.let { listOf(it) } ?: emptyList()
        }
        val leftSel = pick(leftList, ViewSide.LEFT)
        val rightSel = pick(rightList, ViewSide.RIGHT)
        val leftAgg = leftSel.takeIf { it.isNotEmpty() }?.let { Dsp.aggregateMeasurements(it) }
        val rightAgg = rightSel.takeIf { it.isNotEmpty() }?.let { Dsp.aggregateMeasurements(it) }
        if (leftAgg == null && rightAgg == null) {
            return ChartUi(hasData = false, selectedCount = 0, coverageMaxFreq = 20000.0, note = "还没有整体数据")
        }
        val both = leftAgg != null && rightAgg != null
        val agg = when {
            both -> Dsp.overall(leftAgg!!, rightAgg!!)
            leftAgg != null -> leftAgg!!
            else -> rightAgg!!
        }
        val refLeft = leftList.firstOrNull { it.id == project.references["LEFT"] }
        val refRight = rightList.firstOrNull { it.id == project.references["RIGHT"] }
        val refLeftAgg = refLeft?.let { Dsp.aggregateMeasurements(listOf(it)) }
        val refRightAgg = refRight?.let { Dsp.aggregateMeasurements(listOf(it)) }
        val refAgg: AggCurve? = when {
            refLeftAgg != null && refRightAgg != null -> Dsp.overall(refLeftAgg, refRightAgg)
            refLeftAgg != null && leftAgg != null && rightAgg != null && refLeft != null -> Dsp.overall(refLeftAgg, rightAgg)
            refRightAgg != null && leftAgg != null && rightAgg != null && refRight != null -> Dsp.overall(leftAgg, refRightAgg)
            else -> null
        }
        val refTs = listOfNotNull(refLeft?.createdAt, refRight?.createdAt).maxOrNull()
        val sources = leftSel + rightSel
        val chart = assembleChart(agg, refAgg, refTs, sources, mode)
        val note = when {
            both -> "由左右耳功率平均合成（未直测整体）；可直接测「整体」"
            leftAgg != null -> "仅左耳有数据，整体暂等于左耳"
            else -> "仅右耳有数据，整体暂等于右耳"
        }
        return chart.copy(note = note, coverageMaxFreq = chart.freq.lastOrNull() ?: 20000.0)
    }

    private fun assembleChart(agg: AggCurve, refAgg: AggCurve?, refTs: Long?, sources: List<Measurement>, mode: ChartMode): ChartUi {
        val freq = agg.freq
        val refAligned = refAgg?.let { alignTo(it, freq) }
        val diff = refAligned?.takeIf { it.freq.size == freq.size }?.let { Dsp.difference(agg, it) }
        val refLabel = refTs?.let { "参考 " + fmtMonthDay(it) }
        // 统计：100 Hz–10 kHz
        val hi = 10000.0
        val lo = 100.0
        val idx = freq.indices.filter { freq[it] in lo..hi }
        val repeatability = idx.mapNotNull { i -> agg.ci95.getOrNull(i)?.takeIf { !it.isNaN() } }.maxOrNull()
        val snrVals = sources.flatMap { m ->
            val f = m.freq
            val ids = f.indices.filter { f[it] in lo..hi }
            ids.mapNotNull { i -> m.snrDb.getOrNull(i)?.takeIf { !it.isNaN() } }
        }
        val snrMin = snrVals.minOrNull()
        val stats = ChartStats(
            repeatabilityDb = repeatability,
            snrMinDb = snrMin,
            sweepCount = sources.sumOf { it.sweepCount },
            measurementCount = sources.size,
            flagged = sources.any { it.qualityFlags.isNotEmpty() },
            calibrated = false,
        )
        // 当前所选测量逐点最小信噪比（按各测量的 freq 对齐到主网格）
        val snrCurve: List<Double> = freq.mapIndexed { i, f ->
            sources.mapNotNull { m ->
                val fi = m.freq
                if (fi.size == freq.size && fi[i] == f) m.snrDb.getOrNull(i)
                else {
                    val j = fi.indexOfFirst { it >= f }
                    if (j < 0) null else m.snrDb.getOrNull(j)
                }
            }.filter { !it.isNaN() }.minOrNull() ?: Double.NaN
        }
        return ChartUi(
            freq = freq,
            mean = agg.mean,
            ci95 = agg.ci95,
            snrDb = snrCurve,
            referenceFreq = refAligned?.freq,
            referenceDb = refAligned?.mean,
            referenceCi95 = refAligned?.ci95,
            referenceLabel = refLabel,
            diffFreq = diff?.freq,
            diffDb = diff?.mean,
            diffCi95 = diff?.ci95,
            stats = stats,
            hasData = true,
            selectedCount = sources.size,
            coverageMaxFreq = freq.lastOrNull() ?: 20000.0,
            note = "",
        )
    }

    /** 把 b 对齐到 targetFreq（按对数频率线性插值；网格相同则原样返回）。 */
    private fun alignTo(b: AggCurve, targetFreq: List<Double>): AggCurve {
        if (b.freq.size == targetFreq.size && b.freq.firstOrNull() == targetFreq.firstOrNull() && b.freq.lastOrNull() == targetFreq.lastOrNull()) {
            return AggCurve(targetFreq, b.mean, b.ci95, b.n)
        }
        val bf = b.freq
        if (bf.isEmpty()) return AggCurve(targetFreq, List(targetFreq.size) { Double.NaN }, List(targetFreq.size) { Double.NaN }, b.n)
        val lb = bf.map { kotlin.math.ln(it) }
        val lmin = lb.first(); val lmax = lb.last()
        fun interp(values: List<Double>, x: Double): Double {
            val lx = x.coerceIn(lmin, lmax)
            var j = 0
            while (j < lb.size - 2 && lb[j + 1] < lx) j++
            val t = if (lb[j + 1] == lb[j]) 0.0 else (lx - lb[j]) / (lb[j + 1] - lb[j])
            val v0 = values.getOrElse(j) { Double.NaN }
            val v1 = values.getOrElse(j + 1) { Double.NaN }
            return if (v0.isNaN() || v1.isNaN()) Double.NaN else v0 + (v1 - v0) * t
        }
        return AggCurve(
            freq = targetFreq,
            mean = targetFreq.map { interp(b.mean, kotlin.math.ln(it)) },
            ci95 = targetFreq.map { interp(b.ci95, kotlin.math.ln(it)) },
            n = b.n,
        )
    }

    private fun fmtMonthDay(ts: Long): String {
        val c = java.util.Calendar.getInstance()
        c.timeInMillis = ts
        return String.format(java.util.Locale.US, "%02d-%02d", c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.DAY_OF_MONTH))
    }
}
