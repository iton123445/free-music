package com.iton.freemusic.data

import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONException
import org.json.JSONObject

/** The songs on this phone. Everything lives under [root]; the list itself is one JSON file. */
class LibraryStore(root: File) {
    val musicDir = File(root, "music").apply { mkdirs() }
    val artDir = File(root, "art").apply { mkdirs() }
    private val index = File(root, "library.json")

    private val _library = MutableStateFlow(load())
    val library: StateFlow<Library> = _library

    fun musicFile(song: Song): File? = song.file?.let { File(musicDir, it) }

    fun artFile(song: Song): File? = song.artFile?.let { File(artDir, it) }

    fun add(song: Song) = update { lib ->
        lib.copy(songs = lib.songs.filterNot { it.id == song.id } + song)
    }

    fun delete(song: Song) {
        val stored = library.value.byId[song.id] ?: return
        update { lib ->
            lib.copy(
                songs = lib.songs.filterNot { it.id == song.id },
                playlists = lib.playlists.map { it.copy(songIds = it.songIds - song.id) },
            )
        }
        musicFile(stored)?.delete()
        // Songs from one album share a cover.
        if (library.value.songs.none { it.artFile == stored.artFile }) artFile(stored)?.delete()
    }

    fun createPlaylist(name: String, first: Song? = null) = update {
        it.copy(
            playlists = it.playlists +
                Playlist(UUID.randomUUID().toString(), name.trim(), listOfNotNull(first?.id)),
        )
    }

    fun deletePlaylist(id: String) = update { lib ->
        lib.copy(playlists = lib.playlists.filterNot { it.id == id })
    }

    fun addToPlaylist(playlistId: String, songId: String) =
        editPlaylist(playlistId) { if (songId in it) it else it + songId }

    fun removeFromPlaylist(playlistId: String, songId: String) =
        editPlaylist(playlistId) { it - songId }

    private fun editPlaylist(id: String, change: (List<String>) -> List<String>) = update { lib ->
        lib.copy(
            playlists = lib.playlists.map {
                if (it.id == id) it.copy(songIds = change(it.songIds)) else it
            },
        )
    }

    /** Saves first, then shows the change, so the screen never shows something that was not kept. */
    @Synchronized
    private fun update(change: (Library) -> Library) {
        val next = change(_library.value)
        val temp = File(index.path + ".tmp")
        temp.writeText(next.toJson().toString())
        if (!temp.renameTo(index)) {
            // Some systems refuse to rename over an existing file.
            index.delete()
            if (!temp.renameTo(index)) throw IOException("Could not save the library")
        }
        _library.value = next
    }

    private fun load(): Library {
        val temp = File(index.path + ".tmp")
        val source = if (index.exists()) index else temp
        if (!source.exists()) return Library()
        return try {
            val saved = libraryFromJson(JSONObject(source.readText()))
            saved.copy(songs = saved.songs.filter { musicFile(it)?.exists() == true })
        } catch (_: JSONException) {
            // Keep the damaged file for inspection instead of overwriting it on the next save.
            source.renameTo(File(index.path + ".damaged"))
            Library()
        }
    }
}
