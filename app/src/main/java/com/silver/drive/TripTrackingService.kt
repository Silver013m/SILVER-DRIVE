package com.silver.drive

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
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

class TripTrackingService : Service() {
    companion object {
        const val ACTION_START = "com.silver.drive.action.START_TRIP"
        const val ACTION_STOP = "com.silver.drive.action.STOP_TRIP"
        private const val CHANNEL_ID = "silver_drive_trip"
        private const val NOTIFICATION_ID = 4051
    }

    private val prefs by lazy { getSharedPreferences("silver_drive", MODE_PRIVATE) }
    private var previousLocation: Location? = null
    private var totalDistanceMeters = 0f
    private val fused by lazy { LocationServices.getFusedLocationProviderClient(this) }

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val fix = result.lastLocation ?: return
            val ageMs = System.currentTimeMillis() - fix.time
            if (fix.isFromMockProvider || ageMs !in 0..10_000 || !fix.hasAccuracy() || fix.accuracy > 35f) {
                previousLocation = null
                return
            }
            val previous = previousLocation
            val elapsedSeconds = previous?.let {
                (fix.elapsedRealtimeNanos - it.elapsedRealtimeNanos) / 1_000_000_000f
            }
            val segment = previous?.distanceTo(fix)
            val speed = calculateSpeedKmh(
                reportedSpeedMps = if (fix.hasSpeed()) fix.speed else null,
                distanceMeters = segment,
                elapsedSeconds = elapsedSeconds
            )
            if (speed != null) prefs.edit().putFloat("live_speed_kmh", speed).apply()
            if (previous != null && segment != null) {
                val impliedSpeed = if (elapsedSeconds != null && elapsedSeconds > 0f) {
                    segment / elapsedSeconds
                } else {
                    Float.MAX_VALUE
                }
                if (segment in 2f..1000f && impliedSpeed <= 55f) {
                    totalDistanceMeters += segment
                    prefs.edit().putFloat("trip_distance_m", totalDistanceMeters).apply()
                }
            }
            previousLocation = fix
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopTracking()
            stopSelf()
            return START_NOT_STICKY
        }
        if (!prefs.getBoolean("trip_active", false)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            prefs.edit().putBoolean("trip_active", false).apply()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        totalDistanceMeters = prefs.getFloat("trip_distance_m", 0f)
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000L)
            .setMinUpdateIntervalMillis(1000L)
            .build()
        try {
            fused.removeLocationUpdates(callback)
            fused.requestLocationUpdates(request, callback, Looper.getMainLooper())
        } catch (_: SecurityException) {
            prefs.edit().putBoolean("trip_active", false).apply()
            stopTracking()
            stopSelf()
        }
        return START_STICKY
    }

    private fun stopTracking() {
        fused.removeLocationUpdates(callback)
        prefs.edit().putBoolean("trip_active", false).apply()
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Trip recording", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("SILVER DRIVE")
            .setContentText("Trip recording is active")
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}