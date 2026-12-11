package com.silver.drive

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.os.Looper
import kotlinx.coroutines.delay
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Night = Color(0xFF080A0D)
private val Panel = Color(0xFF14181D)
private val Silver = Color(0xFFD8DEE5)
private val Gold = Color(0xFFD6AE58)
private val Muted = Color(0xFF87919C)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SilverDriveApp() }
    }
}

@Composable
fun SilverDriveApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("silver_drive", Context.MODE_PRIVATE) }
    var distanceText by remember { mutableStateOf(prefs.getString("route_distance", "") ?: "") }
    var speedText by remember { mutableStateOf(prefs.getString("route_speed", "") ?: "") }
    var locationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }
    var liveSpeed by remember { mutableStateOf<Float?>(null) }
    var gpsStatus by remember { mutableStateOf(if (locationPermission) "CONNECTING TO GPS" else "LOCATION PERMISSION REQUIRED") }
    var tripActive by remember { mutableStateOf(prefs.getBoolean("trip_active", false)) }
    var tripDistanceMeters by remember { mutableStateOf(prefs.getFloat("trip_distance_m", 0f)) }
    var tripStartWallTime by remember { mutableStateOf(prefs.getLong("trip_start_wall", 0L)) }
    var tripElapsedSeconds by remember { mutableStateOf(0L) }
    var lastTripSummary by remember { mutableStateOf(prefs.getString("last_trip_summary", "No completed trips yet") ?: "No completed trips yet") }
    var tripNotice by remember { mutableStateOf("") }

    LaunchedEffect(tripActive, tripStartWallTime) {
        while (tripActive && tripStartWallTime > 0L) {
            tripElapsedSeconds = ((System.currentTimeMillis() - tripStartWallTime) / 1000L).coerceAtLeast(0L)
            tripDistanceMeters = prefs.getFloat("trip_distance_m", tripDistanceMeters)
            delay(1000L)
        }
    }
    LaunchedEffect(tripActive, locationPermission) {
        if (tripActive && locationPermission) {
            val serviceIntent = Intent(context, TripTrackingService::class.java).setAction(TripTrackingService.ACTION_START)
            try { context.startForegroundService(serviceIntent) } catch (_: Exception) { tripNotice = "Could not restart background trip tracking." }
        }
    }
    val fusedClient = remember { LocationServices.getFusedLocationProviderClient(context) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        locationPermission = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        gpsStatus = if (locationPermission) "CONNECTING TO GPS" else "LOCATION PERMISSION DENIED"
    }
    val locationCallback = remember {
        object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val fix = result.lastLocation ?: return
                val fresh = System.currentTimeMillis() - fix.time <= 10_000
                val accurate = !fix.hasAccuracy() || fix.accuracy <= 50f
                if (fix.isFromMockProvider) {
                    liveSpeed = null
                    gpsStatus = "MOCK LOCATION DETECTED"
                } else if (fresh && accurate) {
                    liveSpeed = if (fix.hasSpeed()) (fix.speed * 3.6f).coerceAtLeast(0f) else null
                    gpsStatus = "GPS LIVE"
                } else {
                    liveSpeed = null
                    gpsStatus = "WAITING FOR ACCURATE GPS"
                }
            }
        }
    }
    DisposableEffect(locationPermission) {
        if (locationPermission) {
            val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1500L)
                .setMinUpdateIntervalMillis(1000L)
                .build()
            try {
                fusedClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
            } catch (_: SecurityException) {
                gpsStatus = "LOCATION PERMISSION REQUIRED"
            }
        }
        onDispose { fusedClient.removeLocationUpdates(locationCallback) }
    }

    val distance = distanceText.toDoubleOrNull()?.takeIf { it > 0.0 }
    val averageSpeed = speedText.toDoubleOrNull()?.takeIf { it > 0.0 }
    val etaMinutes = if (distance != null && averageSpeed != null) {
        ((distance / averageSpeed) * 60.0).toInt().coerceAtLeast(1)
    } else null

    MaterialTheme(colorScheme = darkColorScheme(
        background = Night, surface = Panel, primary = Gold,
        onBackground = Silver, onSurface = Silver
    )) {
        Surface(Modifier.fillMaxSize(), color = Night) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("S I L V E R", color = Silver, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text("D R I V E", color = Gold, fontSize = 11.sp, letterSpacing = 3.sp)
                    }
                    Icon(Icons.Default.DirectionsCar, null, tint = Gold, modifier = Modifier.size(28.dp))
                }
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("DRIVING COCKPIT", color = Muted, fontSize = 11.sp, letterSpacing = 2.sp)
                    Text("OFFLINE MODE", color = Gold, fontSize = 10.sp, letterSpacing = 1.sp)
                }
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                    SpeedGauge(speedKmh = liveSpeed, status = gpsStatus,
                        onEnableGps = {
                            permissionLauncher.launch(arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            ))
                        })
                }
                val tripKm = tripDistanceMeters / 1000f
                val tripHours = tripElapsedSeconds / 3600f
                val tripAverage = if (tripHours > 0f) tripKm / tripHours else 0f
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard("TRIP DISTANCE", String.format(java.util.Locale.US, "%.2f", tripKm), "km", Modifier.weight(1f))
                    MetricCard("TRIP TIME", formatClock(tripElapsedSeconds), "", Modifier.weight(1f))
                    MetricCard("AVG. SPEED", if (tripAverage > 0f) tripAverage.toInt().toString() else "0", "km/h", Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
                TripControlCard(
                    active = tripActive,
                    gpsReady = locationPermission && gpsStatus == "GPS LIVE",
                    notice = tripNotice,
                    onStart = {
                        if (!locationPermission) {
                            tripNotice = "Grant location permission before starting a trip."
                            permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                        } else {
                            tripDistanceMeters = 0f
                            tripElapsedSeconds = 0L
                            tripStartWallTime = System.currentTimeMillis()
                            tripActive = true
                            tripNotice = "Background trip recording started."
                            prefs.edit().putBoolean("trip_active", true)
                                .putFloat("trip_distance_m", 0f)
                                .putLong("trip_start_wall", tripStartWallTime).apply()
                            try {
                                context.startForegroundService(
                                    Intent(context, TripTrackingService::class.java).setAction(TripTrackingService.ACTION_START)
                                )
                            } catch (_: Exception) {
                                tripActive = false
                                prefs.edit().putBoolean("trip_active", false).apply()
                                tripNotice = "Unable to start background tracking. Check location permission."
                            }
                        }
                    },
                    onStop = {
                        val summary = "Distance %.2f km • Time %s • Avg %d km/h".format(
                            java.util.Locale.US, tripKm, formatClock(tripElapsedSeconds), tripAverage.toInt()
                        )
                        lastTripSummary = summary
                        prefs.edit().putString("last_trip_summary", summary)
                            .putBoolean("trip_active", false).remove("trip_start_wall").apply()
                        context.startService(Intent(context, TripTrackingService::class.java).setAction(TripTrackingService.ACTION_STOP))
                        tripActive = false
                        tripNotice = "Trip saved on this device."
                    }
                )
                Text("LAST TRIP", color = Gold, fontSize = 9.sp, letterSpacing = 1.5.sp)
                Text(lastTripSummary, color = Muted, fontSize = 10.sp)
                Spacer(Modifier.height(14.dp))
                RouteEtaCard(
                    distanceText = distanceText,
                    speedText = speedText,
                    etaMinutes = etaMinutes,
                    onDistanceChange = {
                        distanceText = it
                        prefs.edit().putString("route_distance", it).apply()
                    },
                    onSpeedChange = {
                        speedText = it
                        prefs.edit().putString("route_speed", it).apply()
                    }
                )
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickTile("Compass", Icons.Default.Explore, Modifier.weight(1f))
                    QuickTile("Fuel Cost", Icons.Default.LocalGasStation, Modifier.weight(1f))
                    QuickTile("Trip Log", Icons.Default.Route, Modifier.weight(1f))
                }
                Spacer(Modifier.height(16.dp))
                Text("GPS: $gpsStatus", color = Muted, fontSize = 9.sp, letterSpacing = 1.2.sp)
                Spacer(Modifier.height(6.dp))
                Text("PREMIUM AUTOMOTIVE • v0.5.0", color = Muted, fontSize = 9.sp, letterSpacing = 1.2.sp)
            }
        }
    }
}

@Composable
private fun SpeedGauge(speedKmh: Float?, status: String, onEnableGps: () -> Unit) {
    Box(Modifier.fillMaxWidth().aspectRatio(1.7f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 13.dp.toPx()
            val diameter = size.minDimension * .82f
            val topLeft = androidx.compose.ui.geometry.Offset((size.width-diameter)/2, (size.height-diameter)/2)
            drawArc(Color(0xFF303840), 135f, 270f, false, topLeft,
                androidx.compose.ui.geometry.Size(diameter, diameter),
                style = Stroke(stroke, cap = StrokeCap.Round))
            drawArc(Brush.sweepGradient(listOf(Gold, Silver, Gold)), 135f, 0f, false, topLeft,
                androidx.compose.ui.geometry.Size(diameter, diameter),
                style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("LIVE VEHICLE SPEED", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
            Text(speedKmh?.let { it.toInt().toString() } ?: "— —", color = Silver, fontSize = 48.sp, fontWeight = FontWeight.Light)
            Text("km/h", color = Gold, fontSize = 12.sp)
            Spacer(Modifier.height(5.dp))
            Text(status, color = Gold, fontSize = 9.sp, letterSpacing = 1.5.sp)
            if (speedKmh == null) {
                TextButton(onClick = onEnableGps) {
                    Text(if (status == "LOCATION PERMISSION REQUIRED" || status == "LOCATION PERMISSION DENIED") "ENABLE GPS" else "RETRY GPS",
                        color = Gold, fontSize = 10.sp)
                }
            }
        }
    }
}

@Composable
private fun RouteEtaCard(
    distanceText: String,
    speedText: String,
    etaMinutes: Int?,
    onDistanceChange: (String) -> Unit,
    onSpeedChange: (String) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Route, null, tint = Gold, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("ROUTE TIME ESTIMATOR", color = Silver, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = distanceText, onValueChange = onDistanceChange,
                    modifier = Modifier.weight(1f), label = { Text("Distance (km)") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                OutlinedTextField(
                    value = speedText, onValueChange = onSpeedChange,
                    modifier = Modifier.weight(1f), label = { Text("Avg. speed") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("ESTIMATED DRIVING TIME", color = Muted, fontSize = 9.sp, letterSpacing = 1.sp)
                    Text(etaMinutes?.let { formatDuration(it) } ?: "Enter valid values",
                        color = if (etaMinutes != null) Gold else Muted,
                        fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                }
                Icon(Icons.Default.Schedule, null, tint = Gold, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.height(7.dp))
            Text("Estimate only; excludes traffic, stops and road conditions.", color = Muted, fontSize = 9.sp)
        }
    }
}

private fun formatClock(totalSeconds: Long): String {
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) "%d:%02d:%02d".format(hours, minutes, seconds)
    else "%02d:%02d".format(minutes, seconds)
}

@Composable
private fun TripControlCard(
    active: Boolean,
    gpsReady: Boolean,
    notice: String,
    onStart: () -> Unit,
    onStop: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Route, null, tint = Gold)
                Spacer(Modifier.width(8.dp))
                Text("TRIP RECORDER", color = Silver, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                Spacer(Modifier.weight(1f))
                Text(if (active) "RECORDING" else "READY", color = if (active) Gold else Muted, fontSize = 9.sp)
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = if (active) onStop else onStart,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = if (active) Color(0xFF713B35) else Gold)
            ) {
                Icon(if (active) Icons.Default.Stop else Icons.Default.PlayArrow, null)
                Spacer(Modifier.width(8.dp))
                Text(if (active) "END AND SAVE TRIP" else "START TRIP", color = if (active) Silver else Night)
            }
            Text(
                if (active) "Distance is calculated from filtered GPS points. Keep the app open."
                else if (gpsReady) "GPS is ready. Start when safely parked."
                else "GPS permission and a valid fix are needed to record distance.",
                color = Muted, fontSize = 9.sp
            )
            if (notice.isNotBlank()) Text(notice, color = Gold, fontSize = 9.sp)
        }
    }
}

private fun formatDuration(totalMinutes: Int): String {
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}

@Composable
private fun MetricCard(title: String, value: String, unit: String, modifier: Modifier = Modifier) {
    Column(modifier.background(Panel, RoundedCornerShape(14.dp)).padding(12.dp)) {
        Text(title, color = Muted, fontSize = 8.sp, letterSpacing = 1.sp)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, color = Silver, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(3.dp))
            Text(unit, color = Gold, fontSize = 10.sp, modifier = Modifier.padding(bottom = 3.dp))
        }
    }
}

@Composable
private fun QuickTile(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier) {
    Column(modifier.background(Panel, RoundedCornerShape(14.dp)).padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = Gold, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(7.dp))
        Text(label, color = Silver, fontSize = 10.sp)
    }
}
