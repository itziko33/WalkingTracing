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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.walktracker.SavedWalk
import com.example.walktracker.Split
import com.example.walktracker.WalkMode
import com.example.walktracker.WalkStats
import com.example.walktracker.WalkStorage
import com.example.walktracker.WalkSummary
import com.example.walktracker.WeightSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun WalkDetailScreen(walkId: Long, onBack: () -> Unit) {
    val context = LocalContext.current
    val walk by produceState<SavedWalk?>(initialValue = null, walkId) {
        value = withContext(Dispatchers.IO) { WalkStorage.load(context, walkId) }
    }
    val summary = remember(walk) { walk?.let { WalkStats.summarize(it, WeightSettings.get(context)) } }
    var tab by rememberSaveable { mutableIntStateOf(0) }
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
        val s = summary
        if (w == null || s == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            Text(formatDate(w.startTime), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                if (w.mode == WalkMode.INDOOR) "Indoor walk" else "Outdoor walk",
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(8.dp))

            TabRow(selectedTabIndex = tab) {
                listOf("Summary", "Route", "Laps").forEachIndexed { i, title ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(title) })
                }
            }
            Spacer(Modifier.height(8.dp))

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (tab) {
                    0 -> SummaryList(s)
                    1 -> RoutePanel(w)
                    else -> LapsTable(s.splits)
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
private fun SummaryList(s: WalkSummary) {
    fun m(v: Double?) = v?.let { "${it.roundToInt()} m" } ?: "—"
    val rows = listOf(
        "Duration" to formatElapsed(s.durationMs),
        "Distance" to formatKm(s.distanceM),
        "Avg speed" to String.format(Locale.US, "%.1f km/h", s.avgSpeedKmh),
        "Avg pace" to paceText(s.avgPaceSecPerKm),
        "Max speed" to (s.maxSpeedKmh?.let { String.format(Locale.US, "%.1f km/h", it) } ?: "—"),
        "Elevation gain" to m(s.elevGainM),
        "Min altitude" to m(s.minAltM),
        "Max altitude" to m(s.maxAltM),
        "Energy" to "${s.energyKcal.roundToInt()} kcal",
        "Steps" to "${s.steps}",
    )
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        rows.forEach { (label, value) ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(label, style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun RoutePanel(w: SavedWalk) {
    when {
        w.mode == WalkMode.OUTDOOR && w.points.size > 1 ->
            RouteMap(points = w.points, fitWholeRoute = true, modifier = Modifier.fillMaxSize())
        w.indoorPath.size > 1 ->
            IndoorPathView(path = w.indoorPath, modifier = Modifier.fillMaxSize())
        else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No route recorded", color = Color.Gray)
        }
    }
}

@Composable
private fun LapsTable(splits: List<Split>) {
    if (splits.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No lap data for this walk", color = Color.Gray)
        }
        return
    }
    val fastest = splits.filter { it.isFull }.minByOrNull { it.paceSecPerKm }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
        ) {
            Text("Km", Modifier.weight(1.2f), fontWeight = FontWeight.Bold, color = Color.Gray)
            Text("Time", Modifier.weight(1f), fontWeight = FontWeight.Bold, color = Color.Gray)
            Text("Pace", Modifier.weight(1.3f), fontWeight = FontWeight.Bold, color = Color.Gray, textAlign = TextAlign.End)
        }
        HorizontalDivider()
        splits.forEach { sp ->
            val isFastest = sp == fastest && splits.count { it.isFull } > 1
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp)
            ) {
                Text(
                    if (sp.isFull) "${sp.km}" else "${sp.km}  (${formatKm(sp.distanceM)})",
                    Modifier.weight(1.2f),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(formatElapsed(sp.durationMs), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(
                    paceText(sp.paceSecPerKm),
                    Modifier.weight(1.3f),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isFastest) Color(0xFF2E7D32) else Color.Unspecified,
                    textAlign = TextAlign.End
                )
            }
            HorizontalDivider()
        }
    }
}

private fun paceText(secPerKm: Double): String {
    if (secPerKm <= 0.0 || secPerKm.isInfinite()) return "--:--"
    val total = secPerKm.roundToInt()
    return String.format(Locale.US, "%d:%02d /km", total / 60, total % 60)
}
