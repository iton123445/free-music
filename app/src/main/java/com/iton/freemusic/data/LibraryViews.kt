package com.iton.freemusic.data

/** An album or an artist, with its songs. */
data class SongGroup(val name: String, val subtitle: String, val songs: List<Song>)

private val byName = String.CASE_INSENSITIVE_ORDER

fun List<Song>.matching(query: String): List<Song> {
    val words = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return this
    return filter { song ->
        val text = "${song.title} ${song.artist} ${song.album}"
        words.all { text.contains(it, ignoreCase = true) }
    }
}

fun List<Song>.byTitle(): List<Song> = sortedWith(compareBy(byName) { it.title })

fun List<Song>.albums(): List<SongGroup> = groupBy { it.album.lowercase() }.values
    .map { songs ->
        val artists = songs.map { it.artist }.distinct()
        SongGroup(
            name = songs.first().album,
            subtitle = artists.singleOrNull() ?: "Various artists",
            songs = songs.sortedWith(compareBy<Song> { it.track }.thenBy(byName) { it.title }),
        )
    }
    .sortedWith(compareBy(byName) { it.name })

fun List<Song>.artists(): List<SongGroup> = groupBy { it.artist.lowercase() }.values
    .map { songs -> SongGroup(songs.first().artist, songCount(songs.size), songs.byTitle()) }
    .sortedWith(compareBy(byName) { it.name })

fun songCount(n: Int): String = if (n == 1) "1 song" else "$n songs"

fun formatTime(ms: Long): String {
    val total = ms.coerceAtLeast(0) / 1000
    val h = total / 3600
    val m = total / 60 % 60
    val s = (total % 60).toString().padStart(2, '0')
    return if (h > 0) "$h:${m.toString().padStart(2, '0')}:$s" else "$m:$s"
}
