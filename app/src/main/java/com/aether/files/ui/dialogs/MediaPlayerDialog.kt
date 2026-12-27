package com.aether.files.ui.dialogs

import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.aether.files.ui.MediaPlayerUiState
import com.aether.files.ui.theme.AetherTheme
import com.aether.files.util.PathUtils
import kotlinx.coroutines.delay
import java.io.File

@OptIn(UnstableApi::class)
@Composable
fun MediaPlayerDialog(
    state: MediaPlayerUiState,
    onDismiss: () -> Unit,
    onSwitchTrack: (Int) -> Unit,
    onOpenExternal: () -> Unit
) {
    val context = LocalContext.current
    var errorMessage by remember(state.localUri) { mutableStateOf<String?>(null) }
    var isPlaying by remember { mutableStateOf(true) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(1L) }
    var speed by remember { mutableFloatStateOf(1f) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var isFullscreen by remember { mutableStateOf(false) }
    var subtitleMenuOpen by remember { mutableStateOf(false) }
    var speedMenuOpen by remember { mutableStateOf(false) }
    var subtitleGroups by remember { mutableStateOf<List<Tracks.Group>>(emptyList()) }

    val exoPlayer = remember(state.localUri) {
        ExoPlayer.Builder(context).build().apply {
            // File.toURI() produces "file:/path" (single slash, percent-encoded),
            // so any file:/content: scheme must be parsed as a URI, not treated
            // as a literal filesystem path (that caused FILE_NOT_FOUND).
            val uri = if (state.localUri.startsWith("file:") || state.localUri.startsWith("content:")) {
                Uri.parse(state.localUri)
            } else {
                Uri.fromFile(File(state.localUri))
            }
            setMediaItem(MediaItem.fromUri(uri))
            prepare()
            playWhenReady = true
        }
    }

    val albumArt = remember(state.localUri, state.isVideo) {
        if (state.isVideo) null else runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                if (state.localUri.startsWith("content:")) {
                    retriever.setDataSource(context, Uri.parse(state.localUri))
                } else {
                    val path = PathUtils.decodeFileUriToPath(state.localUri)
                    retriever.setDataSource(path)
                }
                val bytes = retriever.embeddedPicture
                if (bytes != null) BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() else null
            } finally {
                retriever.release()
            }
        }.getOrNull()
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayerError(error: PlaybackException) {
                errorMessage = "無法播放此編碼或檔案（${error.errorCodeName}），請嘗試用其他 App 開啟。"
            }

            override fun onTracksChanged(tracks: Tracks) {
                subtitleGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
            (context as? Activity)?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    LaunchedEffect(exoPlayer) {
        while (true) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(1L)
            delay(300L)
        }
    }

    val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF050A14))
        ) {
            if (errorMessage != null) {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(errorMessage!!, color = Color.White, style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = onOpenExternal) {
                        Text("用其他 App 開啟", color = Color(0xFF22D3EE))
                    }
                }
            } else if (state.isVideo) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            useController = false
                            this.resizeMode = resizeMode
                            player = exoPlayer
                        }
                    },
                    update = { view ->
                        view.player = exoPlayer
                        view.resizeMode = resizeMode
                    }
                )
            } else {
                // Audio player center artwork
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Surface(
                        modifier = Modifier.size(210.dp),
                        shape = RoundedCornerShape(24.dp),
                        color = AetherTheme.colors.cyanSoftBg
                    ) {
                        if (albumArt != null) {
                            Image(
                                bitmap = albumArt,
                                contentDescription = state.item.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.AudioFile, null, tint = Color(0xFF22D3EE), modifier = Modifier.size(72.dp))
                            }
                        }
                    }
                    Text(state.item.name, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }

            // Top bar
            Surface(
                modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
                color = Color(0xB3080D18)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, "關閉", tint = Color.White)
                    }
                    Text(
                        text = state.item.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (state.isVideo) {
                        IconButton(onClick = {
                            resizeMode = when (resizeMode) {
                                AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                                else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                            }
                        }) {
                            Icon(Icons.Rounded.AspectRatio, "切換畫面比例", tint = Color.White)
                        }
                        if (subtitleGroups.isNotEmpty()) {
                            Box {
                                IconButton(onClick = { subtitleMenuOpen = true }) {
                                    Icon(Icons.Rounded.Subtitles, "字幕軌", tint = Color.White)
                                }
                                DropdownMenu(expanded = subtitleMenuOpen, onDismissRequest = { subtitleMenuOpen = false }) {
                                    DropdownMenuItem(
                                        text = { Text("關閉字幕") },
                                        onClick = {
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                .buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                                            subtitleMenuOpen = false
                                        }
                                    )
                                    subtitleGroups.forEachIndexed { idx, group ->
                                        val label = group.getTrackFormat(0).label ?: group.getTrackFormat(0).language ?: "字幕 ${idx + 1}"
                                        DropdownMenuItem(
                                            text = { Text(label) },
                                            onClick = {
                                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                    .buildUpon()
                                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                                    .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
                                                    .build()
                                                subtitleMenuOpen = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        IconButton(onClick = {
                            isFullscreen = !isFullscreen
                            (context as? Activity)?.requestedOrientation = if (isFullscreen) {
                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            } else {
                                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                            }
                        }) {
                            Icon(
                                if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                "全螢幕",
                                tint = Color.White
                            )
                        }
                    }
                    IconButton(onClick = onOpenExternal) {
                        Icon(Icons.Rounded.OpenInNew, "用其他 App 開啟", tint = Color(0xFF22D3EE))
                    }
                }
            }

            // Bottom playback controls
            Surface(
                modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter),
                color = Color(0xCC080D18)
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Slider(
                        value = positionMs.toFloat().coerceIn(0f, durationMs.toFloat()),
                        onValueChange = { exoPlayer.seekTo(it.toLong()) },
                        valueRange = 0f..durationMs.toFloat()
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatDuration(positionMs), color = Color(0xFFCBD5E1), style = MaterialTheme.typography.labelSmall)
                        Text(formatDuration(durationMs), color = Color(0xFFCBD5E1), style = MaterialTheme.typography.labelSmall)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box {
                            FilterChip(
                                selected = speed != 1f,
                                onClick = { speedMenuOpen = true },
                                label = { Text("${speed}x") }
                            )
                            DropdownMenu(expanded = speedMenuOpen, onDismissRequest = { speedMenuOpen = false }) {
                                speeds.forEach { s ->
                                    DropdownMenuItem(
                                        text = { Text("${s}x") },
                                        onClick = {
                                            speed = s
                                            exoPlayer.setPlaybackSpeed(s)
                                            speedMenuOpen = false
                                        }
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = { onSwitchTrack((state.currentIndex - 1).coerceAtLeast(0)) },
                            enabled = state.currentIndex > 0
                        ) {
                            Icon(Icons.Rounded.SkipPrevious, "上一首/部", tint = Color.White)
                        }
                        IconButton(onClick = { exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)) }) {
                            Icon(Icons.Rounded.Replay10, "倒退 10 秒", tint = Color.White)
                        }
                        FilledIconButton(
                            onClick = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                            shape = CircleShape,
                            modifier = Modifier.size(52.dp)
                        ) {
                            Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "播放/暫停", modifier = Modifier.size(28.dp))
                        }
                        IconButton(onClick = { exoPlayer.seekTo((exoPlayer.currentPosition + 10_000L).coerceAtMost(durationMs)) }) {
                            Icon(Icons.Rounded.Forward10, "快進 10 秒", tint = Color.White)
                        }
                        IconButton(
                            onClick = { onSwitchTrack((state.currentIndex + 1).coerceAtMost(state.playlist.lastIndex)) },
                            enabled = state.currentIndex < state.playlist.lastIndex
                        ) {
                            Icon(Icons.Rounded.SkipNext, "下一首/部", tint = Color.White)
                        }
                        Spacer(Modifier.size(8.dp))
                    }
                }
            }
        }
    }
}

private fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
