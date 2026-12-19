package com.example.walktracker

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class TrackPoint(val lat: Double, val lon: Double, val time: Long)

data class RunState(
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

    fun start() {
        _state.value = RunState(isTracking = true, startTime = System.currentTimeMillis())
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
