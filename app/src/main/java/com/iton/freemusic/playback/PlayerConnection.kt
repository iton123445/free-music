package com.iton.freemusic.playback

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.iton.freemusic.data.Song
import com.iton.freemusic.musicApp
import java.util.concurrent.ExecutionException
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

data class NowPlaying(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val art: String?,
)

data class PlayerState(
    val queue: List<NowPlaying> = emptyList(),
    val index: Int = 0,
    val playing: Boolean = false,
    val loading: Boolean = false,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
) {
    val current: NowPlaying? get() = queue.getOrNull(index)
}

/** What the screens use to control and follow [PlaybackService]. Main thread only. */
class PlayerConnection(private val context: Context) {
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state

    private val _errors = MutableSharedFlow<String>(
        extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val errors: SharedFlow<String> = _errors

    private var controller: MediaController? = null
    private var connecting = false
    private val waiting = mutableListOf<(MediaController) -> Unit>()

    val positionMs: Long get() = controller?.currentPosition ?: 0

    fun connect() = withController {}

    fun play(songs: List<Song>, start: Int) = withController {
        it.setMediaItems(songs.map(::toMediaItem), start, 0)
        it.prepare()
        it.play()
    }

    fun playNext(song: Song) = withController {
        if (it.mediaItemCount == 0) {
            play(listOf(song), 0)
        } else {
            it.addMediaItem(it.currentMediaItemIndex + 1, toMediaItem(song))
        }
    }

    fun toggle() = withController {
        if (it.isPlaying) {
            it.pause()
        } else {
            // After an error the player has to be prepared again before it will play.
            if (it.playbackState == Player.STATE_IDLE) it.prepare()
            if (it.playbackState == Player.STATE_ENDED) it.seekToDefaultPosition(0)
            it.play()
        }
    }

    fun next() = withController { it.seekToNext() }

    fun previous() = withController { it.seekToPrevious() }

    fun seekTo(ms: Long) = withController { it.seekTo(ms) }

    fun jumpTo(index: Int) = withController {
        it.seekToDefaultPosition(index)
        if (it.playbackState == Player.STATE_IDLE) it.prepare()
        it.play()
    }

    fun removeAt(index: Int) = withController { it.removeMediaItem(index) }

    fun toggleShuffle() = withController { it.shuffleModeEnabled = !it.shuffleModeEnabled }

    fun cycleRepeat() = withController {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    /** Takes a song out of the queue, for when it is deleted from the phone. */
    fun forget(songId: String) = withController {
        for (i in it.mediaItemCount - 1 downTo 0) {
            if (it.getMediaItemAt(i).mediaId == songId) it.removeMediaItem(i)
        }
    }

    private fun withController(action: (MediaController) -> Unit) {
        controller?.takeIf { it.isConnected }?.let { return action(it) }
        waiting += action
        if (connecting) return
        connecting = true
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            connecting = false
            val actions = waiting.toList()
            waiting.clear()
            try {
                val connected = future.get()
                controller = connected
                connected.addListener(listener)
                refresh(connected)
                actions.forEach { it(connected) }
            } catch (_: ExecutionException) {
                _errors.tryEmit("The player didn't start. Close the app and open it again.")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh(player)

        override fun onPlayerError(error: PlaybackException) {
            val offline = error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
            _errors.tryEmit(
                if (offline) "You're offline. Downloaded songs still play." else "This song can't be played.",
            )
        }
    }

    private fun refresh(player: Player) {
        _state.value = PlayerState(
            queue = List(player.mediaItemCount) { i ->
                val item = player.getMediaItemAt(i)
                NowPlaying(
                    id = item.mediaId,
                    title = item.mediaMetadata.title?.toString().orEmpty(),
                    artist = item.mediaMetadata.artist?.toString().orEmpty(),
                    album = item.mediaMetadata.albumTitle?.toString().orEmpty(),
                    art = item.mediaMetadata.artworkUri?.toString(),
                )
            },
            index = player.currentMediaItemIndex,
            playing = player.isPlaying,
            loading = player.playbackState == Player.STATE_BUFFERING && player.playWhenReady,
            durationMs = player.duration.coerceAtLeast(0),
            shuffle = player.shuffleModeEnabled,
            repeat = player.repeatMode,
        )
    }

    private fun toMediaItem(song: Song): MediaItem {
        val store = context.musicApp.store
        val uri = store.musicFile(song)?.toUri() ?: song.streamUrl?.toUri()
        val art = store.artFile(song)?.toUri() ?: song.artUrl?.toUri()
        return MediaItem.Builder()
            .setMediaId(song.id)
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(song.title)
                    .setArtist(song.artist)
                    .setAlbumTitle(song.album)
                    .setArtworkUri(art)
                    .build(),
            )
            .build()
    }
}
