package com.example.walktracker

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class SavedWalk(
    val id: Long,
    val startTime: Long,
    val endTime: Long,
    val distanceMeters: Double,
    val points: List<TrackPoint>,
    val mode: WalkMode = WalkMode.OUTDOOR,
    val steps: Int = 0,
    val indoorPath: List<PdrPoint> = emptyList(),
) {
    val durationMs: Long get() = endTime - startTime
}

/** One JSON file per walk in /files/walks/<id>.json */
object WalkStorage {

    private fun dir(ctx: Context) = File(ctx.filesDir, "walks").apply { mkdirs() }

    fun save(ctx: Context, state: RunState): SavedWalk? {
        val worthSaving = when (state.mode) {
            WalkMode.OUTDOOR -> state.points.size >= 2
            WalkMode.INDOOR -> state.steps > 0
        }
        if (!worthSaving) return null
        val walk = SavedWalk(
            id = state.startTime,
            startTime = state.startTime,
            endTime = state.endTime,
            distanceMeters = state.distanceMeters,
            points = state.points,
            mode = state.mode,
            steps = state.steps,
            indoorPath = state.indoorPath,
        )
        val json = JSONObject().apply {
            put("id", walk.id)
            put("startTime", walk.startTime)
            put("endTime", walk.endTime)
            put("distanceMeters", walk.distanceMeters)
            put("mode", walk.mode.name)
            put("steps", walk.steps)
            put("indoorPath", JSONArray().apply {
                walk.indoorPath.forEach { p ->
                    put(JSONArray().put(p.x.toDouble()).put(p.y.toDouble()).put(p.t))
                }
            })
            put("points", JSONArray().apply {
                walk.points.forEach { p ->
                    put(JSONArray().put(p.lat).put(p.lon).put(p.time).apply {
                        if (!p.alt.isNaN()) put(p.alt)
                    })
                }            })
        }
        // Write to temp file then rename, so a crash never leaves a half-written walk
        val tmp = File(dir(ctx), "${walk.id}.json.tmp")
        tmp.writeText(json.toString())
        tmp.renameTo(File(dir(ctx), "${walk.id}.json"))
        return walk
    }

    fun list(ctx: Context): List<SavedWalk> =
        dir(ctx).listFiles { f -> f.name.endsWith(".json") }
            .orEmpty()
            .mapNotNull(::read)
            .sortedByDescending { it.startTime }

    fun load(ctx: Context, id: Long): SavedWalk? =
        File(dir(ctx), "$id.json").takeIf { it.exists() }?.let(::read)

    fun delete(ctx: Context, id: Long): Boolean =
        File(dir(ctx), "$id.json").delete()

    private fun read(file: File): SavedWalk? = try {
        val o = JSONObject(file.readText())
        val arr = o.getJSONArray("points")
        val pts = List(arr.length()) { i ->
            val p = arr.getJSONArray(i)
            TrackPoint(
                p.getDouble(0), p.getDouble(1), p.getLong(2),
                if (p.length() > 3) p.getDouble(3) else Double.NaN
            )        }
        SavedWalk(
            id = o.getLong("id"),
            startTime = o.getLong("startTime"),
            endTime = o.getLong("endTime"),
            distanceMeters = o.getDouble("distanceMeters"),
            points = pts,
            mode = runCatching { WalkMode.valueOf(o.optString("mode", "OUTDOOR")) }
                .getOrDefault(WalkMode.OUTDOOR),
            steps = o.optInt("steps", 0),
            indoorPath = o.optJSONArray("indoorPath")?.let { a ->
                List(a.length()) { i ->
                    val p = a.getJSONArray(i)
                    PdrPoint(p.getDouble(0).toFloat(), p.getDouble(1).toFloat(), p.optLong(2, 0L))
                }
            } ?: emptyList(),
        )
    } catch (e: Exception) {
        null   // skip corrupted files
    }
}