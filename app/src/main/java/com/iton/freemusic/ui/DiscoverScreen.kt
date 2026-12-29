package com.iton.freemusic.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iton.freemusic.data.CatalogAlbum
import com.iton.freemusic.data.DownloadState
import com.iton.freemusic.data.Song
import com.iton.freemusic.data.formatTime
import com.iton.freemusic.data.licenseName
import com.iton.freemusic.data.songCount

private val genres = listOf("Ambient", "Lo-fi", "Electronic", "Hip hop", "Jazz", "Rock", "Techno", "Folk", "Piano")

@Composable
fun DiscoverScreen(model: MainViewModel, active: Boolean) {
    val album by model.album.collectAsStateWithLifecycle()
    // Kept here so going back returns to the same place in the results.
    val grid = rememberLazyGridState()
    val open = album
    if (open == null) {
        Results(model, grid)
    } else {
        BackHandler(active) { model.closeAlbum() }
        SongPage(
            model, open.album.title, open.album.artist, open.album.artUrl,
            note = open.detail?.let { "Free to download, ${licenseName(it.license)}" },
            songs = open.detail?.songs,
            onBack = model::closeAlbum,
            onRetry = { model.openAlbum(open.album) }.takeIf { open.failed },
        )
    }
}

@Composable
private fun Results(model: MainViewModel, grid: LazyGridState) {
    val state by model.discover.collectAsStateWithLifecycle()
    LazyVerticalGrid(
        GridCells.Adaptive(150.dp),
        state = grid,
        contentPadding = screenPadding(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "head", span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                ScreenTitle("Discover")
                SearchField(
                    state.query, "Artist, album or mood",
                    onChange = model::setQuery,
                    onSearch = model::search,
                    onClear = { model.showGenre(null) },
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { Chip("Popular", state.genre == null && state.query.isBlank()) { model.showGenre(null) } }
                    items(genres) { Chip(it, state.genre == it) { model.showGenre(it) } }
                }
            }
        }
        items(state.albums, key = CatalogAlbum::id) { album ->
            Column(
                Modifier.clip(RoundedCornerShape(24.dp)).clickable { model.openAlbum(album) }.padding(bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Cover(album.artUrl, Modifier.fillMaxWidth().aspectRatio(1f), corner = 24.dp)
                Text(
                    album.title, style = MaterialTheme.typography.titleMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp),
                )
                Text(
                    album.artist, style = MaterialTheme.typography.bodyMedium, color = Quiet,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
        item(key = "foot", span = { GridItemSpan(maxLineSpan) }) {
            when {
                state.failed -> Notice("Can't reach the catalog", "Check your connection. Songs in your library still play.") {
                    GlassButton("Try again", Icons.Rounded.Refresh, model::loadMore)
                }
                state.loading -> Loading()
                state.albums.isEmpty() -> Notice("Nothing found", "Try fewer words, or pick a genre above.")
                !state.end -> LaunchedEffect(state.page) { model.loadMore() }
            }
        }
    }
}

@Composable
private fun Loading() = Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { CircularProgressIndicator() }

/** Songs that can be downloaded, from the catalog or from a link. [songs] is null while they load. */
@Composable
fun SongPage(
    model: MainViewModel,
    title: String,
    artist: String,
    art: String?,
    note: String?,
    songs: List<Song>?,
    onBack: () -> Unit,
    podcast: Boolean = false,
    onRetry: (() -> Unit)? = null,
) {
    val library by model.library.collectAsStateWithLifecycle()
    val downloads by model.downloadStates.collectAsStateWithLifecycle()
    val player by model.player.state.collectAsStateWithLifecycle()
    val list = songs.orEmpty()
    LazyColumn(
        contentPadding = screenPadding(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                ScreenTitle(title, onBack = onBack)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Cover(art, 132.dp, corner = 28.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(artist, style = MaterialTheme.typography.titleMedium)
                        if (songs != null && !podcast) {
                            Text(songCount(songs.size), style = MaterialTheme.typography.bodyMedium, color = Quiet)
                        }
                        if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium, color = Quiet)
                    }
                }
                if (list.isNotEmpty() && !podcast) {
                    val all = list.all { it.id in library.byId }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassButton("Play", Icons.Rounded.PlayArrow, { model.player.play(list, 0) }, Modifier.weight(1f), primary = true)
                        GlassButton(
                            if (all) "Downloaded" else "Download all",
                            if (all) Icons.Rounded.Check else Icons.Rounded.Download,
                            { model.downloadAll(list) }, Modifier.weight(1f), enabled = !all,
                        )
                    }
                }
            }
        }
        when {
            onRetry != null -> item {
                Notice("Can't load this album", "Check your connection and try again.") {
                    GlassButton("Try again", Icons.Rounded.Refresh, onRetry)
                }
            }
            songs == null -> item { Loading() }
            songs.isEmpty() -> item { Notice("No songs here", "This album has no MP3 files.") }
        }
        itemsIndexed(list, key = { _, song -> song.id }) { i, song ->
            MediaRow(
                song.title,
                if (song.durationMs > 0) "${formatTime(song.durationMs)}  ${song.artist}" else song.artist,
                song.artUrl,
                onClick = { model.player.play(list, i) },
                active = player.current?.id == song.id,
            ) {
                DownloadButton(song, song.id in library.byId, downloads[song.id], model)
            }
        }
    }
}

@Composable
private fun DownloadButton(song: Song, saved: Boolean, state: DownloadState?, model: MainViewModel) {
    when {
        saved -> Box(Modifier.size(48.dp), Alignment.Center) {
            Icon(Icons.Rounded.Check, "Downloaded", tint = Apricot)
        }
        state is DownloadState.Running || state is DownloadState.Waiting -> IconButton({ model.cancelDownload(song) }) {
            Box(contentAlignment = Alignment.Center) {
                if (state is DownloadState.Running && state.progress > 0f) {
                    CircularProgressIndicator({ state.progress }, Modifier.size(34.dp), strokeWidth = 2.dp)
                } else {
                    CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 2.dp)
                }
                Icon(Icons.Rounded.Close, "Cancel download of ${song.title}", Modifier.size(16.dp))
            }
        }
        state is DownloadState.Failed -> IconButton({ model.download(song) }) {
            Icon(Icons.Rounded.Refresh, "Download failed. Try ${song.title} again", tint = MaterialTheme.colorScheme.error)
        }
        else -> IconButton({ model.download(song) }) { Icon(Icons.Rounded.Download, "Download ${song.title}") }
    }
}
