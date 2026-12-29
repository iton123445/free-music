package com.iton.freemusic.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.iton.freemusic.data.CatalogAlbum
import com.iton.freemusic.data.CatalogAlbumDetail
import com.iton.freemusic.data.Downloads
import com.iton.freemusic.data.ImportResult
import com.iton.freemusic.data.Importer
import com.iton.freemusic.data.LinkResult
import com.iton.freemusic.data.PAGE_SIZE
import com.iton.freemusic.data.Song
import com.iton.freemusic.data.resolveOrExplain
import com.iton.freemusic.musicApp
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DiscoverState(
    val query: String = "",
    val genre: String? = null,
    val albums: List<CatalogAlbum> = emptyList(),
    val page: Int = 0,
    val loading: Boolean = false,
    val failed: Boolean = false,
    val end: Boolean = false,
)

data class AlbumState(
    val album: CatalogAlbum,
    val detail: CatalogAlbumDetail? = null,
    val failed: Boolean = false,
)

data class LinkState(
    val text: String = "",
    val checking: Boolean = false,
    val result: LinkResult? = null,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = app.musicApp.store
    private val catalog = app.musicApp.catalog
    private val downloads = Downloads(app)
    private val links = app.musicApp.links
    private val importer = Importer(app, store)
    private val settings = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    val player = app.musicApp.player
    val library = store.library
    val downloadStates = downloads.states.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val _discover = MutableStateFlow(DiscoverState())
    val discover: StateFlow<DiscoverState> = _discover

    private val _album = MutableStateFlow<AlbumState?>(null)
    val album: StateFlow<AlbumState?> = _album

    private val _link = MutableStateFlow(LinkState())
    val link: StateFlow<LinkState> = _link

    /** Fires when another app shares a link, so the right screen can come forward. */
    private val _shared = Channel<Unit>(Channel.CONFLATED)
    val shared = _shared.receiveAsFlow()

    private val _wifiOnly = MutableStateFlow(settings.getBoolean("wifiOnly", false))
    val wifiOnly: StateFlow<Boolean> = _wifiOnly

    /** "3 of 12" while files are being copied in, otherwise null. */
    private val _importing = MutableStateFlow<String?>(null)
    val importing: StateFlow<String?> = _importing

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    private var searchJob: Job? = null
    private var albumJob: Job? = null
    private var linkJob: Job? = null

    init {
        viewModelScope.launch { player.errors.collect { _messages.send(it) } }
        loadMore()
    }

    fun setQuery(text: String) = _discover.update { it.copy(query = text) }

    fun search() = restart(_discover.value.query, null)

    fun showGenre(genre: String?) = restart("", genre)

    private fun restart(query: String, genre: String?) {
        searchJob?.cancel()
        _discover.value = DiscoverState(query = query, genre = genre)
        loadMore()
    }

    fun loadMore() {
        val now = _discover.value
        if (now.loading || now.end) return
        _discover.value = now.copy(loading = true, failed = false)
        searchJob = viewModelScope.launch {
            try {
                val found = catalog.search(now.query, now.genre, now.page + 1)
                _discover.update {
                    it.copy(
                        albums = (it.albums + found).distinctBy(CatalogAlbum::id),
                        page = now.page + 1,
                        loading = false,
                        end = found.size < PAGE_SIZE,
                    )
                }
            } catch (_: IOException) {
                _discover.update { it.copy(loading = false, failed = true) }
            }
        }
    }

    fun openAlbum(album: CatalogAlbum) {
        albumJob?.cancel()
        _album.value = AlbumState(album)
        albumJob = viewModelScope.launch {
            _album.value = try {
                AlbumState(album, catalog.album(album))
            } catch (_: IOException) {
                AlbumState(album, failed = true)
            }
        }
    }

    fun closeAlbum() {
        albumJob?.cancel()
        _album.value = null
    }

    fun setLink(text: String) {
        linkJob?.cancel()
        _link.value = LinkState(text)
    }

    /** A link to one song starts downloading at once. Anything longer shows a list to pick from. */
    fun openLink(text: String) {
        linkJob?.cancel()
        _link.value = LinkState(text, checking = true)
        linkJob = viewModelScope.launch {
            val result = links.resolveOrExplain(text)
            _link.value = LinkState(text, result = result)
            if (result is LinkResult.Found && result.single) downloadAll(result.songs)
        }
    }

    fun openShared(text: String) {
        openLink(text)
        _shared.trySend(Unit)
    }

    fun say(message: String) {
        _messages.trySend(message)
    }

    fun closeLink() = setLink("")

    fun download(song: Song) = downloads.start(song, wifiOnly.value)

    fun cancelDownload(song: Song) = downloads.cancel(song.id)

    fun downloadAll(songs: List<Song>) = songs.filterNot { it.id in library.value.byId }.forEach(::download)

    fun setWifiOnly(on: Boolean) {
        settings.edit { putBoolean("wifiOnly", on) }
        _wifiOnly.value = on
    }

    fun importFiles(uris: List<Uri>) = runImport { importer.files(uris, it) }

    fun importFolder(tree: Uri) = runImport { importer.folder(tree, it) }

    private fun runImport(run: suspend ((Int, Int) -> Unit) -> ImportResult) {
        if (_importing.value != null) return
        _importing.value = "Reading files"
        viewModelScope.launch {
            try {
                val result = run { done, total -> _importing.value = "Adding ${done + 1} of $total" }
                _messages.send(result.message)
            } finally {
                _importing.value = null
            }
        }
    }

    fun delete(song: Song) {
        player.forget(song.id)
        save { store.delete(song) }
    }

    fun createPlaylist(name: String, first: Song? = null) = save { store.createPlaylist(name, first) }

    fun deletePlaylist(id: String) = save { store.deletePlaylist(id) }

    fun addToPlaylist(playlistId: String, song: Song) = save { store.addToPlaylist(playlistId, song.id) }

    fun removeFromPlaylist(playlistId: String, song: Song) =
        save { store.removeFromPlaylist(playlistId, song.id) }

    private fun save(change: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                change()
            } catch (_: IOException) {
                _messages.send("Couldn't save. Your phone may be out of storage.")
            }
        }
    }

    fun artOf(song: Song): Any? = store.artFile(song) ?: song.artUrl
}
