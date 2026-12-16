package io.github.gongkddz.freqdiary.data

import android.content.Context
import io.github.gongkddz.freqdiary.core.Measurement
import io.github.gongkddz.freqdiary.core.Project
import io.github.gongkddz.freqdiary.core.ProjectEvent
import io.github.gongkddz.freqdiary.core.Side
import io.github.gongkddz.freqdiary.core.SweepConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 本地 JSON 持久化：filesDir/btfr/store.json。数据不联网、不写外部存储。 */
class Store(context: Context) {
    private val dir = File(context.filesDir, "btfr").apply { mkdirs() }
    private val file = File(dir, "store.json")

    data class Snapshot(val projects: List<Project> = emptyList(), val measurements: List<Measurement> = emptyList())

    fun load(): Snapshot {
        if (!file.exists()) return Snapshot()
        return try {
            val root = JSONObject(file.readText())
            val projects = root.optJSONArray("projects")?.let { arr ->
                (0 until arr.length()).map { projectFromJson(arr.getJSONObject(it)) }
            } ?: emptyList()
            val measurements = root.optJSONArray("measurements")?.let { arr ->
                (0 until arr.length()).map { measurementFromJson(arr.getJSONObject(it)) }
            } ?: emptyList()
            Snapshot(projects, measurements)
        } catch (e: Exception) {
            // 文件坏了不要静默覆盖：改名备份后返回空表
            try { file.renameTo(File(dir, "store-corrupt-${System.currentTimeMillis()}.json")) } catch (_: Exception) {}
            Snapshot()
        }
    }

    fun save(projects: List<Project>, measurements: List<Measurement>) {
        val root = JSONObject()
        root.put("version", 1)
        root.put("projects", JSONArray().apply { projects.forEach { put(projectToJson(it)) } })
        root.put("measurements", JSONArray().apply { measurements.forEach { put(measurementToJson(it)) } })
        val tmp = File(dir, "store.json.tmp")
        tmp.writeText(root.toString())
        if (file.exists()) file.delete()
        tmp.renameTo(file)
    }

    private fun putNum(o: JSONObject, k: String, v: Double) {
        if (v.isNaN() || v.isInfinite()) o.put(k, JSONObject.NULL) else o.put(k, v)
    }

    private fun getNum(o: JSONObject, k: String): Double = if (!o.has(k) || o.isNull(k)) Double.NaN else o.getDouble(k)

    private fun numArray(a: List<Double>): JSONArray = JSONArray().apply { a.forEach { put(if (it.isNaN()) JSONObject.NULL else it) } }

    private fun readNums(a: JSONArray?): List<Double> {
        if (a == null) return emptyList()
        return (0 until a.length()).map { i -> if (a.isNull(i)) Double.NaN else a.getDouble(i) }
    }

    private fun projectToJson(p: Project): JSONObject = JSONObject().apply {
        put("id", p.id); put("name", p.name); put("brand", p.brand); put("model", p.model)
        put("type", p.type); put("notes", p.notes); put("createdAt", p.createdAt)
        put("events", JSONArray().apply {
            p.events.forEach { e ->
                put(JSONObject().apply { put("id", e.id); put("date", e.date); put("title", e.title); put("note", e.note) })
            }
        })
        put("references", JSONObject().apply { p.references.forEach { (k, v) -> put(k, v) } })
    }

    private fun projectFromJson(o: JSONObject): Project = Project(
        id = o.getString("id"), name = o.getString("name"),
        brand = o.optString("brand", ""), model = o.optString("model", ""),
        type = o.optString("type", "入耳式"), notes = o.optString("notes", ""),
        createdAt = o.optLong("createdAt", 0L),
        events = o.optJSONArray("events")?.let { arr ->
            (0 until arr.length()).map { i ->
                val e = arr.getJSONObject(i)
                ProjectEvent(e.getString("id"), e.getLong("date"), e.getString("title"), e.optString("note", ""))
            }
        } ?: emptyList(),
        references = o.optJSONObject("references")?.let { r ->
            r.keys().asSequence().associateWith { r.getString(it) }
        } ?: emptyMap(),
    )

    private fun measurementToJson(m: Measurement): JSONObject = JSONObject().apply {
        put("id", m.id); put("projectId", m.projectId); put("side", m.side.name); put("createdAt", m.createdAt)
        put("config", JSONObject().apply {
            put("rangeId", m.config.rangeId); put("f0", m.config.f0); put("f1", m.config.f1)
            put("seconds", m.config.seconds); put("sampleRate", m.config.sampleRate)
            put("playPeakDbfs", m.config.playPeakDbfs); put("sweepCount", m.config.sweepCount)
            put("alternating", m.config.alternating)
            put("playChannels", m.config.playChannels)
        })
        put("freq", numArray(m.freq))
        put("sweepsDb", JSONArray().apply { m.sweepsDb.forEach { put(numArray(it)) } })
        put("snrDb", numArray(m.snrDb))
        put("meanDb", numArray(m.meanDb))
        put("ci95", numArray(m.ci95))
        put("mediaVolume", m.mediaVolume); put("mediaVolumeMax", m.mediaVolumeMax)
        put("source", m.source); put("outputRoute", m.outputRoute); put("inputRoute", m.inputRoute)
        put("codecNote", m.codecNote); put("ambientDbfs", if (m.ambientDbfs.isNaN()) JSONObject.NULL else m.ambientDbfs)
        put("playPeakDbfs", m.playPeakDbfs)
        put("recordedPeakDbfs", if (m.recordedPeakDbfs.isNaN()) JSONObject.NULL else m.recordedPeakDbfs)
        put("qualityFlags", JSONArray().apply { m.qualityFlags.forEach { put(it) } })
        put("notes", m.notes); put("elapsedMs", m.elapsedMs)
    }

    private fun measurementFromJson(o: JSONObject): Measurement {
        val cfg = o.getJSONObject("config")
        return Measurement(
            id = o.getString("id"), projectId = o.getString("projectId"),
            side = runCatching { Side.valueOf(o.stringOr("side", "LEFT")) }.getOrElse { Side.LEFT }, createdAt = o.optLong("createdAt", 0L),
            config = SweepConfig(
                rangeId = cfg.optString("rangeId", "20k"), f0 = cfg.optDouble("f0", 20.0),
                f1 = cfg.optDouble("f1", 20000.0), seconds = cfg.optDouble("seconds", 5.0),
                sampleRate = cfg.optInt("sampleRate", 48000), playPeakDbfs = cfg.optDouble("playPeakDbfs", -18.0),
                sweepCount = cfg.optInt("sweepCount", 5), alternating = cfg.optBoolean("alternating", true),
                playChannels = cfg.optInt("playChannels", 3),
            ),
            freq = readNums(o.optJSONArray("freq")),
            sweepsDb = o.optJSONArray("sweepsDb")?.let { arr ->
                (0 until arr.length()).map { readNums(arr.optJSONArray(it)) }
            } ?: emptyList(),
            snrDb = readNums(o.optJSONArray("snrDb")),
            meanDb = readNums(o.optJSONArray("meanDb")),
            ci95 = readNums(o.optJSONArray("ci95")),
            mediaVolume = o.optInt("mediaVolume", 0), mediaVolumeMax = o.optInt("mediaVolumeMax", 0),
            source = o.optString("source", ""), outputRoute = o.optString("outputRoute", ""),
            inputRoute = o.optString("inputRoute", ""), codecNote = o.optString("codecNote", ""),
            ambientDbfs = getNum(o, "ambientDbfs"), playPeakDbfs = o.optDouble("playPeakDbfs", -18.0),
            recordedPeakDbfs = getNum(o, "recordedPeakDbfs"),
            qualityFlags = o.optJSONArray("qualityFlags")?.let { arr ->
                (0 until arr.length()).map { arr.optString(it) }
            } ?: emptyList(),
            notes = o.optString("notes", ""), elapsedMs = o.optLong("elapsedMs", 0L),
        )
    }

    private fun JSONObject.stringOr(k: String, def: String): String = if (has(k) && !isNull(k)) getString(k) else def
}
