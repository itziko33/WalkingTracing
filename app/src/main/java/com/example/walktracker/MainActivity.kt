package com.example.walktracker

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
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

    private var pendingMode = WalkMode.OUTDOOR

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            when (pendingMode) {
                WalkMode.OUTDOOR ->
                    if (granted(Manifest.permission.ACCESS_FINE_LOCATION)) startTracking(WalkMode.OUTDOOR)
                    else toast("Precise location is required for outdoor walks")
                WalkMode.INDOOR ->
                    if (activityGranted()) startTracking(WalkMode.INDOOR)
                    else toast("Physical activity permission is required to count steps")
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

    private fun requestPermissionsAndStart(mode: WalkMode) {
        if (mode == WalkMode.INDOOR &&
            !packageManager.hasSystemFeature(PackageManager.FEATURE_SENSOR_STEP_COUNTER)
        ) {
            toast("This device has no step counter sensor")
            return
        }
        pendingMode = mode
        val perms = mutableListOf<String>()
        if (mode == WalkMode.OUTDOOR) {
            perms += Manifest.permission.ACCESS_FINE_LOCATION
            perms += Manifest.permission.ACCESS_COARSE_LOCATION
        }
        // Steps are counted in both modes
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            perms += Manifest.permission.ACTIVITY_RECOGNITION
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms += Manifest.permission.POST_NOTIFICATIONS
        }
        permissionLauncher.launch(perms.toTypedArray())
    }

    private fun startTracking(mode: WalkMode) {
        ContextCompat.startForegroundService(
            this,
            Intent(this, TrackingService::class.java)
                .setAction(TrackingService.ACTION_START)
                .putExtra(TrackingService.EXTRA_MODE, mode.name)
                .putExtra(TrackingService.EXTRA_STRIDE, StrideSettings.get(this) / 100f)
        )
    }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun activityGranted() =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || granted(Manifest.permission.ACTIVITY_RECOGNITION)

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    private fun stopTracking() {
        startService(Intent(this, TrackingService::class.java).setAction(TrackingService.ACTION_STOP))
    }
}
