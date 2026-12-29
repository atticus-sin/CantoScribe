package com.cantoscribe.app.ui.components

import android.media.MediaPlayer
import android.media.PlaybackParams
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.io.File

/**
 * Material 3 Expressive inline audio player with spring shape-morphing Play/Pause control,
 * seek slider, and 1x/1.5x/2x playback speed toggle.
 */
@Composable
fun AudioPlayerBar(
    audioFilePath: String,
    fallbackDurationMs: Long = 0L,
    modifier: Modifier = Modifier,
) {
    val file = remember(audioFilePath) { File(audioFilePath) }
    if (!file.exists()) return

    var mediaPlayer by remember(audioFilePath) { mutableStateOf<MediaPlayer?>(null) }
    var isPlaying by remember(audioFilePath) { mutableStateOf(false) }
    var positionMs by remember(audioFilePath) { mutableIntStateOf(0) }
    var durationMs by remember(audioFilePath) { mutableIntStateOf(fallbackDurationMs.toInt().coerceAtLeast(1)) }
    var playbackSpeed by remember(audioFilePath) { mutableFloatStateOf(1f) }
    var loadError by remember(audioFilePath) { mutableStateOf(false) }

    // Expressive shape morph: pill/circle when paused -> rounded squircle when actively playing
    val playButtonCorner by animateDpAsState(
        targetValue = if (isPlaying) 12.dp else 22.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "playButtonMorph",
    )

    DisposableEffect(audioFilePath) {
        val player = runCatching {
            MediaPlayer().apply {
                setDataSource(audioFilePath)
                prepare()
                durationMs = duration.coerceAtLeast(1)
                setOnCompletionListener {
                    isPlaying = false
                    positionMs = 0
                    runCatching { seekTo(0) }
                }
            }
        }.onFailure {
            loadError = true
        }.getOrNull()

        mediaPlayer = player
        onDispose {
            runCatching {
                if (player?.isPlaying == true) player.stop()
                player?.release()
            }
            mediaPlayer = null
        }
    }

    LaunchedEffect(isPlaying, mediaPlayer) {
        while (isPlaying && mediaPlayer != null) {
            positionMs = runCatching { mediaPlayer?.currentPosition ?: positionMs }.getOrDefault(positionMs)
            delay(100L)
        }
    }

    if (loadError) return

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilledIconButton(
                onClick = {
                    val p = mediaPlayer ?: return@FilledIconButton
                    if (isPlaying) {
                        runCatching { p.pause() }
                        isPlaying = false
                    } else {
                        runCatching {
                            p.playbackParams = PlaybackParams().setSpeed(playbackSpeed)
                            p.start()
                            isPlaying = true
                        }
                    }
                },
                shape = RoundedCornerShape(playButtonCorner),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = if (isPlaying) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    contentColor = if (isPlaying) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    },
                ),
                modifier = Modifier.size(42.dp),
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Pause voice message" else "Play voice message",
                )
            }

            Slider(
                value = positionMs.toFloat().coerceIn(0f, durationMs.toFloat()),
                onValueChange = { newPos ->
                    positionMs = newPos.toInt()
                    runCatching { mediaPlayer?.seekTo(positionMs) }
                },
                valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
                modifier = Modifier.weight(1f),
            )

            Text(
                text = "${Formatters.formatDurationMs(positionMs.toLong())} / ${Formatters.formatDurationMs(durationMs.toLong())}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            TextButton(
                onClick = {
                    playbackSpeed = when (playbackSpeed) {
                        1f -> 1.5f
                        1.5f -> 2f
                        else -> 1f
                    }
                    if (isPlaying) {
                        runCatching {
                            mediaPlayer?.playbackParams = PlaybackParams().setSpeed(playbackSpeed)
                        }
                    }
                },
            ) {
                Text(
                    text = if (playbackSpeed == 1.5f) "1.5×" else "${playbackSpeed.toInt()}×",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}
