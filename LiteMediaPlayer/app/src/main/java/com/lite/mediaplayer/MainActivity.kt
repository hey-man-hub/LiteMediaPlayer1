package com.lite.mediaplayer

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay
import java.util.Locale

data class MediaFile(
    val id: Long,
    val title: String,
    val subtitle: String,
    val duration: Long,
    val size: Long,
    val uri: Uri
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Color(0xFF0D0D0F),
                    surface = Color(0xFF16161B),
                    primary = Color(0xFF4F8EF7),
                    onBackground = Color(0xFFEDEDEF),
                    onSurface = Color(0xFFEDEDEF)
                )
            ) {
                MainAppScreen()
            }
        }
    }
}

@Composable
fun MainAppScreen() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("lite_player_prefs", Context.MODE_PRIVATE) }

    val requiredPermissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    var hasPermission by remember {
        mutableStateOf(
            requiredPermissions.all {
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
            }
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasPermission = result.values.all { it }
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) {
            permissionLauncher.launch(requiredPermissions)
        }
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var videos by remember { mutableStateOf<List<MediaFile>>(emptyList()) }
    var audios by remember { mutableStateOf<List<MediaFile>>(emptyList()) }
    var isScanning by remember { mutableStateOf(false) }

    val audioPlayer = remember { ExoPlayer.Builder(context).build() }
    var currentTrackIndex by remember { mutableIntStateOf(-1) }
    var isAudioPlaying by remember { mutableStateOf(false) }
    var audioPosition by remember { mutableLongStateOf(0L) }
    var audioDuration by remember { mutableLongStateOf(0L) }

    DisposableEffect(audioPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                isAudioPlaying = isPlaying
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    audioDuration = audioPlayer.duration.coerceAtLeast(0L)
                } else if (playbackState == Player.STATE_ENDED && audios.isNotEmpty()) {
                    val next = (currentTrackIndex + 1) % audios.size
                    currentTrackIndex = next
                    audioPlayer.setMediaItem(MediaItem.fromUri(audios[next].uri))
                    audioPlayer.prepare()
                    audioPlayer.play()
                }
            }
        }
        audioPlayer.addListener(listener)
        onDispose {
            audioPlayer.removeListener(listener)
            audioPlayer.release()
        }
    }

    LaunchedEffect(isAudioPlaying) {
        while (isAudioPlaying) {
            audioPosition = audioPlayer.currentPosition.coerceAtLeast(0L)
            audioDuration = audioPlayer.duration.coerceAtLeast(0L)
            delay(500L)
        }
    }

    LaunchedEffect(hasPermission, isScanning) {
        if (hasPermission) {
            videos = loadVideos(context)
            audios = loadAudios(context)
            isScanning = false
        }
    }

    Scaffold(
        containerColor = Color(0xFF0D0D0F),
        bottomBar = {
            NavigationBar(
                containerColor = Color(0xFF141418),
                tonalElevation = 0.dp
            ) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.VideoLibrary, contentDescription = null) },
                    label = { Text("Videos", fontSize = 12.sp) }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.MusicNote, contentDescription = null) },
                    label = { Text("Music", fontSize = 12.sp) }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("Settings", fontSize = 12.sp) }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = when (selectedTab) {
                        0 -> "Videos (${videos.size})"
                        1 -> "Music (${audios.size})"
                        else -> "Settings"
                    },
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                if (selectedTab != 2 && hasPermission) {
                    IconButton(onClick = { isScanning = true }) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = "Sync",
                            tint = Color(0xFF9E9EA8)
                        )
                    }
                }
            }

            if (!hasPermission) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Storage permission required to scan media", color = Color.Gray)
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(onClick = { permissionLauncher.launch(requiredPermissions) }) {
                            Text("Grant Permission")
                        }
                    }
                }
            } else {
                when (selectedTab) {
                    0 -> VideoListTab(
                        videos = videos,
                        prefs = prefs,
                        onOpenVideo = { video ->
                            if (audioPlayer.isPlaying) audioPlayer.pause()
                            val intent = Intent(context, VideoPlayerActivity::class.java).apply {
                                putExtra("VIDEO_URI", video.uri.toString())
                                putExtra("VIDEO_TITLE", video.title)
                                putExtra("VIDEO_ID", video.id.toString())
                            }
                            context.startActivity(intent)
                        }
                    )

                    1 -> MusicListTab(
                        audios = audios,
                        currentTrackIndex = currentTrackIndex,
                        isPlaying = isAudioPlaying,
                        position = audioPosition,
                        duration = audioDuration,
                        onSelectTrack = { index ->
                            currentTrackIndex = index
                            audioPlayer.setMediaItem(MediaItem.fromUri(audios[index].uri))
                            audioPlayer.prepare()
                            audioPlayer.play()
                        },
                        onPlayPause = {
                            if (currentTrackIndex == -1 && audios.isNotEmpty()) {
                                currentTrackIndex = 0
                                audioPlayer.setMediaItem(MediaItem.fromUri(audios[0].uri))
                                audioPlayer.prepare()
                                audioPlayer.play()
                            } else if (audioPlayer.isPlaying) {
                                audioPlayer.pause()
                            } else {
                                audioPlayer.play()
                            }
                        },
                        onNext = {
                            if (audios.isNotEmpty()) {
                                val next = (currentTrackIndex + 1) % audios.size
                                currentTrackIndex = next
                                audioPlayer.setMediaItem(MediaItem.fromUri(audios[next].uri))
                                audioPlayer.prepare()
                                audioPlayer.play()
                            }
                        },
                        onPrevious = {
                            if (audios.isNotEmpty()) {
                                val prev = if (currentTrackIndex <= 0) audios.lastIndex else currentTrackIndex - 1
                                currentTrackIndex = prev
                                audioPlayer.setMediaItem(MediaItem.fromUri(audios[prev].uri))
                                audioPlayer.prepare()
                                audioPlayer.play()
                            }
                        },
                        onSeek = { pos ->
                            audioPosition = pos
                            audioPlayer.seekTo(pos)
                        }
                    )

                    2 -> SettingsTab(prefs = prefs)
                }
            }
        }
    }
}

@Composable
fun VideoListTab(
    videos: List<MediaFile>,
    prefs: android.content.SharedPreferences,
    onOpenVideo: (MediaFile) -> Unit
) {
    if (videos.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No videos found on device", color = Color.Gray)
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(videos, key = { it.id }) { video ->
            val savedPos = prefs.getLong("pos_${video.id}", 0L)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF16161B), RoundedCornerShape(10.dp))
                    .clickable { onOpenVideo(video) }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color(0xFF23232B), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color(0xFF4F8EF7))
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = video.title,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${formatTime(video.duration)} • ${formatSize(video.size)}",
                            color = Color(0xFF9E9EA8),
                            fontSize = 12.sp
                        )
                        if (savedPos > 2000L) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Resume ${formatTime(savedPos)}",
                                color = Color(0xFF4F8EF7),
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MusicListTab(
    audios: List<MediaFile>,
    currentTrackIndex: Int,
    isPlaying: Boolean,
    position: Long,
    duration: Long,
    onSelectTrack: (Int) -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit
) {
    val context = LocalContext.current
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVol = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var currentVol by remember {
        mutableFloatStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat())
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (audios.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("No audio files found on device", color = Color.Gray)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(audios, key = { _, item -> item.id }) { index, audio ->
                    val isCurrent = index == currentTrackIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (isCurrent) Color(0xFF1F2736) else Color(0xFF16161B),
                                RoundedCornerShape(10.dp)
                            )
                            .clickable { onSelectTrack(index) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isCurrent && isPlaying) Icons.Default.GraphicEq else Icons.Default.Audiotrack,
                            contentDescription = null,
                            tint = if (isCurrent) Color(0xFF4F8EF7) else Color(0xFF9E9EA8)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = audio.title,
                                color = if (isCurrent) Color(0xFF4F8EF7) else Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${audio.subtitle} • ${formatTime(audio.duration)}",
                                color = Color(0xFF9E9EA8),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF16161B))
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            val activeTrack = audios.getOrNull(currentTrackIndex)
            Text(
                text = activeTrack?.title ?: "Select a track to play",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(formatTime(position), color = Color(0xFF9E9EA8), fontSize = 11.sp)
                Slider(
                    value = if (duration > 0L) position.toFloat().coerceIn(0f, duration.toFloat()) else 0f,
                    onValueChange = { onSeek(it.toLong()) },
                    valueRange = 0f..(if (duration > 0L) duration.toFloat() else 1f),
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                )
                Text(formatTime(duration), color = Color(0xFF9E9EA8), fontSize = 11.sp)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onPrevious) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(30.dp))
                }
                Spacer(modifier = Modifier.width(20.dp))
                FilledIconButton(
                    onClick = onPlayPause,
                    modifier = Modifier.size(46.dp)
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = "Play/Pause"
                    )
                }
                Spacer(modifier = Modifier.width(20.dp))
                IconButton(onClick = onNext) {
                    Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(30.dp))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.VolumeDown, contentDescription = null, tint = Color(0xFF9E9EA8), modifier = Modifier.size(20.dp))
                Slider(
                    value = currentVol,
                    onValueChange = {
                        currentVol = it
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, it.toInt(), 0)
                    },
                    valueRange = 0f..maxVol.toFloat(),
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                )
                Icon(Icons.Default.VolumeUp, contentDescription = null, tint = Color(0xFF9E9EA8), modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
fun SettingsTab(prefs: android.content.SharedPreferences) {
    var autoResume by remember { mutableStateOf(prefs.getBoolean("auto_resume", true)) }
    var seekSeconds by remember { mutableIntStateOf(prefs.getInt("seek_seconds", 10)) }
    var defaultSpeed by remember { mutableFloatStateOf(prefs.getFloat("default_speed", 1.0f)) }
    var clearedMessage by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF16161B), RoundedCornerShape(10.dp))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Resume Video Playback", color = Color.White, fontSize = 15.sp)
                Text("Continue from last stopped position", color = Color(0xFF9E9EA8), fontSize = 12.sp)
            }
            Switch(
                checked = autoResume,
                onCheckedChange = {
                    autoResume = it
                    prefs.edit().putBoolean("auto_resume", it).apply()
                }
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF16161B), RoundedCornerShape(10.dp))
                .padding(14.dp)
        ) {
            Text("Double-Tap Seek Duration: ${seekSeconds}s", color = Color.White, fontSize = 15.sp)
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10, 15, 30).forEach { sec ->
                    FilterChip(
                        selected = seekSeconds == sec,
                        onClick = {
                            seekSeconds = sec
                            prefs.edit().putInt("seek_seconds", sec).apply()
                        },
                        label = { Text("${sec}s") }
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF16161B), RoundedCornerShape(10.dp))
                .padding(14.dp)
        ) {
            Text(
                text = "Default Video Speed: ${String.format(Locale.US, "%.2fx", defaultSpeed)}",
                color = Color.White,
                fontSize = 15.sp
            )
            Slider(
                value = defaultSpeed,
                onValueChange = {
                    val stepped = (Math.round(it * 20f) / 20f).coerceIn(0.25f, 2.0f)
                    defaultSpeed = stepped
                    prefs.edit().putFloat("default_speed", stepped).apply()
                },
                valueRange = 0.25f..2.0f
            )
        }

        Button(
            onClick = {
                val editor = prefs.edit()
                prefs.all.keys.filter { it.startsWith("pos_") }.forEach { editor.remove(it) }
                editor.apply()
                clearedMessage = true
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF262630))
        ) {
            Text("Clear Video Watch History", color = Color.White)
        }

        if (clearedMessage) {
            Text("Watch history cleared.", color = Color(0xFF4F8EF7), fontSize = 13.sp)
        }
    }
}

fun loadVideos(context: Context): List<MediaFile> {
    val list = mutableListOf<MediaFile>()
    val projection = arrayOf(
        MediaStore.Video.Media._ID,
        MediaStore.Video.Media.DISPLAY_NAME,
        MediaStore.Video.Media.DURATION,
        MediaStore.Video.Media.SIZE
    )
    context.contentResolver.query(
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
        projection,
        null,
        null,
        "${MediaStore.Video.Media.DATE_ADDED} DESC"
    )?.use { cursor ->
        val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
        val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
        val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
        val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
        while (cursor.moveToNext()) {
            val id = cursor.getLong(idCol)
            val name = cursor.getString(nameCol) ?: "Unknown Video"
            val duration = cursor.getLong(durCol)
            val size = cursor.getLong(sizeCol)
            val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
            list.add(MediaFile(id, name, "", duration, size, uri))
        }
    }
    return list
}

fun loadAudios(context: Context): List<MediaFile> {
    val list = mutableListOf<MediaFile>()
    val projection = arrayOf(
        MediaStore.Audio.Media._ID,
        MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.DURATION,
        MediaStore.Audio.Media.SIZE
    )
    context.contentResolver.query(
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
        projection,
        "${MediaStore.Audio.Media.IS_MUSIC} != 0",
        null,
        "${MediaStore.Audio.Media.TITLE} ASC"
    )?.use { cursor ->
        val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
        val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
        val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
        val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
        val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
        while (cursor.moveToNext()) {
            val id = cursor.getLong(idCol)
            val title = cursor.getString(titleCol) ?: "Unknown Audio"
            val artist = cursor.getString(artistCol) ?: "Unknown Artist"
            val duration = cursor.getLong(durCol)
            val size = cursor.getLong(sizeCol)
            val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
            list.add(MediaFile(id, title, artist, duration, size, uri))
        }
    }
    return list
}

fun formatTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}

fun formatSize(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) String.format(Locale.US, "%.1f GB", mb / 1024.0)
    else String.format(Locale.US, "%.0f MB", mb)
}
