package com.example.walktracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import com.example.walktracker.TrackingRepository
import com.example.walktracker.WalkMode
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun RunScreen(
    onStart: (WalkMode) -> Unit,

    onStop: () -> Unit,
    onReset: () -> Unit,
    onOpenHistory: () -> Unit,
) {

    val state by TrackingRepository.state.collectAsStateWithLifecycle()
    var selectedMode by rememberSaveable { mutableStateOf(WalkMode.OUTDOOR) }

    // Ticks every second while tracking so the timer updates
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.isTracking) {
        while (state.isTracking) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }

    val elapsedMs = when {
        state.isTracking -> now - state.startTime
        state.isFinished -> state.endTime - state.startTime
        else -> 0L
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(16.dp)
    ) {
        Text(
            text = when {
                state.isTracking -> "Walking…"
                state.isFinished -> "Walk summary"
                else -> "Ready"
            },
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(12.dp))

        Card(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Stat("Distance", String.format(Locale.US, "%.2f km", state.distanceMeters / 1000.0))
                Stat("Time", formatDuration(elapsedMs))
                Stat("Pace", formatPace(elapsedMs, state.distanceMeters))
            }
            if (state.isTracking || state.isFinished) {
                Text(
                    "${state.steps} steps · ${if (state.mode == WalkMode.INDOOR) "Indoor" else "Outdoor"}",
                    color = Color.Gray,
                    modifier = Modifier.padding(start = 16.dp, bottom = 12.dp)
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            if (state.mode == WalkMode.INDOOR && (state.isTracking || state.isFinished)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "${state.steps}",
                        style = MaterialTheme.typography.displayLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text("steps", color = Color.Gray)
                }
            } else if (state.points.isNotEmpty()) {
                RouteMap(
                    points = state.points,
                    fitWholeRoute = state.isFinished,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    if (state.isTracking) "Waiting for GPS fix…" else "Press Start to begin a walk",
                    color = Color.Gray
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        if (!state.isTracking && !state.isFinished) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ModeButton("Outdoor (GPS)", selectedMode == WalkMode.OUTDOOR, Modifier.weight(1f)) {
                    selectedMode = WalkMode.OUTDOOR
                }
                ModeButton("Indoor (steps)", selectedMode == WalkMode.INDOOR, Modifier.weight(1f)) {
                    selectedMode = WalkMode.INDOOR
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        when {
            state.isTracking -> Button(
                onClick = onStop,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F))
            ) { Text("Stop") }

            state.isFinished -> OutlinedButton(
                onClick = onReset,
                modifier = Modifier.fillMaxWidth()
            ) { Text("New walk") }

            else -> Button(
                onClick = { onStart(selectedMode) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Start") }
        }

        if (!state.isTracking) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onOpenHistory,
                modifier = Modifier.fillMaxWidth()
            ) { Text("History") }
        }
    }
}

@Composable
private fun ModeButton(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    if (selected) Button(onClick = onClick, modifier = modifier) { Text(label) }
    else OutlinedButton(onClick = onClick, modifier = modifier) { Text(label) }
}

@Composable
private fun Stat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.Gray)
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    }
}

private fun formatDuration(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}

private fun formatPace(ms: Long, meters: Double): String {
    if (meters < 50) return "--:--"
    val secPerKm = (ms / 1000.0) / (meters / 1000.0)
    val m = (secPerKm / 60).toInt()
    val s = (secPerKm % 60).toInt()
    return String.format(Locale.US, "%d:%02d /km", m, s)
}
