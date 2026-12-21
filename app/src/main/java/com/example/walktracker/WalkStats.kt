package com.example.walktracker

import android.location.Location
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

data class Split(val km: Int, val distanceM: Double, val durationMs: Long) {
    val isFull: Boolean get() = distanceM >= 999.0
    val paceSecPerKm: Double
        get() = if (distanceM > 0) durationMs / 1000.0 / (distanceM / 1000.0) else 0.0
}

data class WalkSummary(
    val durationMs: Long,
    val distanceM: Double,
    val avgSpeedKmh: Double,
    val avgPaceSecPerKm: Double,
    val maxSpeedKmh: Double?,
    val elevGainM: Double?,
    val minAltM: Double?,
    val maxAltM: Double?,
    val energyKcal: Double,
    val steps: Int,
    val splits: List<Split>,
)

/** Calculates the summary and 1 km laps from a saved walk. */
object WalkStats {

    private data class Sample(val t: Long, val d: Double)   // time, cumulative metres

    fun summarize(walk: SavedWalk, weightKg: Int): WalkSummary {
        val samples = samplesOf(walk)
        val dur = walk.durationMs
        val dist = walk.distanceMeters
        val hours = dur / 3_600_000.0
        val alts = smoothedAltitudes(walk)
        return WalkSummary(
            durationMs = dur,
            distanceM = dist,
            avgSpeedKmh = if (hours > 0) dist / 1000.0 / hours else 0.0,
            avgPaceSecPerKm = if (dist > 0) dur / 1000.0 / (dist / 1000.0) else 0.0,
            maxSpeedKmh = maxSpeed(samples),
            elevGainM = alts?.let(::elevationGain),
            minAltM = alts?.minOrNull(),
            maxAltM = alts?.maxOrNull(),
            energyKcal = 0.5 * weightKg * dist / 1000.0,   // walking ≈ 0.5 kcal per kg per km
            steps = walk.steps,
            splits = splits(samples, walk.startTime),
        )
    }

    private fun samplesOf(walk: SavedWalk): List<Sample> {
        val out = ArrayList<Sample>()
        var d = 0.0
        if (walk.mode == WalkMode.OUTDOOR) {
            val r = FloatArray(1)
            walk.points.forEachIndexed { i, p ->
                if (i > 0) {
                    val q = walk.points[i - 1]
                    Location.distanceBetween(q.lat, q.lon, p.lat, p.lon, r)
                    d += r[0]
                }
                out += Sample(p.time, d)
            }
        } else {
            walk.indoorPath.forEachIndexed { i, p ->
                if (i > 0) {
                    val q = walk.indoorPath[i - 1]
                    d += hypot((p.x - q.x).toDouble(), (p.y - q.y).toDouble())
                }
                if (p.t > 0) out += Sample(p.t, d)   // older indoor walks have no times
            }
        }
        return out
    }

    /** Cuts the walk at every full kilometre (interpolating the exact crossing time). */
    private fun splits(s: List<Sample>, startTime: Long): List<Split> {
        if (s.size < 2) return emptyList()
        val out = mutableListOf<Split>()
        var kmStartT = startTime
        var kmStartD = 0.0
        var nextKm = 1000.0
        var k = 1
        for (i in 1 until s.size) {
            val a = s[i - 1]
            val b = s[i]
            while (b.d >= nextKm && b.d > a.d) {
                val f = (nextKm - a.d) / (b.d - a.d)
                val tCross = a.t + ((b.t - a.t) * f).toLong()
                out += Split(k, 1000.0, tCross - kmStartT)
                kmStartT = tCross
                kmStartD = nextKm
                nextKm += 1000.0
                k++
            }
        }
        val last = s.last()
        val rest = last.d - kmStartD
        if (rest >= 20.0) out += Split(k, rest, last.t - kmStartT)   // final partial km
        return out
    }

    /** Fastest speed held over at least 30 seconds (ignores GPS spikes). */
    private fun maxSpeed(s: List<Sample>): Double? {
        if (s.size < 2) return null
        var best = 0.0
        var j = 0
        for (i in s.indices) {
            while (j < i && s[i].t - s[j + 1].t >= 30_000) j++
            val dt = s[i].t - s[j].t
            if (dt >= 30_000) best = max(best, (s[i].d - s[j].d) / (dt / 1000.0) * 3.6)
        }
        return if (best > 0) best else null
    }

    /** GPS altitude is noisy: average 5 neighbouring points. */
    private fun smoothedAltitudes(walk: SavedWalk): List<Double>? {
        val raw = walk.points.map { it.alt }.filter { !it.isNaN() }
        if (raw.size < 5) return null
        return raw.indices.map { i ->
            raw.subList(max(0, i - 2), min(raw.lastIndex, i + 2) + 1).average()
        }
    }

    /** Counts climbs only when they exceed 3 m, so noise isn't added up. */
    private fun elevationGain(a: List<Double>): Double {
        var gain = 0.0
        var ref = a.first()
        for (v in a) {
            if (v - ref >= 3.0) { gain += v - ref; ref = v }
            else if (v < ref) ref = v
        }
        return gain
    }
}