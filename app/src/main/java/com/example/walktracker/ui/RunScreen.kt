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
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalContext
import com.example.walktracker.StrideSettings
import com.example.walktracker.WeightSettings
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
    val context = LocalContext.current
    var strideCm by remember { mutableIntStateOf(StrideSettings.get(context)) }
    var weightKg by remember { mutableIntStateOf(WeightSettings.get(context)) }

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
            val shownMode = if (state.isTracking || state.isFinished) state.mode else selectedMode
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Stat("Steps", "${state.steps}")
                Stat("Mode", if (shownMode == WalkMode.INDOOR) "Indoor" else "Outdoor")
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
                IndoorPathView(path = state.indoorPath, modifier = Modifier.fillMaxSize())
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
            if (selectedMode == WalkMode.INDOOR) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Step length: $strideCm cm")
                    Row {
                        OutlinedButton(onClick = {
                            strideCm = (strideCm - 1).coerceAtLeast(30)
                            StrideSettings.set(context, strideCm)
                        }) { Text("−") }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(onClick = {
                            strideCm = (strideCm + 1).coerceAtMost(120)
                            StrideSettings.set(context, strideCm)
                        }) { Text("+") }
                    }
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Body weight: $weightKg kg")
                Row {
                    OutlinedButton(onClick = {
                        weightKg = (weightKg - 1).coerceAtLeast(30)
                        WeightSettings.set(context, weightKg)
                    }) { Text("−") }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = {
                        weightKg = (weightKg + 1).coerceAtMost(200)
                        WeightSettings.set(context, weightKg)
                    }) { Text("+") }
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
