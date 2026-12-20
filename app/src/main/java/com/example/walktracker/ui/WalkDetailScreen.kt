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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.walktracker.SavedWalk
import com.example.walktracker.WalkMode
import com.example.walktracker.WalkStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun WalkDetailScreen(walkId: Long, onBack: () -> Unit) {
    val context = LocalContext.current
    val walk by produceState<SavedWalk?>(initialValue = null, walkId) {
        value = withContext(Dispatchers.IO) { WalkStorage.load(context, walkId) }
    }
    var confirmDelete by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(16.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ Back") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { confirmDelete = true }, enabled = walk != null) {
                Text("Delete", color = Color(0xFFD32F2F))
            }
        }

        val w = walk
        if (w == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            Text(formatDate(w.startTime), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Card(Modifier.fillMaxWidth()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Stat("Distance", formatKm(w.distanceMeters))
                    Stat("Time", formatElapsed(w.durationMs))
                    Stat("Pace", formatPaceOf(w.durationMs, w.distanceMeters))
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Stat("Steps", "${w.steps}")
                    Stat("Mode", if (w.mode == WalkMode.INDOOR) "Indoor" else "Outdoor")
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "${w.steps} steps · ${if (w.mode == WalkMode.INDOOR) "Indoor" else "Outdoor"}",
                color = Color.Gray
            )
            Spacer(Modifier.height(12.dp))
            if (w.mode == WalkMode.OUTDOOR && w.points.size > 1) {
                RouteMap(
                    points = w.points,
                    fitWholeRoute = true,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            } else {
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    if (w.indoorPath.size > 1) {
                        IndoorPathView(path = w.indoorPath, modifier = Modifier.fillMaxSize())
                    } else {
                        Text("No route recorded", color = Color.Gray)
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this walk?") },
            text = { Text("This can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    WalkStorage.delete(context, walkId)
                    confirmDelete = false
                    onBack()
                }) { Text("Delete", color = Color(0xFFD32F2F)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.Gray)
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    }
}