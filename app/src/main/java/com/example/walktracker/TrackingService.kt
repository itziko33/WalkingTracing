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
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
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
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Foreground service that keeps GPS running while the screen is off
 * and accumulates distance.
 */
class TrackingService : Service() {

    companion object {
        const val ACTION_START = "walktracker.START"
        const val ACTION_STOP = "walktracker.STOP"
        const val EXTRA_MODE = "walktracker.MODE"
        const val EXTRA_STRIDE = "walktracker.STRIDE"
        const val STRIDE_M = 0.70f              // default step length in metres
        private const val CHANNEL_ID = "tracking"
        private const val NOTIF_ID = 1

        // Filtering thresholds — tune these after a few real walks
        private const val MAX_ACCURACY_M = 25f      // ignore fixes worse than this
        private const val MIN_STEP_M = 3f           // ignore GPS jitter while standing
        private const val MAX_SPEED_MPS = 12f       // ignore impossible jumps (~43 km/h)
    }

    private lateinit var fused: FusedLocationProviderClient
    private lateinit var sensorManager: SensorManager
    private var lastAccepted: Location? = null
    private var mode = WalkMode.OUTDOOR
    private var stepBaseline = -1f
    private var strideM = STRIDE_M
    private var heading0 = Float.NaN      // direction of the first steps = "up" on the drawing

    // ---- Indoor dead reckoning ----
    private var lastStepCount = 0
    private var pdrX = 0f
    private var pdrY = 0f
    private var hSin = 0f                 // smoothed heading as sin/cos (handles 359°→0° wrap)
    private var hCos = 1f
    private var hasHeading = false
    private val rotMatrix = FloatArray(9)
    private val orientation = FloatArray(3)

    private val headingListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            SensorManager.getRotationMatrixFromVector(rotMatrix, event.values.copyOf(4))
            SensorManager.getOrientation(rotMatrix, orientation)
            val az = orientation[0]          // radians, 0 = north, clockwise
            if (!hasHeading) {
                hSin = sin(az); hCos = cos(az); hasHeading = true
            } else {
                hSin = 0.85f * hSin + 0.15f * sin(az)
                hCos = 0.85f * hCos + 0.15f * cos(az)
            }
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    private fun advancePdr(newSteps: Int) {
        if (newSteps <= 0) return
        val h = if (hasHeading) atan2(hSin, hCos) else 0f
        if (heading0.isNaN()) heading0 = h          // first walking direction becomes "up"
        val heading = h - heading0
        repeat(newSteps) {
            pdrX += strideM * sin(heading)
            pdrY += strideM * cos(heading)
        }
        TrackingRepository.addPdrPoint(PdrPoint(pdrX, pdrY, System.currentTimeMillis()))
    }

    private val stepListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val total = event.values[0]               // steps since the phone booted
            if (stepBaseline < 0f) stepBaseline = total
            val steps = (total - stepBaseline).toInt()
            if (mode == WalkMode.INDOOR) advancePdr(steps - lastStepCount)
            lastStepCount = steps
            TrackingRepository.setSteps(steps, strideM)

            if (mode == WalkMode.INDOOR) {
                getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification())
            }
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.locations.forEach(::handleLocation)
        }
    }

    override fun onCreate() {
        super.onCreate()
        fused = LocationServices.getFusedLocationProviderClient(this)
        sensorManager = getSystemService(SensorManager::class.java)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                strideM = intent.getFloatExtra(EXTRA_STRIDE, STRIDE_M)
                startTracking(
                    WalkMode.valueOf(intent.getStringExtra(EXTRA_MODE) ?: WalkMode.OUTDOOR.name)
                )
            }
            ACTION_STOP -> stopTracking()
        }
        return START_NOT_STICKY
    }

    private fun startTracking(walkMode: WalkMode) {
        mode = walkMode
        val hasLocation = granted(Manifest.permission.ACCESS_FINE_LOCATION)
        val hasActivity = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                granted(Manifest.permission.ACTIVITY_RECOGNITION)

        if ((mode == WalkMode.OUTDOOR && !hasLocation) || (mode == WalkMode.INDOOR && !hasActivity)) {
            stopSelf()
            return
        }

        lastAccepted = null
        stepBaseline = -1f
        lastStepCount = 0
        pdrX = 0f; pdrY = 0f
        hasHeading = false
        heading0 = Float.NaN
        TrackingRepository.start(mode)

        createChannel()
        ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(), foregroundType(hasActivity))

        // Steps are counted in both modes
        if (hasActivity) {
            sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)?.let {
// maxReportLatencyUs = 0 → deliver each update immediately, no batching
                sensorManager.registerListener(stepListener, it, SensorManager.SENSOR_DELAY_UI, 0)
            }
        }

        // Direction sensor only indoors (gyro + compass fused by Android)
        if (mode == WalkMode.INDOOR) {
            // GAME_ROTATION_VECTOR = gyro + accelerometer, no compass → not bent by metal indoors
            val rot = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
                ?: sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            rot?.let { sensorManager.registerListener(headingListener, it, SensorManager.SENSOR_DELAY_UI) }
        }

        // GPS only outdoors
        if (mode == WalkMode.OUTDOOR) {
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
    }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun foregroundType(hasActivity: Boolean): Int {
        var type = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && mode == WalkMode.OUTDOOR)
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && hasActivity)
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
        return type
    }

    private fun handleLocation(loc: Location) {
        if (!loc.hasAccuracy() || loc.accuracy > MAX_ACCURACY_M) return

        val prev = lastAccepted
        if (prev == null) {
            lastAccepted = loc
            TrackingRepository.addPoint(loc.toTrackPoint(), 0f)
            return
        }

        val step = prev.distanceTo(loc)
        // Jitter filter: movement must exceed noise level
        if (step < max(MIN_STEP_M, loc.accuracy / 2f)) return

        // Spike filter: reject teleports
        val dtSec = (loc.time - prev.time) / 1000f
        if (dtSec > 0 && step / dtSec > MAX_SPEED_MPS) return

        lastAccepted = loc
        TrackingRepository.addPoint(loc.toTrackPoint(), step)
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_ID, buildNotification())
    }

    /** Altitude above sea level when Android provides it (Android 14+), else GPS altitude. */
    private fun Location.toTrackPoint(): TrackPoint {
        val alt = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && hasMslAltitude() -> mslAltitudeMeters
            hasAltitude() -> altitude
            else -> Double.NaN
        }
        return TrackPoint(latitude, longitude, time, alt)
    }

    private fun stopTracking() {
        fused.removeLocationUpdates(callback)
        sensorManager.unregisterListener(stepListener)
        sensorManager.unregisterListener(headingListener)
        TrackingRepository.stop()
        WalkStorage.save(applicationContext, TrackingRepository.state.value)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        fused.removeLocationUpdates(callback)
        sensorManager.unregisterListener(stepListener)
        sensorManager.unregisterListener(headingListener)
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

    private fun buildNotification(): Notification {
        val s = TrackingRepository.state.value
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
            .setContentTitle(if (mode == WalkMode.INDOOR) "Indoor walk" else "Outdoor walk")
            .setContentText(String.format(Locale.US, "%.2f km · %d steps", s.distanceMeters / 1000.0, s.steps))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stop)
            .build()
    }
}
