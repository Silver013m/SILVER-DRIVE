package com.silver.drive

import android.Manifest
import android.content.ContentUris
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import java.util.Locale

private val DriveBlack = Color(0xFF080A0D)
private val DrivePanel = Color(0xFF11161C)
private val DriveRed = Color(0xFFE21D2B)
private val DriveSilver = Color(0xFFD9DEE5)
private val DriveMuted = Color(0xFF8B929B)

private data class DriveTrack(val id: Long, val title: String, val artist: String, val duration: Long, val uri: Uri)

@Composable
fun MusicDashboardScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED)
    }
    var tracks by remember { mutableStateOf<List<DriveTrack>>(emptyList()) }
    var selected by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var currentPosition by remember { mutableIntStateOf(0) }
    var duration by remember { mutableIntStateOf(0) }
    var volume by remember { mutableFloatStateOf(0.7f) }
    var shuffle by remember { mutableStateOf(false) }
    var repeat by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("برای نمایش آهنگ‌های گوشی، دسترسی موسیقی را فعال کنید.") }
    val player = remember { MediaPlayer() }

    fun loadTracks() {
        val result = mutableListOf<DriveTrack>()
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DURATION
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        try {
            context.contentResolver.query(collection, projection, selection, null, "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC")?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(collection, id)
                    result += DriveTrack(id, cursor.getString(titleCol) ?: "Unknown track",
                        cursor.getString(artistCol)?.takeUnless { it == "<unknown>" } ?: "Unknown artist",
                        cursor.getLong(durationCol), uri)
                }
            }
            tracks = result
            message = if (result.isEmpty()) "هیچ فایل موسیقی در حافظه گوشی پیدا نشد." else "کتابخانه موسیقی گوشی"
        } catch (_: SecurityException) {
            message = "دسترسی به فایل‌های موسیقی داده نشده است."
        } catch (_: Exception) {
            message = "خواندن کتابخانه موسیقی ناموفق بود."
        }
    }

    fun playTrack(index: Int) {
        if (tracks.isEmpty()) return
        selected = index.coerceIn(0, tracks.lastIndex)
        loading = true
        playing = false
        currentPosition = 0
        try {
            player.reset()
            player.setDataSource(context, tracks[selected].uri)
            player.setOnPreparedListener {
                loading = false
                duration = it.duration.coerceAtLeast(0)
                it.setVolume(volume, volume)
                it.start()
                playing = true
            }
            player.setOnErrorListener { _, _, _ ->
                loading = false
                playing = false
                message = "پخش این فایل با خطا روبه‌رو شد."
                true
            }
            player.setOnCompletionListener {
                if (repeat) playTrack(selected)
                else if (shuffle && tracks.size > 1) playTrack(tracks.indices.filter { it != selected }.random())
                else if (selected < tracks.lastIndex) playTrack(selected + 1)
                else { playing = false; currentPosition = duration }
            }
            player.prepareAsync()
        } catch (_: Exception) {
            loading = false
            playing = false
            message = "پخش این فایل ممکن نیست."
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
        if (granted) loadTracks() else message = "برای دسترسی به آهنگ‌های گوشی، مجوز موسیقی لازم است."
    }

    LaunchedEffect(hasPermission) {
        if (hasPermission) loadTracks() else permissionLauncher.launch(permission)
    }
    LaunchedEffect(playing, selected) {
        while (playing) {
            try { currentPosition = player.currentPosition.coerceAtLeast(0) } catch (_: Exception) { }
            delay(500)
        }
    }
    LaunchedEffect(volume) {
        try { player.setVolume(volume, volume) } catch (_: Exception) { }
    }
    DisposableEffect(Unit) {
        onDispose { try { player.stop() } catch (_: Exception) { }; player.release() }
    }

    val activeTrack = tracks.getOrNull(selected)
    MaterialTheme(colorScheme = darkColorScheme(
        background = DriveBlack, surface = DrivePanel, primary = DriveRed,
        onBackground = DriveSilver, onSurface = DriveSilver
    )) {
        Column(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color(0xFF171C23), DriveBlack, Color(0xFF090B0F)))
            ).padding(horizontal = 12.dp, vertical = 9.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().height(54.dp)
                    .background(DrivePanel, RoundedCornerShape(13.dp))
                    .padding(horizontal = 17.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("405", color = DriveSilver, fontSize = 22.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("SILVER DRIVE", color = DriveSilver, fontSize = 21.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                    Text("PEUGEOT 405 EDITION", color = DriveRed, fontSize = 9.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
                }
                Text("405", color = DriveSilver, fontSize = 25.sp, fontWeight = FontWeight.Light)
                Spacer(Modifier.width(22.dp))
                Text("LOCAL AUDIO", color = DriveMuted, fontSize = 10.sp, letterSpacing = 1.5.sp)
            }
            Spacer(Modifier.height(9.dp))
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(
                    Modifier.weight(0.88f).fillMaxHeight()
                        .background(Brush.verticalGradient(listOf(Color(0xFF171C22), Color(0xFF090C10))), RoundedCornerShape(17.dp))
                        .padding(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.FolderOpen, null, tint = DriveRed, modifier = Modifier.size(21.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("MUSIC LIBRARY", color = DriveSilver, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Spacer(Modifier.weight(1f))
                        Text("${tracks.size} TRACKS", color = DriveMuted, fontSize = 9.sp)
                    }
                    Spacer(Modifier.height(7.dp))
                    Text(message, color = DriveMuted, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(5.dp))
                    if (!hasPermission) {
                        Button(onClick = { permissionLauncher.launch(permission) }, colors = ButtonDefaults.buttonColors(containerColor = DriveRed)) {
                            Text("اجازه دسترسی به موسیقی")
                        }
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            itemsIndexed(tracks, key = { _, track -> track.id }) { index, track ->
                                val active = index == selected
                                Row(
                                    Modifier.fillMaxWidth().height(52.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(if (active) Color(0xFF321116) else Color(0xFF10151B))
                                        .clickable { playTrack(index) }
                                        .padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(if (active && playing) Icons.Default.VolumeUp else Icons.Default.MusicNote,
                                        null, tint = if (active) DriveRed else DriveMuted, modifier = Modifier.size(19.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(track.title, color = if (active) Color.White else DriveSilver,
                                            fontSize = 12.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(track.artist, color = DriveMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text(formatDriveTime(track.duration), color = DriveMuted, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }
                Column(
                    Modifier.weight(1.12f).fillMaxHeight()
                        .background(Brush.verticalGradient(listOf(Color(0xFF181D24), Color(0xFF090B0F))), RoundedCornerShape(17.dp))
                        .padding(horizontal = 17.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("NOW PLAYING", color = DriveMuted, fontSize = 10.sp, letterSpacing = 2.sp)
                        Spacer(Modifier.weight(1f))
                        Text("405 AUDIO SYSTEM", color = DriveRed, fontSize = 9.sp, letterSpacing = 1.sp)
                    }
                    Spacer(Modifier.height(9.dp))
                    Box(
                        Modifier.size(106.dp).clip(RoundedCornerShape(15.dp))
                            .background(Brush.linearGradient(listOf(Color(0xFF3A1119), Color(0xFF202833), Color(0xFF090B10)))),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("405", color = DriveSilver, fontSize = 42.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                    }
                    Spacer(Modifier.height(7.dp))
                    Text(activeTrack?.title ?: "SILVER DRIVE", color = DriveSilver, fontSize = 18.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(activeTrack?.artist ?: "PEUGEOT 405 EDITION", color = DriveMuted, fontSize = 11.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(7.dp))
                    Slider(
                        value = if (duration > 0) currentPosition.toFloat().coerceIn(0f, duration.toFloat()) else 0f,
                        onValueChange = { currentPosition = it.toInt() },
                        onValueChangeFinished = { try { player.seekTo(currentPosition) } catch (_: Exception) { } },
                        valueRange = 0f..(duration.coerceAtLeast(1).toFloat()),
                        colors = SliderDefaults.colors(thumbColor = DriveSilver, activeTrackColor = DriveRed, inactiveTrackColor = Color(0xFF414850)),
                        modifier = Modifier.fillMaxWidth().height(27.dp)
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatDriveTime(currentPosition.toLong()), color = DriveMuted, fontSize = 10.sp)
                        Text(formatDriveTime((duration - currentPosition).coerceAtLeast(0).toLong()), color = DriveMuted, fontSize = 10.sp)
                    }
                    Spacer(Modifier.height(5.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        DriveControl(Icons.Default.Shuffle, shuffle, 42.dp) { shuffle = !shuffle }
                        DriveControl(Icons.Default.SkipPrevious, false, 51.dp) {
                            if (tracks.isNotEmpty()) playTrack((selected - 1).coerceAtLeast(0))
                        }
                        DriveControl(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, true, 68.dp) {
                            if (loading) return@DriveControl
                            if (playing) { player.pause(); playing = false }
                            else if (activeTrack != null && duration > 0) { player.start(); playing = true }
                            else if (tracks.isNotEmpty()) playTrack(selected)
                        }
                        DriveControl(Icons.Default.SkipNext, false, 51.dp) {
                            if (tracks.isNotEmpty()) {
                                val next = if (shuffle && tracks.size > 1) (tracks.indices.filter { it != selected }.random()) else (selected + 1).coerceAtMost(tracks.lastIndex)
                                playTrack(next)
                            }
                        }
                        DriveControl(Icons.Default.Repeat, repeat, 42.dp) { repeat = !repeat }
                    }
                    Spacer(Modifier.weight(1f))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.VolumeUp, null, tint = DriveSilver, modifier = Modifier.size(20.dp))
                        Slider(value = volume, onValueChange = { volume = it }, modifier = Modifier.weight(1f).height(28.dp),
                            colors = SliderDefaults.colors(thumbColor = DriveSilver, activeTrackColor = DriveRed, inactiveTrackColor = Color(0xFF414850)))
                        Text("${(volume * 100).toInt()}%", color = DriveSilver, fontSize = 10.sp)
                    }
                }
            }
            Spacer(Modifier.height(7.dp))
            Row(
                Modifier.fillMaxWidth().height(31.dp).background(Color(0xFF0D1116), RoundedCornerShape(8.dp)).padding(horizontal = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("PEUGEOT 405", color = DriveSilver, fontSize = 9.sp, letterSpacing = 2.sp)
                Spacer(Modifier.weight(1f))
                Text("SILVER DRIVE  •  BUILT FOR THE ROAD", color = DriveRed, fontSize = 8.sp, letterSpacing = 1.sp)
            }
        }
    }
}

@Composable
private fun DriveControl(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    size: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit
) {
    Box(
        Modifier.size(size).clip(CircleShape)
            .background(
                if (active) Brush.linearGradient(listOf(Color(0xFF9C1A27), Color(0xFF310B12)))
                else Brush.linearGradient(listOf(Color(0xFF343B44), Color(0xFF101419)))
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = if (active) Color.White else DriveSilver, modifier = Modifier.size(size * 0.48f))
    }
}

private fun formatDriveTime(milliseconds: Long): String {
    val totalSeconds = (milliseconds / 1000L).coerceAtLeast(0L)
    return String.format(Locale.US, "%02d:%02d", totalSeconds / 60L, totalSeconds % 60L)
}
