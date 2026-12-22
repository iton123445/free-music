package com.iton.freemusic.data

import org.json.JSONArray
import org.json.JSONObject

data class Song(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long = 0,
    val track: Int = 0,
    /** File name inside the music folder. Null when the song is not on the phone. */
    val file: String? = null,
    /** File name inside the art folder. */
    val artFile: String? = null,
    val streamUrl: String? = null,
    val artUrl: String? = null,
    val license: String? = null,
    val addedAt: Long = 0,
)

data class Playlist(val id: String, val name: String, val songIds: List<String> = emptyList())

data class Library(
    val songs: List<Song> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
) {
    val byId: Map<String, Song> by lazy { songs.associateBy { it.id } }

    fun songsIn(playlist: Playlist): List<Song> = playlist.songIds.mapNotNull(byId::get)
}

fun Song.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("title", title)
    .put("artist", artist)
    .put("album", album)
    .put("durationMs", durationMs)
    .put("track", track)
    .put("addedAt", addedAt)
    // JSONObject.put with a null value leaves the key out.
    .put("file", file)
    .put("artFile", artFile)
    .put("streamUrl", streamUrl)
    .put("artUrl", artUrl)
    .put("license", license)

fun songFromJson(o: JSONObject) = Song(
    id = o.getString("id"),
    title = o.getString("title"),
    artist = o.getString("artist"),
    album = o.getString("album"),
    durationMs = o.optLong("durationMs"),
    track = o.optInt("track"),
    file = o.text("file"),
    artFile = o.text("artFile"),
    streamUrl = o.text("streamUrl"),
    artUrl = o.text("artUrl"),
    license = o.text("license"),
    addedAt = o.optLong("addedAt"),
)

fun Library.toJson(): JSONObject = JSONObject()
    .put("version", 1)
    .put("songs", JSONArray(songs.map { it.toJson() }))
    .put(
        "playlists",
        JSONArray(
            playlists.map {
                JSONObject().put("id", it.id).put("name", it.name).put("songIds", JSONArray(it.songIds))
            },
        ),
    )

fun libraryFromJson(o: JSONObject) = Library(
    songs = o.getJSONArray("songs").objects().map(::songFromJson),
    playlists = o.getJSONArray("playlists").objects().map { p ->
        val ids = p.getJSONArray("songIds")
        Playlist(p.getString("id"), p.getString("name"), List(ids.length()) { ids.getString(it) })
    },
)

internal fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }

/** Reads a string, or the first entry when the catalog sends a list. Blank counts as missing. */
internal fun JSONObject.text(key: String): String? {
    val value = when (val v = opt(key)) {
        is JSONArray -> v.opt(0)
        else -> v
    }
    if (value == null || value == JSONObject.NULL) return null
    return value.toString().trim().ifEmpty { null }
}
