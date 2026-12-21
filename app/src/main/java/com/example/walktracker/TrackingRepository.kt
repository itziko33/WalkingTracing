package com.example.walktracker

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update



data class TrackPoint(val lat: Double, val lon: Double, val time: Long, val alt: Double = Double.NaN)


enum class WalkMode { OUTDOOR, INDOOR }

/** Indoor position in metres from the start point: x = east, y = north. */
data class PdrPoint(val x: Float, val y: Float, val t: Long = 0L)

data class RunState(
    val mode: WalkMode = WalkMode.OUTDOOR,
    val steps: Int = 0,
    val indoorPath: List<PdrPoint> = emptyList(),
    val isTracking: Boolean = false,
    val points: List<TrackPoint> = emptyList(),
    val distanceMeters: Double = 0.0,
    val startTime: Long = 0L,
    val endTime: Long = 0L,
) {
    val isFinished: Boolean get() = !isTracking && endTime > 0L
}

/** Single source of truth shared by the service (writer) and the UI (reader). */
object TrackingRepository {
    private val _state = MutableStateFlow(RunState())
    val state: StateFlow<RunState> = _state.asStateFlow()

    fun start(mode: WalkMode) {
        _state.value = RunState(
            mode = mode,
            isTracking = true,
            startTime = System.currentTimeMillis(),
            indoorPath = if (mode == WalkMode.INDOOR)
                listOf(PdrPoint(0f, 0f, System.currentTimeMillis())) else emptyList(),
        )
    }

    fun addPdrPoint(p: PdrPoint) {
        _state.update { it.copy(indoorPath = it.indoorPath + p) }
    }

    /** Indoors the distance comes from steps; outdoors GPS stays the distance source. */
    fun setSteps(steps: Int, strideMeters: Float) {
        _state.update {
            it.copy(
                steps = steps,
                distanceMeters = if (it.mode == WalkMode.INDOOR) steps * strideMeters.toDouble()
                else it.distanceMeters
            )
        }
    }

    fun addPoint(point: TrackPoint, metersFromPrevious: Float) {
        _state.update {
            it.copy(
                points = it.points + point,
                distanceMeters = it.distanceMeters + metersFromPrevious,
            )
        }
    }

    fun stop() {
        _state.update { it.copy(isTracking = false, endTime = System.currentTimeMillis()) }
    }

    fun reset() {
        _state.value = RunState()
    }
}
