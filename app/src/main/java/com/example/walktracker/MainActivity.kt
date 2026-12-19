package com.example.walktracker

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Surface
import androidx.core.content.ContextCompat
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.example.walktracker.ui.HistoryScreen
import com.example.walktracker.ui.RunScreen
import com.example.walktracker.ui.WalkDetailScreen
import com.example.walktracker.ui.theme.WalkTrackerTheme
import org.osmdroid.config.Configuration

class MainActivity : ComponentActivity() {

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            if (result[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
                startTracking()
            } else {
                Toast.makeText(this, "Precise location is required to measure distance", Toast.LENGTH_LONG).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Required by the OpenStreetMap tile usage policy
        Configuration.getInstance().userAgentValue = "com.nodejs.walktracker/1.0"

        setContent {
            WalkTrackerTheme {
                Surface {
                    var screen by rememberSaveable { mutableStateOf("run") }
                var selectedId by rememberSaveable { mutableLongStateOf(0L) }

                when (screen) {
                    "history" -> {
                        BackHandler { screen = "run" }
                        HistoryScreen(
                            onBack = { screen = "run" },
                            onOpen = { id -> selectedId = id; screen = "detail" }
                        )
                    }
                    "detail" -> {
                        BackHandler { screen = "history" }
                        WalkDetailScreen(
                            walkId = selectedId,
                            onBack = { screen = "history" }
                        )
                    }
                    else -> RunScreen(
                        onStart = ::requestPermissionsAndStart,
                        onStop = ::stopTracking,
                        onReset = TrackingRepository::reset,
                        onOpenHistory = { screen = "history" },
                    )
                }
            }
            }
        }
    }

    private fun requestPermissionsAndStart() {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms += Manifest.permission.POST_NOTIFICATIONS
        }
        permissionLauncher.launch(perms.toTypedArray())
    }

    private fun startTracking() {
        ContextCompat.startForegroundService(
            this,
            Intent(this, TrackingService::class.java).setAction(TrackingService.ACTION_START)
        )
    }

    private fun stopTracking() {
        startService(Intent(this, TrackingService::class.java).setAction(TrackingService.ACTION_STOP))
    }
}
