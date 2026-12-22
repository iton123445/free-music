package com.iton.freemusic.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iton.freemusic.data.DownloadState
import com.iton.freemusic.data.Playlist
import com.iton.freemusic.data.Song
import com.iton.freemusic.data.SongGroup
import com.iton.freemusic.data.albums
import com.iton.freemusic.data.artists
import com.iton.freemusic.data.byTitle
import com.iton.freemusic.data.matching
import com.iton.freemusic.data.songCount

private enum class Section { Songs, Albums, Artists, Playlists }

@Composable
fun LibraryScreen(model: MainViewModel, active: Boolean, goTo: (Tab) -> Unit) {
    val library by model.library.collectAsStateWithLifecycle()
    val downloads by model.downloadStates.collectAsStateWithLifecycle()
    val player by model.player.state.collectAsStateWithLifecycle()
    var section by rememberSaveable { mutableStateOf(Section.Songs) }
    var query by rememberSaveable { mutableStateOf("") }
    // The open album, artist or playlist. Playlists are kept by id, the others by name.
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var naming by remember { mutableStateOf(false) }

    val found = remember(library, query) { library.songs.matching(query) }
    val groups = remember(found, section) {
        when (section) {
            Section.Albums -> found.albums()
            Section.Artists -> found.artists()
            else -> emptyList()
        }
    }
    val playlist = if (section == Section.Playlists) library.playlists.find { it.id == open } else null
    val group = groups.find { it.name == open }
    val playingId = player.current?.id

    BackHandler(active && (playlist != null || group != null)) { open = null }

    LazyColumn(
        contentPadding = screenPadding(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (playlist != null) {
            val songs = library.songsIn(playlist)
            item {
                ScreenTitle(playlist.name, onBack = { open = null }) {
                    IconButton({ model.deletePlaylist(playlist.id); open = null }) {
                        Icon(Icons.Rounded.Delete, "Delete playlist")
                    }
                }
            }
            if (songs.isEmpty()) {
                item { Notice("This playlist is empty", "Open the menu next to a song and choose Add to playlist.") }
            }
            songList(songs, model, playingId, library.playlists, playlist)
            return@LazyColumn
        }
        if (group != null) {
            item { ScreenTitle(group.name, onBack = { open = null }) }
            songList(group.songs, model, playingId, library.playlists)
            return@LazyColumn
        }

        item {
            Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                ScreenTitle("Library")
                if (library.songs.isNotEmpty()) {
                    SearchField(query, "Search your songs", onChange = { query = it }, onClear = { query = "" })
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(Section.entries) { Chip(it.name, section == it) { section = it; open = null } }
                }
                val pending = downloads.values.count { it !is DownloadState.Failed }
                if (pending > 0) {
                    Text("Downloading ${songCount(pending)}", color = Apricot, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        when {
            section == Section.Playlists -> {
                item { GlassButton("New playlist", Icons.Rounded.Add, { naming = true }, Modifier.padding(bottom = 8.dp)) }
                items(library.playlists, key = Playlist::id) { list ->
                    val songs = library.songsIn(list)
                    MediaRow(list.name, songCount(songs.size), songs.firstOrNull()?.let(model::artOf), { open = list.id })
                }
            }
            library.songs.isEmpty() -> item {
                Notice("No songs yet", "Download free music, or add files you already have.") {
                    GlassButton("Find music", Icons.Rounded.Explore, { goTo(Tab.Discover) }, primary = true)
                    GlassButton("Import files", Icons.Rounded.Add, { goTo(Tab.Import) })
                }
            }
            found.isEmpty() -> item { Notice("No matches", "Nothing in your library matches \"$query\".") }
            section == Section.Songs -> songList(found.byTitle(), model, playingId, library.playlists)
            else -> items(groups, key = SongGroup::name) { g ->
                MediaRow(g.name, g.subtitle, model.artOf(g.songs.first()), { open = g.name })
            }
        }
    }

    if (naming) NameDialog({ naming = false }) { model.createPlaylist(it) }
}

private fun LazyListScope.songList(
    songs: List<Song>,
    model: MainViewModel,
    playingId: String?,
    playlists: List<Playlist>,
    inside: Playlist? = null,
) {
    if (songs.isEmpty()) return
    item(key = "play") {
        Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassButton("Play", Icons.Rounded.PlayArrow, { model.player.play(songs, 0) }, Modifier.weight(1f), primary = true)
            GlassButton("Shuffle", Icons.Rounded.Shuffle, { model.player.play(songs.shuffled(), 0) }, Modifier.weight(1f))
        }
    }
    itemsIndexed(songs, key = { _, song -> song.id }) { i, song ->
        MediaRow(
            song.title, song.artist, model.artOf(song),
            onClick = { model.player.play(songs, i) },
            active = song.id == playingId,
        ) { SongMenu(song, model, playlists, inside) }
    }
}

private enum class Dialog { Playlists, NewPlaylist, Delete }

@Composable
private fun SongMenu(song: Song, model: MainViewModel, playlists: List<Playlist>, inside: Playlist?) {
    var menu by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<Dialog?>(null) }
    Box {
        IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "More for ${song.title}", tint = Quiet) }
        DropdownMenu(menu, { menu = false }, shape = MaterialTheme.shapes.large) {
            DropdownMenuItem({ Text("Play next") }, { menu = false; model.player.playNext(song) })
            DropdownMenuItem({ Text("Add to playlist") }, { menu = false; dialog = Dialog.Playlists })
            if (inside != null) {
                DropdownMenuItem(
                    { Text("Remove from playlist") },
                    { menu = false; model.removeFromPlaylist(inside.id, song) },
                )
            }
            DropdownMenuItem({ Text("Delete from phone") }, { menu = false; dialog = Dialog.Delete })
        }
    }
    val close = { dialog = null }
    when (dialog) {
        Dialog.Playlists -> AlertDialog(
            onDismissRequest = close,
            title = { Text("Add to playlist") },
            text = {
                LazyColumn {
                    items(playlists, key = Playlist::id) { list ->
                        TextButton({ model.addToPlaylist(list.id, song); close() }) { Text(list.name) }
                    }
                    item {
                        TextButton({ dialog = Dialog.NewPlaylist }) {
                            Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null)
                            Text("New playlist", Modifier.padding(start = 8.dp))
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(close) { Text("Cancel") } },
        )
        Dialog.NewPlaylist -> NameDialog(close) { model.createPlaylist(it, song) }
        Dialog.Delete -> AlertDialog(
            onDismissRequest = close,
            title = { Text("Delete this song?") },
            text = { Text("\"${song.title}\" will be removed from this phone and from your playlists.") },
            confirmButton = { TextButton({ model.delete(song); close() }) { Text("Delete") } },
            dismissButton = { TextButton(close) { Text("Cancel") } },
        )
        null -> Unit
    }
}

@Composable
private fun NameDialog(onClose: () -> Unit, onCreate: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("New playlist") },
        text = { OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true) },
        confirmButton = {
            TextButton({ onCreate(name); onClose() }, enabled = name.isNotBlank()) { Text("Create") }
        },
        dismissButton = { TextButton(onClose) { Text("Cancel") } },
    )
}
