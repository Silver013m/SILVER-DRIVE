package com.silver.drive

import android.content.Context
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.os.Build
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import android.content.Intent
import android.os.Bundle
import android.content.res.Configuration
import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import androidx.core.location.LocationManagerCompat
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import org.json.JSONArray
import org.json.JSONObject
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Night = Color(0xFF080A0D)
private val Panel = Color(0xFF14181D)
private val Silver = Color(0xFFD8DEE5)
private val Gold = Color(0xFFD6AE58)
private val Muted = Color(0xFF87919C)

private fun gpsStatusLabel(status: String): String = when {
    status == "GPS LIVE" -> "GPS LIVE"
    status.contains("PERMISSION", ignoreCase = true) || status.contains("DENIED", ignoreCase = true) || status.contains("PRECISE LOCATION", ignoreCase = true) -> "GPS PERMISSION"
    status.contains("TURN ON PHONE LOCATION", ignoreCase = true) || status.contains("PROVIDER DISABLED", ignoreCase = true) -> "GPS OFF"
    status.contains("MOCK", ignoreCase = true) -> "GPS INVALID"
    status.contains("ACCURACY", ignoreCase = true) || status.contains("TOO OLD", ignoreCase = true) || status.contains("ACCURATE GPS", ignoreCase = true) -> "GPS WEAK FIX"
    status.contains("ERROR", ignoreCase = true) || status.contains("FAILED", ignoreCase = true) -> "GPS ERROR"
    status.contains("WAITING", ignoreCase = true) || status.contains("SEARCHING", ignoreCase = true) || status.contains("CHECKING", ignoreCase = true) || status.contains("CALCULATING", ignoreCase = true) -> "GPS SEARCHING"
    else -> "GPS STANDBY"
}

private fun gpsStatusColor(status: String): Color = when (gpsStatusLabel(status)) {
    "GPS LIVE" -> Color(0xFF63C98B)
    "GPS SEARCHING", "GPS STANDBY" -> Gold
    else -> Color(0xFFE07868)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SilverDriveApp() }
    }
}

@Composable
fun SilverDriveApp() {
    val context = LocalContext.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val prefs = remember { context.getSharedPreferences("silver_drive", Context.MODE_PRIVATE) }
    var distanceText by remember { mutableStateOf(prefs.getString("route_distance", "") ?: "") }
    var speedText by remember { mutableStateOf(prefs.getString("route_speed", "") ?: "") }
    var locationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }
    var liveSpeed by remember { mutableStateOf<Float?>(null) }
    var liveAcceleration by remember { mutableStateOf<Float?>(null) }
    var estimatedHorsepower by remember { mutableStateOf<Float?>(null) }
    var gpsRetryToken by remember { mutableIntStateOf(0) }
    val previousSpeedLocation = remember { mutableStateOf<Location?>(null) }
    var gpsStatus by remember { mutableStateOf(if (locationPermission) "CHECKING LOCATION SERVICES" else "PRECISE LOCATION PERMISSION REQUIRED") }
    var tripActive by remember { mutableStateOf(prefs.getBoolean("trip_active", false)) }
    var tripDistanceMeters by remember { mutableStateOf(prefs.getFloat("trip_distance_m", 0f)) }
    var tripStartWallTime by remember { mutableStateOf(prefs.getLong("trip_start_wall", 0L)) }
    var tripElapsedSeconds by remember { mutableStateOf(0L) }
    var lastTripSummary by remember { mutableStateOf(prefs.getString("last_trip_summary", "No completed trips yet") ?: "No completed trips yet") }
    var tripNotice by remember { mutableStateOf("") }
    var fuelPriceText by remember { mutableStateOf(prefs.getString("fuel_price_litre", "") ?: "") }
    var fuelConsumptionText by remember { mutableStateOf(prefs.getString("fuel_consumption", "7.5") ?: "7.5") }
    var savedTrips by remember { mutableStateOf(prefs.getString("trip_history_json", "[]") ?: "[]") }
    var headingDegrees by remember { mutableStateOf<Float?>(null) }

    DisposableEffect(context) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val listener = object : SensorEventListener {
            private val rotation = FloatArray(9)
            private val orientation = FloatArray(3)
            override fun onSensorChanged(event: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(rotation, event.values)
                SensorManager.getOrientation(rotation, orientation)
                headingDegrees = ((Math.toDegrees(orientation[0].toDouble()).toFloat() + 360f) % 360f)
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (rotationSensor != null) sensorManager.registerListener(listener, rotationSensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sensorManager.unregisterListener(listener) }
    }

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
    val gpsLocationManager = remember { context.getSystemService(Context.LOCATION_SERVICE) as LocationManager }
    val nativeGpsListener = remember {
        LocationListener { fix ->
            val fresh = System.currentTimeMillis() - fix.time in 0L..20_000L
            val accurate = fix.hasAccuracy() && fix.accuracy <= 35f
            if (fix.isFromMockProvider) {
                liveSpeed = null
                liveAcceleration = null
                estimatedHorsepower = null
                previousSpeedLocation.value = null
                gpsStatus = "MOCK LOCATION DETECTED"
            } else if (fresh && accurate) {
                val previous = previousSpeedLocation.value
                val elapsedSeconds = previous?.let {
                    (fix.elapsedRealtimeNanos - it.elapsedRealtimeNanos) / 1_000_000_000f
                }
                val measuredSpeed = calculateSpeedKmh(
                    reportedSpeedMps = if (fix.hasSpeed()) fix.speed else null,
                    distanceMeters = previous?.distanceTo(fix),
                    elapsedSeconds = elapsedSeconds
                )
                liveAcceleration = estimateLongitudinalAcceleration(liveSpeed, measuredSpeed, elapsedSeconds)
                liveSpeed = measuredSpeed
                estimatedHorsepower = measuredSpeed?.let { estimatePeugeot405Horsepower(it, liveAcceleration) }
                previousSpeedLocation.value = fix
                gpsStatus = if (liveSpeed != null) "GPS LIVE" else "GPS FIX RECEIVED - WAITING FOR SPEED"
            } else {
                liveSpeed = null
                liveAcceleration = null
                estimatedHorsepower = null
                previousSpeedLocation.value = null
                gpsStatus = "GPS FIX TOO OLD OR LOW ACCURACY"
            }
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        locationPermission = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true
        gpsStatus = if (locationPermission) "CHECKING LOCATION SERVICES" else if (grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true) "PRECISE LOCATION REQUIRED - SELECT ACCURATE" else "LOCATION PERMISSION DENIED"
    }
    LaunchedEffect(Unit) {
        if (!locationPermission) {
            permissionLauncher.launch(arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ))
        }
    }
    val locationCallback = remember {
        object : LocationCallback() {
            override fun onLocationAvailability(availability: com.google.android.gms.location.LocationAvailability) {
                if (!availability.isLocationAvailable && liveSpeed == null) {
                    gpsStatus = "WAITING FOR GPS FIX"
                }
            }
            override fun onLocationResult(result: LocationResult) {
                val fix = result.lastLocation ?: return
                val fresh = System.currentTimeMillis() - fix.time in 0L..20_000L
                val accurate = fix.hasAccuracy() && fix.accuracy <= 35f
                if (fix.isFromMockProvider) {
                    liveSpeed = null
                    previousSpeedLocation.value = null
                    gpsStatus = "MOCK LOCATION DETECTED"
                } else if (fresh && accurate) {
                    val previous = previousSpeedLocation.value
                    val elapsedSeconds = previous?.let {
                        (fix.elapsedRealtimeNanos - it.elapsedRealtimeNanos) / 1_000_000_000f
                    }
                    val distanceMeters = previous?.distanceTo(fix)
                    val measuredSpeed = calculateSpeedKmh(
                        reportedSpeedMps = if (fix.hasSpeed()) fix.speed else null,
                        distanceMeters = distanceMeters,
                        elapsedSeconds = elapsedSeconds
                    )
                    liveAcceleration = estimateLongitudinalAcceleration(liveSpeed, measuredSpeed, elapsedSeconds)
                    liveSpeed = measuredSpeed
                    estimatedHorsepower = measuredSpeed?.let { estimatePeugeot405Horsepower(it, liveAcceleration) }
                    previousSpeedLocation.value = fix
                    gpsStatus = if (liveSpeed != null) "GPS LIVE" else "CALCULATING GPS SPEED"
                } else {
                    liveSpeed = null
                    previousSpeedLocation.value = null
                    gpsStatus = "WAITING FOR ACCURATE GPS"
                }
            }
        }
    }
    DisposableEffect(locationPermission, gpsRetryToken) {
        liveSpeed = null
        liveAcceleration = null
        estimatedHorsepower = null
        previousSpeedLocation.value = null
        if (locationPermission) {
            if (!LocationManagerCompat.isLocationEnabled(gpsLocationManager)) {
                gpsStatus = "TURN ON PHONE LOCATION"
            } else {
                gpsStatus = "SEARCHING FOR GPS SIGNAL"
                var nativeGpsStarted = false
                try {
                    if (gpsLocationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                        gpsLocationManager.requestLocationUpdates(
                            LocationManager.GPS_PROVIDER, 1000L, 0f, nativeGpsListener, Looper.getMainLooper()
                        )
                        nativeGpsStarted = true
                    }
                } catch (_: SecurityException) {
                    gpsStatus = "LOCATION PERMISSION REQUIRED"
                } catch (error: Exception) {
                    gpsStatus = "NATIVE GPS ERROR: ${error.javaClass.simpleName}"
                }
                val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L)
                    .setMinUpdateIntervalMillis(750L)
                    .setMinUpdateDistanceMeters(0f)
                    .build()
                try {
                    fusedClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
                        .addOnFailureListener { error ->
                            if (!nativeGpsStarted) {
                                gpsStatus = "LOCATION REQUEST FAILED: ${error.javaClass.simpleName}"
                            }
                        }
                } catch (_: SecurityException) {
                    if (!nativeGpsStarted) gpsStatus = "LOCATION PERMISSION REQUIRED"
                }
                if (!nativeGpsStarted && !gpsLocationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    gpsStatus = "GPS PROVIDER DISABLED"
                }
            }
        }
        onDispose {
            fusedClient.removeLocationUpdates(locationCallback)
            try { gpsLocationManager.removeUpdates(nativeGpsListener) } catch (_: SecurityException) { }
        }
    }

    val distance = parseLocalizedNumber(distanceText)?.takeIf { it > 0.0 }
    val averageSpeed = parseLocalizedNumber(speedText)?.takeIf { it > 0.0 }
    val etaMinutes = estimateDurationMinutes(distance, averageSpeed)

    MaterialTheme(colorScheme = darkColorScheme(
        background = Night, surface = Panel, primary = Gold,
        onBackground = Silver, onSurface = Silver
    )) {
        Surface(Modifier.fillMaxSize(), color = Night) {
            if (isLandscape) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    SpeedGauge(
                        speedKmh = liveSpeed,
                        status = gpsStatus,
                        onEnableGps = {
                            if (locationPermission) gpsRetryToken++ else permissionLauncher.launch(
                                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                            )
                        },
                        showStatus = false,
                        showRetry = false,
                        showPowerMetrics = true,
                        estimatedHorsepower = estimatedHorsepower,
                        accelerationMps2 = liveAcceleration,
                        averageSpeedKmh = if (tripElapsedSeconds > 0L) {
                            (tripDistanceMeters / 1000f) / (tripElapsedSeconds / 3600f)
                        } else null,
                        gaugeHeight = 230.dp
                    )
                }
            } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = if (isLandscape) 14.dp else 20.dp, vertical = if (isLandscape) 10.dp else 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF10151B))
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(42.dp).background(Color(0xFF202832), RoundedCornerShape(13.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.DirectionsCar, null, tint = Gold, modifier = Modifier.size(25.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("S I L V E R", color = Silver, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                            Text("D R I V E  •  PEUGEOT 405", color = Gold, fontSize = 9.sp, letterSpacing = 1.4.sp)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val indicatorColor = gpsStatusColor(gpsStatus)
                                Box(Modifier.size(6.dp).background(indicatorColor, RoundedCornerShape(50)))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    gpsStatusLabel(gpsStatus),
                                    color = indicatorColor,
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.5.sp
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text("ON-BOARD SYSTEM", color = Muted, fontSize = 7.sp, letterSpacing = 0.7.sp)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("VEHICLE OVERVIEW", color = Silver, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
                    Spacer(Modifier.weight(1f))
                    Text("XU7 • BI-FUEL", color = Muted, fontSize = 8.sp, letterSpacing = 1.sp)
                }
                Spacer(Modifier.height(10.dp))
                val tripKm = tripDistanceMeters / 1000f
                val tripHours = tripElapsedSeconds / 3600f
                val tripAverage = if (tripHours > 0f) tripKm / tripHours else 0f
                val cockpit: @Composable ColumnScope.() -> Unit = {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("DRIVING COCKPIT", color = Muted, fontSize = 11.sp, letterSpacing = 2.sp)
                        Text("OFFLINE MODE", color = Gold, fontSize = 10.sp, letterSpacing = 1.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth().height(if (isLandscape) 250.dp else 230.dp), contentAlignment = Alignment.Center) {
                        SpeedGauge(
                            speedKmh = liveSpeed,
                            status = gpsStatus,
                            onEnableGps = {
                                if (locationPermission) gpsRetryToken++ else permissionLauncher.launch(
                                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                                )
                            },
                            gaugeHeight = if (isLandscape) 250.dp else 230.dp
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricCard("TRIP DISTANCE", String.format(java.util.Locale.US, "%.2f", tripKm), "km", Modifier.weight(1f))
                        MetricCard("TRIP TIME", formatClock(tripElapsedSeconds), "", Modifier.weight(1f))
                        MetricCard("AVG. SPEED", if (tripAverage > 0f) tripAverage.toInt().toString() else "0", "km/h", Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(12.dp))
                    TripControlCard(tripActive, locationPermission && gpsStatus == "GPS LIVE", tripNotice,
                        onStart = {
                            if (!locationPermission) {
                                tripNotice = "Grant location permission before starting a trip."
                                permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                            } else {
                                tripDistanceMeters = 0f; tripElapsedSeconds = 0L
                                tripStartWallTime = System.currentTimeMillis(); tripActive = true
                                tripNotice = "Background trip recording started."
                                prefs.edit().putBoolean("trip_active", true).putFloat("trip_distance_m", 0f)
                                    .putLong("trip_start_wall", tripStartWallTime).apply()
                            }
                        },
                        onStop = {
                            val summary = "Distance %.2f km • Time %s • Avg %d km/h".format(
                                java.util.Locale.US, tripKm, formatClock(tripElapsedSeconds), tripAverage.toInt())
                            lastTripSummary = summary
                            val history = try { JSONArray(savedTrips) } catch (_: Exception) { JSONArray() }
                            history.put(JSONObject().put("endedAt", System.currentTimeMillis()).put("distanceKm", tripKm.toDouble())
                                .put("durationSeconds", tripElapsedSeconds).put("averageKmh", tripAverage.toDouble()))
                            savedTrips = trimTripHistory(history, 50).toString()
                            prefs.edit().putString("trip_history_json", savedTrips).putString("last_trip_summary", summary)
                                .putBoolean("trip_active", false).remove("trip_start_wall").apply()
                            context.startService(Intent(context, TripTrackingService::class.java).setAction(TripTrackingService.ACTION_STOP))
                            tripActive = false; tripNotice = "Trip saved on this device."
                        })
                    Text("LAST TRIP", color = Gold, fontSize = 9.sp, letterSpacing = 1.5.sp)
                    Text(lastTripSummary, color = Muted, fontSize = 10.sp)
                }
                val details: @Composable ColumnScope.() -> Unit = {
                    RouteEtaCard(distanceText, speedText, etaMinutes,
                        onDistanceChange = { distanceText = it; prefs.edit().putString("route_distance", it).apply() },
                        onSpeedChange = { speedText = it; prefs.edit().putString("route_speed", it).apply() })
                    Spacer(Modifier.height(12.dp))
                    CompassCard(headingDegrees)
                    Spacer(Modifier.height(12.dp))
                    FuelCostCard(fuelPriceText, fuelConsumptionText,
                        onPriceChange = { fuelPriceText = it; prefs.edit().putString("fuel_price_litre", it).apply() },
                        onConsumptionChange = { fuelConsumptionText = it; prefs.edit().putString("fuel_consumption", it).apply() },
                        distanceKm = tripKm.toDouble())
                    Spacer(Modifier.height(12.dp))
                    ObdDiagnosticsCard()
                    Spacer(Modifier.height(12.dp))
                    TripHistoryCard(savedTrips)
                    Spacer(Modifier.height(12.dp))
                    Text("GPS: $gpsStatus", color = Muted, fontSize = 9.sp, letterSpacing = 1.2.sp)
                    Text("PREMIUM AUTOMOTIVE • v0.6.1", color = Muted, fontSize = 9.sp, letterSpacing = 1.2.sp)
                }
                if (isLandscape) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1.15f), content = cockpit)
                        Column(Modifier.weight(0.85f), content = details)
                    }
                } else {
                    Column(Modifier.fillMaxWidth(), content = cockpit)
                    Spacer(Modifier.height(14.dp))
                    Column(Modifier.fillMaxWidth(), content = details)
                }
            }
            }
        }
    }
}

@Composable
private fun SpeedGauge(
    speedKmh: Float?,
    status: String,
    onEnableGps: () -> Unit,
    showStatus: Boolean = true,
    showRetry: Boolean = true,
    showPowerMetrics: Boolean = false,
    estimatedHorsepower: Float? = null,
    accelerationMps2: Float? = null,
    averageSpeedKmh: Float? = null,
    gaugeHeight: androidx.compose.ui.unit.Dp = 190.dp
) {
    val shownSpeed = speedKmh?.coerceIn(0f, 220f) ?: 0f
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(gaugeHeight), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height * 0.78f
                val radius = minOf(size.width * 0.43f, size.height * 0.76f)
                val arcSize = androidx.compose.ui.geometry.Size(radius * 2f, radius * 2f)
                val topLeft = androidx.compose.ui.geometry.Offset(cx - radius, cy - radius)
                drawArc(Color(0xFF303840), 135f, 270f, false, topLeft, arcSize, style = Stroke(11.dp.toPx(), cap = StrokeCap.Round))
                for (i in 0..44) {
                    val angle = Math.toRadians(135.0 + i * (270.0 / 44.0))
                    val major = i % 4 == 0
                    val outer = radius - 4.dp.toPx()
                    val inner = outer - if (major) 16.dp.toPx() else 7.dp.toPx()
                    val p1 = androidx.compose.ui.geometry.Offset(cx + kotlin.math.cos(angle).toFloat() * inner, cy + kotlin.math.sin(angle).toFloat() * inner)
                    val p2 = androidx.compose.ui.geometry.Offset(cx + kotlin.math.cos(angle).toFloat() * outer, cy + kotlin.math.sin(angle).toFloat() * outer)
                    drawLine(if (major) Gold else Muted, p1, p2, strokeWidth = if (major) 2.4.dp.toPx() else 1.dp.toPx())
                }
                val needleAngle = Math.toRadians(135.0 + (shownSpeed / 220f) * 270.0)
                val needleEnd = androidx.compose.ui.geometry.Offset(cx + kotlin.math.cos(needleAngle).toFloat() * (radius - 27.dp.toPx()),
                    cy + kotlin.math.sin(needleAngle).toFloat() * (radius - 27.dp.toPx()))
                drawLine(Color(0xFFE34B43), androidx.compose.ui.geometry.Offset(cx, cy), needleEnd, strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(Gold, radius = 7.dp.toPx(), center = androidx.compose.ui.geometry.Offset(cx, cy))
            }
            Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(speedKmh?.let { it.toInt().toString() } ?: "— —", color = Silver, fontSize = 38.sp, fontWeight = FontWeight.Light)
                Text("km/h", color = Gold, fontSize = 10.sp, letterSpacing = 1.5.sp)
            }
        }
        if (showPowerMetrics) {
            Spacer(Modifier.height(9.dp))
            Row(
                Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(vertical = 10.dp, horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Text("ACCELERATION", color = Muted, fontSize = 8.sp, letterSpacing = 0.5.sp, maxLines = 1)
                    Text(accelerationMps2?.let { "%+.2f".format(java.util.Locale.US, it) } ?: "—",
                        color = Silver, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("m/s²", color = Muted, fontSize = 8.sp)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Text("EST. POWER", color = Muted, fontSize = 8.sp, letterSpacing = 0.5.sp, maxLines = 1)
                    Text(estimatedHorsepower?.let { "%.0f".format(java.util.Locale.US, it) } ?: "—",
                        color = Gold, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("HP", color = Muted, fontSize = 8.sp)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Text("AVG. SPEED", color = Muted, fontSize = 8.sp, letterSpacing = 0.5.sp, maxLines = 1)
                    Text(averageSpeedKmh?.takeIf { it.isFinite() && it > 0f }?.let { "%.1f".format(java.util.Locale.US, it) } ?: "—",
                        color = Silver, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("km/h", color = Muted, fontSize = 8.sp)
                }
            }
            Text("GPS TELEMETRY • POWER IS AN ESTIMATE, NOT AN ECU READING",
                color = Muted, fontSize = 7.sp, letterSpacing = 0.35.sp, maxLines = 1)
        }
        if (showStatus) {
            Text(status, color = Gold, fontSize = 9.sp, letterSpacing = 1.2.sp, maxLines = 1)
        }
        if (showRetry && speedKmh == null) TextButton(onClick = onEnableGps, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
            Text(if (status == "LOCATION PERMISSION REQUIRED" || status == "LOCATION PERMISSION DENIED") "ENABLE GPS" else "RETRY GPS", color = Gold, fontSize = 9.sp)
        }
    }
}

@Composable
private fun ObdDiagnosticsCard() {
    val context = LocalContext.current
    val bluetoothManager = remember {
        context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    }
    val adapter: BluetoothAdapter? = remember { bluetoothManager.adapter }
    val client = remember(adapter) { adapter?.let { Obd2BluetoothClient(it) } }
    val scope = rememberCoroutineScope()

    var pairedDevices by remember { mutableStateOf<List<BluetoothDevice>>(emptyList()) }
    var selectedAddress by remember { mutableStateOf<String?>(null) }
    var connected by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("OBD NOT CONNECTED") }
    var liveData by remember { mutableStateOf(Obd2BluetoothClient.LiveData()) }
    var troubleCodes by remember { mutableStateOf<List<String>>(emptyList()) }
    var pendingTroubleCodes by remember { mutableStateOf<List<String>>(emptyList()) }
    var permanentTroubleCodes by remember { mutableStateOf<List<String>>(emptyList()) }
    var freezeFrame by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var adapterInfo by remember { mutableStateOf("") }
    val ecuPrefs = remember { context.getSharedPreferences("silver_drive_ecu", Context.MODE_PRIVATE) }
    var selectedEcuId by remember { mutableStateOf(ecuPrefs.getString("selected_ecu_profile", "GENERIC_OBD_II") ?: "GENERIC_OBD_II") }
    var showEcuPicker by remember { mutableStateOf(false) }
    var ecuArchitecture by remember {
        mutableStateOf(ecuPrefs.getString("ecu_architecture", "UNKNOWN") ?: "UNKNOWN")
    }
    var ecuLabelText by remember {
        mutableStateOf(ecuPrefs.getString("ecu_label_text", "") ?: "")
    }
    var ecuModuleTarget by remember {
        mutableStateOf(
            EcuModuleTarget.fromStoredValue(ecuPrefs.getString("ecu_module_target", null))
        )
    }
    val selectedEcuProfile = remember(selectedEcuId) {
        PeugeotEcuProfileCatalog.profiles.firstOrNull { it.id == selectedEcuId }
            ?: PeugeotEcuProfileCatalog.genericObdOnlyProfile()
    }

    fun bluetoothPermissionsGranted(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
             ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED)

    fun loadPairedDevices() {
        if (adapter == null) {
            status = "BLUETOOTH NOT AVAILABLE"
            return
        }
        if (!bluetoothPermissionsGranted()) {
            status = "BLUETOOTH PERMISSION REQUIRED"
            return
        }
        if (!adapter.isEnabled) {
            status = "TURN ON BLUETOOTH"
            pairedDevices = emptyList()
            return
        }
        try {
            pairedDevices = adapter.bondedDevices?.toList()?.sortedBy { it.name ?: it.address } ?: emptyList()
            status = if (pairedDevices.isEmpty()) "PAIR YOUR ELM327 IN ANDROID SETTINGS" else "SELECT A PAIRED OBD ADAPTER"
        } catch (_: SecurityException) {
            status = "BLUETOOTH PERMISSION REQUIRED"
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.all { it }) loadPairedDevices() else status = "BLUETOOTH PERMISSION DENIED"
    }

    LaunchedEffect(connected) {
        while (connected) {
            try {
                liveData = client?.readLiveData() ?: Obd2BluetoothClient.LiveData()
                status = "OBD LINK ACTIVE • LIVE DATA"
            } catch (error: Exception) {
                status = "OBD READ ERROR: ${error.message ?: "CONNECTION LOST"}"
                connected = false
                client?.disconnect()
            }
            if (connected) delay(1000L)
        }
    }

    DisposableEffect(client) {
        onDispose { client?.disconnect() }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Bluetooth, null, tint = Gold, modifier = Modifier.size(21.dp))
                Spacer(Modifier.width(8.dp))
                Text("OBD-II / ECU DIAGNOSTICS", color = Silver, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text(if (connected) "LINK ACTIVE" else "OFFLINE",
                    color = if (connected) Color(0xFF63C98B) else Muted, fontSize = 8.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(8.dp))
            Text(status, color = Gold, fontSize = 9.sp)
            if (adapterInfo.isNotBlank()) Text(adapterInfo, color = Muted, fontSize = 8.sp)
            Spacer(Modifier.height(8.dp))
            Text("SELECTED ECU PROFILE", color = Muted, fontSize = 8.sp, fontWeight = FontWeight.Bold)
            OutlinedButton(
                onClick = { showEcuPicker = true },
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy
            ) {
                Icon(Icons.Default.Memory, null)
                Spacer(Modifier.width(8.dp))
                Text(selectedEcuProfile.displayName, color = Silver)
                Spacer(Modifier.weight(1f))
                Icon(Icons.Default.ExpandMore, null)
            }
            Text(
                if (selectedEcuProfile.readiness == EcuProfileReadiness.GENERIC_OBD_ONLY)
                    "Generic standard OBD-II only. ECU family not confirmed."
                else
                    "Identification candidate only • vendor-specific commands remain disabled.",
                color = Muted,
                fontSize = 8.sp
            )
            Text(
                "The selected profile is a label reference. Connection and scans still use standard OBD-II; the adapter has not verified this ECU family.",
                color = Gold,
                fontSize = 8.sp
            )
            Text("BI-FUEL ECU LAYOUT", color = Muted, fontSize = 8.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(
                    "UNKNOWN" to "UNKNOWN",
                    "SINGLE" to "INTEGRATED",
                    "DUAL" to "TWO ECUs"
                ).forEach { (value, label) ->
                    val selected = ecuArchitecture == value
                    TextButton(
                        onClick = {
                            ecuArchitecture = value
                            ecuPrefs.edit().putString("ecu_architecture", value).apply()
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = if (selected) Gold else Muted
                        )
                    ) {
                        Text(if (selected) "• $label" else label, fontSize = 8.sp)
                    }
                }
            }
            Text("DIAGNOSTIC MODULE TARGET", color = Muted, fontSize = 8.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(
                    EcuModuleTarget.UNKNOWN to "UNSPECIFIED",
                    EcuModuleTarget.PETROL to "PETROL ECU",
                    EcuModuleTarget.GAS to "GAS ECU"
                ).forEach { (value, label) ->
                    val selected = ecuModuleTarget == value
                    TextButton(
                        onClick = {
                            ecuModuleTarget = value
                            ecuPrefs.edit().putString("ecu_module_target", value.name).apply()
                        },
                        modifier = Modifier.weight(1f),
                        enabled = !busy,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = if (selected) Gold else Muted
                        )
                    ) {
                        Text(if (selected) "• $label" else label, fontSize = 8.sp)
                    }
                }
            }
            Text(
                when (ecuModuleTarget) {
                    EcuModuleTarget.PETROL -> "Selected target: petrol ECU. This is a user label; the current OBD link is not routed to a separate module."
                    EcuModuleTarget.GAS -> "Selected target: gas ECU. This is a user label; separate access depends on vehicle wiring and adapter support."
                    EcuModuleTarget.UNKNOWN -> "Module not selected. No petrol/gas ECU routing is assumed."
                },
                color = Muted,
                fontSize = 8.sp
            )
            Text(
                when (ecuArchitecture) {
                    "SINGLE" -> "User-configured: integrated bi-fuel ECU. This does not prove the physical layout."
                    "DUAL" -> "User-configured: separate ECUs. Each module may require its own supported connection and scan."
                    else -> "Layout not confirmed. Keep UNKNOWN until checked from the vehicle wiring/ECU labels."
                },
                color = Muted,
                fontSize = 8.sp
            )
            OutlinedTextField(
                value = ecuLabelText,
                onValueChange = {
                    ecuLabelText = it
                    ecuPrefs.edit().putString("ecu_label_text", it).apply()
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("ECU LABEL TEXT (OPTIONAL)") },
                placeholder = { Text("e.g. SIM2K-48VR") },
                singleLine = true,
                enabled = !busy,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Silver,
                    unfocusedTextColor = Silver,
                    focusedBorderColor = Gold,
                    unfocusedBorderColor = Muted
                )
            )
            val labelMatch = remember(ecuLabelText) {
                PeugeotEcuProfileCatalog.identifyFromReportedName(ecuLabelText)
            }
            val labelMatchesSelection = labelMatch?.id == selectedEcuId
            Text(
                when {
                    ecuLabelText.isBlank() -> "Optional: enter the model text exactly as printed on the ECU label."
                    labelMatchesSelection -> "TEXT MATCH: ${labelMatch?.displayName}. User-entered text only; inspect the physical label to confirm."
                    labelMatch != null -> "LABEL TEXT MATCHES ${labelMatch.displayName}, NOT THE SELECTED PROFILE."
                    else -> "No known ECU family matched this text. Keep generic OBD-II unless the label is confirmed."
                },
                color = if (labelMatchesSelection) Gold else Muted,
                fontSize = 8.sp
            )
            if (labelMatch != null && !labelMatchesSelection) {
                OutlinedButton(
                    onClick = {
                        selectedEcuId = labelMatch.id
                        ecuPrefs.edit().putString("selected_ecu_profile", selectedEcuId).apply()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy
                ) {
                    Text("USE LABEL MATCH: ${labelMatch.displayName}", color = Gold, fontSize = 9.sp)
                }
            }
            if (showEcuPicker) {
                AlertDialog(
                    onDismissRequest = { showEcuPicker = false },
                    title = { Text("CHOOSE PEUGEOT ECU") },
                    text = {
                        Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                            Text("Choose the ECU model printed on its label. If unsure, keep Generic OBD-II.", color = Muted, fontSize = 11.sp)
                            Spacer(Modifier.height(8.dp))
                            TextButton(
                                onClick = {
                                    selectedEcuId = "GENERIC_OBD_II"
                                    ecuPrefs.edit().putString("selected_ecu_profile", selectedEcuId).apply()
                                    showEcuPicker = false
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text("Generic OBD-II • Auto / unknown", color = Silver, fontWeight = FontWeight.Bold)
                                    Text("Safe fallback; standard OBD-II services only.", color = Muted, fontSize = 9.sp)
                                }
                            }
                            PeugeotEcuProfileCatalog.profiles.forEach { profile ->
                                TextButton(
                                    onClick = {
                                        selectedEcuId = profile.id
                                        ecuPrefs.edit().putString("selected_ecu_profile", selectedEcuId).apply()
                                        showEcuPicker = false
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(Modifier.fillMaxWidth()) {
                                        Text(profile.displayName, color = Silver, fontWeight = FontWeight.Bold)
                                        Text(profile.vehicleNotes, color = Muted, fontSize = 9.sp)
                                        Text("IDENTIFICATION CANDIDATE • special diagnostics not enabled", color = Gold, fontSize = 8.sp)
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showEcuPicker = false }) { Text("CLOSE") }
                    }
                )
            }
            Spacer(Modifier.height(10.dp))

            if (!connected) {
                OutlinedButton(
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !bluetoothPermissionsGranted()) {
                            permissionLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN))
                        } else loadPairedDevices()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy
                ) {
                    Icon(Icons.Default.Refresh, null)
                    Spacer(Modifier.width(8.dp))
                    Text("LOAD PAIRED BLUETOOTH DEVICES")
                }

                pairedDevices.forEach { device ->
                    val address = try { device.address } catch (_: SecurityException) { "" }
                    val label = try { device.name?.takeIf { it.isNotBlank() } ?: "Bluetooth device" }
                        catch (_: SecurityException) { "Bluetooth device" }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(label, color = Silver, fontSize = 11.sp)
                            Text(address, color = Muted, fontSize = 9.sp)
                        }
                        TextButton(
                            enabled = !busy && address.isNotBlank(),
                            onClick = {
                                selectedAddress = address
                                scope.launch {
                                    busy = true
                                    status = "CONNECTING TO OBD ADAPTER…"
                                    try {
                                        val identity = client?.connect(address) ?: error("BLUETOOTH NOT AVAILABLE")
                                        adapterInfo = identity
                                        troubleCodes = emptyList()
                                        pendingTroubleCodes = emptyList()
                                        permanentTroubleCodes = emptyList()
                                        freezeFrame = emptyMap()
                                        status = "ADAPTER READY • STANDARD ECU PIDS: ${client?.supportedPidCount ?: 0}"
                                        connected = true
                                    } catch (error: Exception) {
                                        client?.disconnect()
                                        status = "CONNECTION FAILED: ${error.message ?: "UNKNOWN ERROR"}"
                                    } finally { busy = false }
                                }
                            }
                        ) { Text(if (busy && selectedAddress == address) "CONNECTING" else "CONNECT", color = Gold) }
                    }
                }
            } else {
                Button(
                    onClick = {
                        client?.disconnect()
                        connected = false
                        liveData = Obd2BluetoothClient.LiveData()
                        troubleCodes = emptyList()
                        pendingTroubleCodes = emptyList()
                        permanentTroubleCodes = emptyList()
                        freezeFrame = emptyMap()
                        adapterInfo = ""
                        status = "OBD DISCONNECTED"
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF713B35))
                ) {
                    Icon(Icons.Default.LinkOff, null)
                    Spacer(Modifier.width(8.dp))
                    Text("DISCONNECT")
                }
            }

            Spacer(Modifier.height(12.dp))
            if (connected) {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            busy = true
                            status = "SCANNING ECU FAULT MEMORY…"
                            try {
                                troubleCodes = client?.readTroubleCodes() ?: emptyList()
                                pendingTroubleCodes = client?.readPendingTroubleCodes() ?: emptyList()
                                permanentTroubleCodes = client?.readPermanentTroubleCodes() ?: emptyList()
                                freezeFrame = client?.readFreezeFrame() ?: emptyMap()
                                status = "ECU DIAGNOSTIC SCAN FINISHED • READ-ONLY"
                            } catch (error: Exception) {
                                status = "DIAGNOSTIC SCAN ERROR: ${error.message ?: "UNKNOWN ERROR"}"
                            } finally { busy = false }
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("SCAN ECU FAULTS + FREEZE FRAME") }
                Text("STORED (03): ${troubleCodes.ifEmpty { listOf("None reported / unsupported") }.joinToString(" • ") { ObdDtcDescriptionCatalog.display(it) }}",
                    color = Gold, fontSize = 10.sp)
                Text("PENDING (07): ${pendingTroubleCodes.ifEmpty { listOf("None reported / unsupported") }.joinToString(" • ") { ObdDtcDescriptionCatalog.display(it) }}",
                    color = Silver, fontSize = 10.sp)
                Text("PERMANENT (0A): ${permanentTroubleCodes.ifEmpty { listOf("None reported / unsupported") }.joinToString(" • ") { ObdDtcDescriptionCatalog.display(it) }}",
                    color = Silver, fontSize = 10.sp)
                if (freezeFrame.isNotEmpty()) {
                    Text("FREEZE FRAME (MODE 02)", color = Gold, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    freezeFrame.forEach { (label, value) ->
                        Text("$label: $value", color = Silver, fontSize = 10.sp)
                    }
                } else {
                    Text("Freeze-frame data unavailable or not supported by ECU.", color = Muted, fontSize = 9.sp)
                }
                Text("An empty result can mean no codes were reported or that this ECU/adapter does not support the mode.",
                    color = Muted, fontSize = 8.sp)
                Spacer(Modifier.height(8.dp))
            }
            Text("ECU DATA • UNSUPPORTED PIDS ARE LEFT BLANK", color = Muted, fontSize = 8.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ObdValueTile("ENGINE RPM", liveData.rpm?.toString() ?: "—", "rpm", Modifier.weight(1f))
                ObdValueTile("COOLANT", liveData.coolantCelsius?.let { "$it°C" } ?: "—", "", Modifier.weight(1f))
            }
            Spacer(Modifier.height(7.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ObdValueTile("ECU SPEED", liveData.vehicleSpeedKmh?.let { "$it" } ?: "—", "km/h", Modifier.weight(1f))
                ObdValueTile("ENGINE LOAD", liveData.engineLoadPercent?.let { "%.0f%%".format(java.util.Locale.US, it) } ?: "—", "", Modifier.weight(1f))
            }
            Spacer(Modifier.height(7.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ObdValueTile("INTAKE AIR", liveData.intakeAirTemperatureCelsius?.let { "$it°C" } ?: "—", "", Modifier.weight(1f))
                ObdValueTile("GPS SPEED", "GPS ONLY", "not ECU", Modifier.weight(1f))
            }
            Spacer(Modifier.height(7.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ObdValueTile("MANIFOLD PRESSURE", liveData.intakeManifoldPressureKpa?.let { "$it" } ?: "—", "kPa", Modifier.weight(1f))
                ObdValueTile("AIR FLOW", liveData.massAirFlowGramsPerSecond?.let { "%.2f".format(java.util.Locale.US, it) } ?: "—", "g/s", Modifier.weight(1f))
            }
            Spacer(Modifier.height(7.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ObdValueTile("ECU VOLTAGE", liveData.controlModuleVoltage?.let { "%.2f".format(java.util.Locale.US, it) } ?: "—", "V", Modifier.weight(1f))
                ObdValueTile("TIMING ADVANCE", liveData.timingAdvanceDegrees?.let { "%.1f".format(java.util.Locale.US, it) } ?: "—", "deg", Modifier.weight(1f))
            }
            Spacer(Modifier.height(7.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ObdValueTile("ENGINE RUNTIME", liveData.engineRuntimeSeconds?.let { formatClock(it.toLong()) } ?: "—", "", Modifier.weight(1f))
                ObdValueTile("SUPPORTED PIDS", client?.supportedPidCount?.toString() ?: "—", "PIDs", Modifier.weight(1f))
            }
            Spacer(Modifier.height(7.dp))
            Text("ELM327 Bluetooth Classic only. ECU support varies; CNG-specific values are not read by this generic PID screen.",
                color = Muted, fontSize = 8.sp)
        }
    }
}

@Composable
private fun ObdValueTile(title: String, value: String, unit: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF101820))
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 10.dp)) {
            Text(title, color = Muted, fontSize = 8.sp, letterSpacing = 0.7.sp, maxLines = 1)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    value,
                    color = if (value == "—") Muted else Silver,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                if (unit.isNotBlank()) {
                    Spacer(Modifier.width(4.dp))
                    Text(unit, color = Gold, fontSize = 8.sp)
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


@Composable
private fun CompassCard(headingDegrees: Float?) {
    val direction = headingDegrees?.let(::compassDirection)
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Explore, null, tint = Gold, modifier = Modifier.size(30.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("LIVE COMPASS", color = Muted, fontSize = 9.sp, letterSpacing = 1.4.sp)
                Text(if (direction == null) "SENSOR UNAVAILABLE" else direction,
                    color = Silver, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            }
            Text(headingDegrees?.let { "${it.toInt()}°" } ?: "—°", color = Gold, fontSize = 20.sp)
        }
    }
}

@Composable
private fun FuelCostCard(
    priceText: String, consumptionText: String,
    onPriceChange: (String) -> Unit, onConsumptionChange: (String) -> Unit,
    distanceKm: Double
) {
    val price = parseLocalizedNumber(priceText)?.takeIf { it >= 0.0 }
    val consumption = parseLocalizedNumber(consumptionText)?.takeIf { it > 0.0 }
    val litres = if (consumption != null) distanceKm * consumption / 100.0 else null
    val cost = if (price != null && consumption != null) estimateFuelCost(distanceKm, consumption, price) else null
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)) {
        Column(Modifier.padding(14.dp)) {
            Text("FUEL COST ESTIMATE", color = Gold, fontSize = 10.sp, letterSpacing = 1.4.sp)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = priceText, onValueChange = onPriceChange,
                    modifier = Modifier.weight(1f), label = { Text("Price / litre") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(value = consumptionText, onValueChange = onConsumptionChange,
                    modifier = Modifier.weight(1f), label = { Text("L / 100 km") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
            Spacer(Modifier.height(8.dp))
            Text(cost?.let { "Estimated fuel: %.2f L  •  Cost: %.2f".format(java.util.Locale.US, litres, it) }
                ?: "Enter a valid fuel price and consumption.", color = Silver, fontSize = 12.sp)
            Text("Based on the current trip distance; estimate only.", color = Muted, fontSize = 9.sp)
        }
    }
}

@Composable
private fun TripHistoryCard(historyJson: String) {
    val entries = remember(historyJson) {
        try {
            val array = JSONArray(historyJson)
            (0 until array.length()).map { array.getJSONObject(it) }.reversed().take(5)
        } catch (_: Exception) { emptyList<JSONObject>() }
    }
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)) {
        Column(Modifier.padding(14.dp)) {
            Text("RECENT TRIPS", color = Gold, fontSize = 10.sp, letterSpacing = 1.4.sp)
            Spacer(Modifier.height(8.dp))
            if (entries.isEmpty()) {
                Text("No saved trips yet.", color = Muted, fontSize = 11.sp)
            } else entries.forEachIndexed { index, item ->
                val km = item.optDouble("distanceKm", 0.0)
                val seconds = item.optLong("durationSeconds", 0L)
                val avg = item.optDouble("averageKmh", 0.0)
                Text("#${index + 1}  %.2f km  •  %s  •  %.0f km/h".format(
                    java.util.Locale.US, km, formatClock(seconds), avg),
                    color = Silver, fontSize = 11.sp)
                if (index != entries.lastIndex) Spacer(Modifier.height(6.dp))
            }
        }
    }
}


/**
 * Estimates longitudinal acceleration from consecutive GPS speed samples.
 * Rejects stale/implausible intervals and suppresses single-sample spikes.
 */
private fun estimateLongitudinalAcceleration(
    previousSpeedKmh: Float?,
    currentSpeedKmh: Float?,
    elapsedSeconds: Float?
): Float? {
    if (previousSpeedKmh == null || currentSpeedKmh == null ||
        elapsedSeconds == null || elapsedSeconds !in 0.4f..4.0f) return null
    val raw = ((currentSpeedKmh - previousSpeedKmh) / 3.6f / elapsedSeconds)
    if (!raw.isFinite() || kotlin.math.abs(raw) > 4.5f) return null
    return raw.coerceIn(-3.5f, 3.5f)
}

/**
 * Approximate crank horsepower for a standard Peugeot 405 XU7.
 * Uses vehicle mass and road-load estimates; this is not an ECU/dyno reading.
 */
private fun estimatePeugeot405Horsepower(speedKmh: Float, accelerationMps2: Float?): Float? {
    val acceleration = accelerationMps2 ?: return null
    if (!speedKmh.isFinite() || speedKmh < 8f) return null
    val speedMps = speedKmh / 3.6f
    val massKg = 1200.0
    val gravity = 9.81
    val rollingResistance = 0.012 * massKg * gravity
    val airDensity = 1.225
    val dragArea = 0.68
    val aerodynamicResistance = 0.5 * airDensity * dragArea * speedMps * speedMps
    val tractiveForce = (massKg * acceleration + rollingResistance + aerodynamicResistance).coerceAtLeast(0.0)
    val estimatedEngineWatts = (tractiveForce * speedMps) / 0.85
    val horsepower = estimatedEngineWatts / 745.7
    return horsepower.toFloat().coerceIn(0f, 100f)
}
