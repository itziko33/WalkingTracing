package com.example.walktracker

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import java.util.Locale
import kotlin.math.max

/**
 * Foreground service that keeps GPS running while the screen is off
 * and accumulates distance.
 */
class TrackingService : Service() {

    companion object {
        const val ACTION_START = "walktracker.START"
        const val ACTION_STOP = "walktracker.STOP"
        private const val CHANNEL_ID = "tracking"
        private const val NOTIF_ID = 1

        // Filtering thresholds — tune these after a few real walks
        private const val MAX_ACCURACY_M = 25f      // ignore fixes worse than this
        private const val MIN_STEP_M = 3f           // ignore GPS jitter while standing
        private const val MAX_SPEED_MPS = 12f       // ignore impossible jumps (~43 km/h)
    }

    private lateinit var fused: FusedLocationProviderClient
    private var lastAccepted: Location? = null

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.locations.forEach(::handleLocation)
        }
    }

    override fun onCreate() {
        super.onCreate()
        fused = LocationServices.getFusedLocationProviderClient(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startTracking()
            ACTION_STOP -> stopTracking()
        }
        return START_NOT_STICKY
    }

    private fun startTracking() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            stopSelf()
            return
        }

        createChannel()
        ServiceCompat.startForeground(
            this,
            NOTIF_ID,
            buildNotification(0.0),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        )

        lastAccepted = null
        TrackingRepository.start()

        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000L)
            .setMinUpdateIntervalMillis(1000L)
            .setWaitForAccurateLocation(true)
            .build()

        try {
            fused.requestLocationUpdates(request, callback, Looper.getMainLooper())
        } catch (e: SecurityException) {
            stopTracking()
        }
    }

    private fun handleLocation(loc: Location) {
        if (!loc.hasAccuracy() || loc.accuracy > MAX_ACCURACY_M) return

        val prev = lastAccepted
        if (prev == null) {
            lastAccepted = loc
            TrackingRepository.addPoint(TrackPoint(loc.latitude, loc.longitude, loc.time), 0f)
            return
        }

        val step = prev.distanceTo(loc)
        // Jitter filter: movement must exceed noise level
        if (step < max(MIN_STEP_M, loc.accuracy / 2f)) return

        // Spike filter: reject teleports
        val dtSec = (loc.time - prev.time) / 1000f
        if (dtSec > 0 && step / dtSec > MAX_SPEED_MPS) return

        lastAccepted = loc
        TrackingRepository.addPoint(TrackPoint(loc.latitude, loc.longitude, loc.time), step)

        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_ID, buildNotification(TrackingRepository.state.value.distanceMeters))
    }

    private fun stopTracking() {
        fused.removeLocationUpdates(callback)
        TrackingRepository.stop()
        WalkStorage.save(applicationContext, TrackingRepository.state.value)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        fused.removeLocationUpdates(callback)
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Walk tracking", NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(meters: Double): Notification {
        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, TrackingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("Walk in progress")
            .setContentText(String.format(Locale.US, "%.2f km", meters / 1000.0))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stop)
            .build()
    }
}
