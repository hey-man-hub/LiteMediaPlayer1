package com.lite.mediaplayer

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import java.util.Locale

class VideoPlayerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController.hide(WindowInsetsCompat.Type.systemBars())

        val videoUriStr = intent.getStringExtra("VIDEO_URI") ?: ""
        val videoTitle = intent.getStringExtra("VIDEO_TITLE") ?: "Video"
        val videoId = intent.getStringExtra("VIDEO_ID") ?: videoUriStr.hashCode().toString()

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF4F8EF7),
                    surface = Color(0xFF141418)
                )
            ) {
                VideoPlayerScreen(
                    videoUri = Uri.parse(videoUriStr),
                    videoTitle = videoTitle,
                    videoId = videoId,
                    onBack = { finish() }
                )
            }
        }
    }
}

@Composable
fun VideoPlayerScreen(
    videoUri: Uri,
    videoTitle: String,
    videoId: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as Activity
    val prefs = remember { context.getSharedPreferences("lite_player_prefs", Context.MODE_PRIVATE) }
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    val seekMs = remember { prefs.getInt("seek_seconds", 10) * 1000L }
    val autoResume = remember { prefs.getBoolean("auto_resume", true) }
    var normalSpeed by remember { mutableFloatStateOf(prefs.getFloat("default_speed", 1.0f)) }

    var controlsVisible by remember { mutableStateOf(true) }
    var is2xHold by remember { mutableStateOf(false) }
    var isOrientationLocked by remember { mutableStateOf(false) }
    var showSpeedSlider by remember { mutableStateOf(false) }

    var isPlaying by remember { mutableStateOf(true) }
    var currentPosition by remember { mutableLongStateOf(0L) }
    var totalDuration by remember { mutableLongStateOf(0L) }

    var gestureLabel by remember { mutableStateOf<String?>(null) }
    var gestureProgress by remember { mutableFloatStateOf<Float?>(null) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    val maxVolume = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var volumeLevel by remember {
        mutableFloatStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) / maxVolume.toFloat())
    }
    var brightnessLevel by remember {
        val currentB = activity.window.attributes.screenBrightness
        mutableFloatStateOf(if (currentB < 0f) 0.5f else currentB)
    }

    val exoPlayer = remember {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(videoUri))
            playbackParameters = PlaybackParameters(normalSpeed)
            prepare()
            if (autoResume) {
                val saved = prefs.getLong("pos_$videoId", 0L)
                if (saved > 1000L) {
                    seekTo(saved)
                }
            }
            playWhenReady = true
        }
    }

    fun saveProgress() {
        val pos = exoPlayer.currentPosition
        val dur = exoPlayer.duration
        if (dur > 0 && pos >= dur - 2000L) {
            prefs.edit().remove("pos_$videoId").apply()
        } else if (pos > 1000L) {
            prefs.edit().putLong("pos_$videoId", pos).apply()
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) {
                    totalDuration = exoPlayer.duration.coerceAtLeast(0L)
                } else if (state == Player.STATE_ENDED) {
                    prefs.edit().remove("pos_$videoId").apply()
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            saveProgress()
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            currentPosition = exoPlayer.currentPosition.coerceAtLeast(0L)
            totalDuration = exoPlayer.duration.coerceAtLeast(0L)
            saveProgress()
            delay(400L)
        }
    }

    LaunchedEffect(gestureLabel) {
        if (gestureLabel != null) {
            delay(900L)
            gestureLabel = null
            gestureProgress = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { containerSize = it }
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(0.32f)
                    .fillMaxHeight()
                    .pointerInput(controlsVisible) {
                        detectTapGestures(
                            onTap = {
                                showSpeedSlider = false
                                controlsVisible = !controlsVisible
                            },
                            onDoubleTap = {
                                val target = (exoPlayer.currentPosition - seekMs).coerceAtLeast(0L)
                                exoPlayer.seekTo(target)
                                currentPosition = target
                                gestureProgress = null
                                gestureLabel = "-${seekMs / 1000}s"
                            },
                            onLongPress = {
                                if (!controlsVisible) {
                                    is2xHold = true
                                    exoPlayer.playbackParameters = PlaybackParameters(2.0f)
                                }
                            },
                            onPress = {
                                tryAwaitRelease()
                                if (is2xHold) {
                                    is2xHold = false
                                    exoPlayer.playbackParameters = PlaybackParameters(normalSpeed)
                                }
                            }
                        )
                    }
                    .pointerInput(containerSize) {
                        detectVerticalDragGestures { _, dragAmount ->
                            if (containerSize.height > 0) {
                                val delta = -dragAmount / (containerSize.height * 0.7f)
                                volumeLevel = (volumeLevel + delta).coerceIn(0f, 1f)
                                val targetVol = (volumeLevel * maxVolume).toInt()
                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                                gestureProgress = volumeLevel
                                gestureLabel = "Volume ${(volumeLevel * 100).toInt()}%"
                            }
                        }
                    }
            )

            Box(
                modifier = Modifier
                    .weight(0.36f)
                    .fillMaxHeight()
                    .pointerInput(controlsVisible) {
                        detectTapGestures(
                            onTap = {
                                showSpeedSlider = false
                                controlsVisible = !controlsVisible
                            },
                            onDoubleTap = {
                                if (!controlsVisible) {
                                    if (exoPlayer.isPlaying) {
                                        exoPlayer.pause()
                                        gestureProgress = null
                                        gestureLabel = "Paused"
                                    } else {
                                        exoPlayer.play()
                                        gestureProgress = null
                                        gestureLabel = "Playing"
                                    }
                                }
                            },
                            onLongPress = {
                                if (!controlsVisible) {
                                    is2xHold = true
                                    exoPlayer.playbackParameters = PlaybackParameters(2.0f)
                                }
                            },
                            onPress = {
                                tryAwaitRelease()
                                if (is2xHold) {
                                    is2xHold = false
                                    exoPlayer.playbackParameters = PlaybackParameters(normalSpeed)
                                }
                            }
                        )
                    }
            )

            Box(
                modifier = Modifier
                    .weight(0.32f)
                    .fillMaxHeight()
                    .pointerInput(controlsVisible) {
                        detectTapGestures(
                            onTap = {
                                showSpeedSlider = false
                                controlsVisible = !controlsVisible
                            },
                            onDoubleTap = {
                                val maxDur = exoPlayer.duration.coerceAtLeast(0L)
                                val target = (exoPlayer.currentPosition + seekMs).coerceAtMost(maxDur)
                                exoPlayer.seekTo(target)
                                currentPosition = target
                                gestureProgress = null
                                gestureLabel = "+${seekMs / 1000}s"
                            },
                            onLongPress = {
                                if (!controlsVisible) {
                                    is2xHold = true
                                    exoPlayer.playbackParameters = PlaybackParameters(2.0f)
                                }
                            },
                            onPress = {
                                tryAwaitRelease()
                                if (is2xHold) {
                                    is2xHold = false
                                    exoPlayer.playbackParameters = PlaybackParameters(normalSpeed)
                                }
                            }
                        )
                    }
                    .pointerInput(containerSize) {
                        detectVerticalDragGestures { _, dragAmount ->
                            if (containerSize.height > 0) {
                                val delta = -dragAmount / (containerSize.height * 0.7f)
                                brightnessLevel = (brightnessLevel + delta).coerceIn(0.01f, 1.0f)
                                val params = activity.window.attributes
                                params.screenBrightness = brightnessLevel
                                activity.window.attributes = params
                                gestureProgress = brightnessLevel
                                gestureLabel = "Brightness ${(brightnessLevel * 100).toInt()}%"
                            }
                        }
                    }
            )
        }

        if (is2xHold) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 20.dp)
                    .background(Color(0xCC141418), RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "2x",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        gestureLabel?.let { label ->
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color(0xCC141418), RoundedCornerShape(12.dp))
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(text = label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                gestureProgress?.let { prog ->
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { prog },
                        modifier = Modifier.width(120.dp).height(4.dp),
                        color = Color(0xFF4F8EF7),
                        trackColor = Color(0xFF33333D)
                    )
                }
            }
        }

        if (controlsVisible) {
            Box(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(Color(0xAA000000))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = {
                        saveProgress()
                        onBack()
                    }) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                    Text(
                        text = videoTitle,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                FilledIconButton(
                    onClick = {
                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                    },
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(58.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xCC181820))
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = "Play/Pause",
                        tint = Color.White,
                        modifier = Modifier.size(34.dp)
                    )
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color(0xBB000000))
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    if (showSpeedSlider) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xE6181820), RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = String.format(Locale.US, "%.2fx", normalSpeed),
                                color = Color(0xFF4F8EF7),
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                modifier = Modifier.width(46.dp)
                            )
                            Slider(
                                value = normalSpeed,
                                onValueChange = {
                                    val stepped = (Math.round(it * 20f) / 20f).coerceIn(0.25f, 2.0f)
                                    normalSpeed = stepped
                                    exoPlayer.playbackParameters = PlaybackParameters(stepped)
                                },
                                valueRange = 0.25f..2.0f,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = {
                                normalSpeed = 1.0f
                                exoPlayer.playbackParameters = PlaybackParameters(1.0f)
                            }) {
                                Text("Reset", fontSize = 12.sp)
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(formatTime(currentPosition), color = Color.White, fontSize = 12.sp)
                        Slider(
                            value = if (totalDuration > 0L) currentPosition.toFloat().coerceIn(0f, totalDuration.toFloat()) else 0f,
                            onValueChange = {
                                val target = it.toLong()
                                currentPosition = target
                                exoPlayer.seekTo(target)
                            },
                            valueRange = 0f..(if (totalDuration > 0L) totalDuration.toFloat() else 1f),
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                        )
                        Text(formatTime(totalDuration), color = Color.White, fontSize = 12.sp)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                isOrientationLocked = !isOrientationLocked
                                activity.requestedOrientation = if (isOrientationLocked) {
                                    ActivityInfo.SCREEN_ORIENTATION_LOCKED
                                } else {
                                    ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                                }
                            }
                        ) {
                            Icon(
                                imageVector = if (isOrientationLocked) Icons.Default.ScreenLockRotation else Icons.Default.ScreenRotation,
                                contentDescription = "Rotate Lock",
                                tint = if (isOrientationLocked) Color(0xFF4F8EF7) else Color.White
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        TextButton(
                            onClick = { showSpeedSlider = !showSpeedSlider },
                            colors = ButtonDefaults.textButtonColors(
                                containerColor = if (showSpeedSlider) Color(0xFF262A36) else Color.Transparent
                            )
                        ) {
                            Icon(
                                Icons.Default.Speed,
                                contentDescription = "Speed",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = String.format(Locale.US, "%.2fx", normalSpeed),
                                color = Color.White,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
