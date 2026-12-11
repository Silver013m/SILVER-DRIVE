package com.silver.drive

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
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
    var speed by remember { mutableIntStateOf(0) }
    var tripStarted by remember { mutableStateOf(false) }
    MaterialTheme(colorScheme = darkColorScheme(
        background = Night, surface = Panel, primary = Gold,
        onBackground = Silver, onSurface = Silver
    )) {
        Surface(Modifier.fillMaxSize(), color = Night) {
            Column(
                Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 18.dp),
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
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    SpeedGauge(speed = speed)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard("TRIP DISTANCE", "0.0", "km", Modifier.weight(1f))
                    MetricCard("TRIP TIME", "00:00", "hrs", Modifier.weight(1f))
                    MetricCard("AVG. SPEED", "0", "km/h", Modifier.weight(1f))
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickTile("Compass", Icons.Default.Explore, Modifier.weight(1f))
                    QuickTile("Fuel Cost", Icons.Default.LocalGasStation, Modifier.weight(1f))
                    QuickTile("Trip Log", Icons.Default.Route, Modifier.weight(1f))
                }
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = { tripStarted = !tripStarted },
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = if (tripStarted) Color(0xFF6D3434) else Gold),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(if (tripStarted) Icons.Default.Stop else Icons.Default.PlayArrow, null,
                        tint = Color.Black)
                    Spacer(Modifier.width(8.dp))
                    Text(if (tripStarted) "END TRIP" else "START TRIP",
                        color = Color.Black, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                }
                Spacer(Modifier.height(6.dp))
                Text("PREMIUM AUTOMOTIVE • v0.1.0", color = Muted, fontSize = 9.sp, letterSpacing = 1.2.sp)
            }
        }
    }
}

@Composable
private fun SpeedGauge(speed: Int) {
    Box(Modifier.fillMaxWidth().aspectRatio(1.18f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 15.dp.toPx()
            val diameter = size.minDimension * .82f
            val topLeft = Offset((size.width-diameter)/2, (size.height-diameter)/2)
            drawArc(Color(0xFF303840), 135f, 270f, false, topLeft, androidx.compose.ui.geometry.Size(diameter, diameter),
                style = Stroke(stroke, cap = StrokeCap.Round))
            drawArc(Brush.sweepGradient(listOf(Gold, Silver, Gold)), 135f, 0f, false, topLeft,
                androidx.compose.ui.geometry.Size(diameter, diameter), style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("CURRENT SPEED", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(speed.toString(), color = Silver, fontSize = 76.sp, fontWeight = FontWeight.Light)
                Text(" km/h", color = Gold, fontSize = 13.sp, modifier = Modifier.padding(bottom = 14.dp))
            }
            Text("READY TO DRIVE", color = Gold, fontSize = 10.sp, letterSpacing = 2.sp)
        }
    }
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
