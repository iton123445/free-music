package com.iton.freemusic.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.Player
import com.iton.freemusic.data.formatTime
import com.iton.freemusic.playback.PlayerState
import kotlinx.coroutines.delay

@Composable
fun PlayerScreen(model: MainViewModel, state: PlayerState, onClose: () -> Unit) {
    var showQueue by rememberSaveable { mutableStateOf(false) }
    val song = state.current ?: return
    Box(
        // Taps must not reach the screen underneath.
        Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) {},
        contentAlignment = Alignment.TopCenter,
    ) {
        Backdrop(song.art)
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().widthIn(max = 520.dp).padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "Close player", Modifier.size(30.dp)) }
                Text(
                    if (showQueue) "Queue" else song.album,
                    Modifier.weight(1f).padding(horizontal = 8.dp),
                    style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                IconButton({ showQueue = !showQueue }) {
                    Icon(
                        Icons.AutoMirrored.Rounded.QueueMusic,
                        if (showQueue) "Show cover" else "Show queue",
                        tint = if (showQueue) Apricot else Color.White,
                    )
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 16.dp), Alignment.Center) {
                if (showQueue) {
                    Queue(model, state)
                } else {
                    // A square that fits whichever side of the space is shorter.
                    Cover(song.art, Modifier.aspectRatio(1f, matchHeightConstraintsFirst = false), corner = 36.dp)
                }
            }
            Column(
                Modifier.fillMaxWidth().glass(RoundedCornerShape(36.dp)).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    song.title, Modifier.fillMaxWidth(), style = MaterialTheme.typography.headlineSmall,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    song.artist, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge,
                    color = Quiet, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                SeekBar(model, song.id, state)
                Controls(model, state)
            }
        }
    }
}

@Composable
private fun SeekBar(model: MainViewModel, songId: String, state: PlayerState) {
    var position by remember(songId) { mutableStateOf(0L) }
    // Set while a finger is on the bar, so playback does not pull it away.
    var dragging by remember(songId) { mutableStateOf<Float?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(songId, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                position = model.player.positionMs
                delay(500)
            }
        }
    }
    val duration = state.durationMs
    val shown = dragging ?: position.toFloat()
    Slider(
        value = shown.coerceIn(0f, duration.coerceAtLeast(1).toFloat()),
        onValueChange = { dragging = it },
        onValueChangeFinished = {
            dragging?.let { position = it.toLong(); model.player.seekTo(it.toLong()) }
            dragging = null
        },
        valueRange = 0f..duration.coerceAtLeast(1).toFloat(),
        enabled = duration > 0,
        colors = SliderDefaults.colors(
            thumbColor = Color.White,
            activeTrackColor = Color.White,
            inactiveTrackColor = Color.White.copy(alpha = 0.25f),
        ),
        modifier = Modifier.padding(top = 8.dp).semantics {
            contentDescription = "Position in song"
            stateDescription = "${formatTime(shown.toLong())} of ${formatTime(duration)}"
        },
    )
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Text(formatTime(shown.toLong()), style = MaterialTheme.typography.labelMedium, color = Quiet)
        Text(formatTime(duration), style = MaterialTheme.typography.labelMedium, color = Quiet)
    }
}

@Composable
private fun Controls(model: MainViewModel, state: PlayerState) {
    val player = model.player
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(player::toggleShuffle) {
            Icon(
                Icons.Rounded.Shuffle, if (state.shuffle) "Shuffle is on" else "Shuffle is off",
                tint = if (state.shuffle) Apricot else Quiet,
            )
        }
        IconButton(player::previous) { Icon(Icons.Rounded.SkipPrevious, "Previous song", Modifier.size(36.dp)) }
        Box(
            Modifier.size(72.dp).clip(CircleShape).background(Color.White).clickable(onClick = player::toggle),
            contentAlignment = Alignment.Center,
        ) {
            if (state.loading) {
                CircularProgressIndicator(Modifier.size(32.dp), color = Night, strokeWidth = 3.dp)
            } else {
                Icon(
                    if (state.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    if (state.playing) "Pause" else "Play", Modifier.size(40.dp), tint = Night,
                )
            }
        }
        IconButton(player::next) { Icon(Icons.Rounded.SkipNext, "Next song", Modifier.size(36.dp)) }
        IconButton(player::cycleRepeat) {
            Icon(
                if (state.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                when (state.repeat) {
                    Player.REPEAT_MODE_ONE -> "Repeating this song"
                    Player.REPEAT_MODE_ALL -> "Repeating the queue"
                    else -> "Repeat is off"
                },
                tint = if (state.repeat == Player.REPEAT_MODE_OFF) Quiet else Apricot,
            )
        }
    }
}

@Composable
private fun Queue(model: MainViewModel, state: PlayerState) {
    val list = rememberLazyListState(initialFirstVisibleItemIndex = state.index)
    LazyColumn(Modifier.fillMaxSize(), state = list) {
        // The same song can be queued twice, so ids cannot be used as keys.
        itemsIndexed(state.queue) { i, song ->
            MediaRow(
                song.title, song.artist, song.art,
                onClick = { model.player.jumpTo(i) },
                active = i == state.index,
            ) {
                if (i != state.index) {
                    IconButton({ model.player.removeAt(i) }) {
                        Icon(Icons.Rounded.Close, "Remove ${song.title} from queue", tint = Quiet)
                    }
                }
            }
        }
    }
}
