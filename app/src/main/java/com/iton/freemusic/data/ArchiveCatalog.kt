package com.iton.freemusic.data

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONException
import org.json.JSONObject

/** One release in the online catalog. */
data class CatalogAlbum(val id: String, val title: String, val artist: String) {
    val artUrl: String get() = artUrlFor(id)
}

data class CatalogAlbumDetail(val album: CatalogAlbum, val license: String, val songs: List<Song>)

private const val HOST = "https://archive.org"
const val PAGE_SIZE = 40

private fun artUrlFor(id: String) =
    HOST.toHttpUrl().newBuilder().addPathSegments("services/img").addPathSegment(id).build().toString()

/** Creative Commons music from the Internet Archive's netlabels collection. */
class ArchiveCatalog(private val http: OkHttpClient) {
    /** Searches for [words], or lists the most downloaded music tagged [genre] when there are none. */
    suspend fun search(words: String, genre: String?, page: Int): List<CatalogAlbum> =
        parseSearch(fetch(searchUrl(words, genre, page)))

    suspend fun album(album: CatalogAlbum): CatalogAlbumDetail = parseAlbum(album, metadata(album.id))

    /** Looks an album up by id alone. Null when the archive has no such item. */
    suspend fun album(id: String): CatalogAlbumDetail? {
        val json = metadata(id)
        val about = json.optJSONObject("metadata") ?: return null
        val album = CatalogAlbum(id, about.text("title") ?: id, about.text("creator") ?: "Unknown artist")
        return parseAlbum(album, json)
    }

    private suspend fun metadata(id: String): JSONObject =
        fetch(HOST.toHttpUrl().newBuilder().addPathSegment("metadata").addPathSegment(id).build())

    private suspend fun fetch(url: HttpUrl): JSONObject = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Catalog answered ${response.code}")
            try {
                JSONObject(response.body.string())
            } catch (e: JSONException) {
                throw IOException("Catalog sent an unreadable answer", e)
            }
        }
    }
}

internal fun searchUrl(words: String, genre: String?, page: Int): HttpUrl {
    // Lowercase letters and digits only, so nothing typed is read as a search operator.
    val clean = words.lowercase().map { if (it.isLetterOrDigit()) it else ' ' }
        .joinToString("").trim().replace(Regex("\\s+"), " ")
    val query = buildString {
        append("mediatype:audio AND collection:netlabels AND format:MP3 AND licenseurl:*creativecommons*")
        if (clean.isNotEmpty()) append(" AND ($clean)") else if (genre != null) append(" AND subject:(\"$genre\")")
    }
    return "$HOST/advancedsearch.php".toHttpUrl().newBuilder()
        .addQueryParameter("q", query)
        .addQueryParameter("fl[]", "identifier")
        .addQueryParameter("fl[]", "title")
        .addQueryParameter("fl[]", "creator")
        .apply { if (clean.isEmpty()) addQueryParameter("sort[]", "downloads desc") }
        .addQueryParameter("rows", PAGE_SIZE.toString())
        .addQueryParameter("page", page.toString())
        .addQueryParameter("output", "json")
        .build()
}

internal fun parseSearch(json: JSONObject): List<CatalogAlbum> {
    val docs = json.optJSONObject("response")?.optJSONArray("docs") ?: return emptyList()
    return docs.objects().mapNotNull { doc ->
        val id = doc.text("identifier") ?: return@mapNotNull null
        CatalogAlbum(id, doc.text("title") ?: id, doc.text("creator") ?: "Unknown artist")
    }
}

internal fun parseAlbum(album: CatalogAlbum, json: JSONObject): CatalogAlbumDetail {
    val license = json.optJSONObject("metadata")?.text("licenseurl").orEmpty()
    val files = json.optJSONArray("files")?.objects().orEmpty()
        .filter { it.text("format").orEmpty().contains("MP3", ignoreCase = true) }
        .filter { it.text("name") != null && it.text("private") != "true" }
    // The archive often holds several MP3 versions of one song. Keep the best of each.
    val best = files.groupBy(::songKey).values.map { versions -> versions.maxBy(::quality) }
    val songs = best.map { file ->
        val name = file.text("name")!!
        Song(
            id = "ia:${album.id}/$name",
            title = file.text("title") ?: titleFromFileName(name),
            artist = file.text("artist") ?: file.text("creator") ?: album.artist,
            album = file.text("album") ?: album.title,
            durationMs = parseDuration(file.text("length")),
            track = file.text("track")?.substringBefore('/')?.trim()?.toIntOrNull() ?: 0,
            streamUrl = downloadUrl(album.id, name),
            artUrl = album.artUrl,
            license = license,
        )
    }
    return CatalogAlbumDetail(album, license, songs.sortedWith(compareBy({ it.track }, { it.id })))
}

private fun songKey(file: JSONObject): String =
    (file.text("original")?.takeUnless { file.text("source") == "original" } ?: file.text("name")!!)
        .substringBeforeLast('.').removeSuffix("_vbr").removeSuffix("_64kb")

private fun quality(file: JSONObject): Int = when {
    file.text("source") == "original" -> 3
    file.text("format") == "VBR MP3" -> 2
    file.text("format").orEmpty().startsWith("64Kbps") -> 0
    else -> 1
}

internal fun downloadUrl(id: String, name: String): String =
    HOST.toHttpUrl().newBuilder().addPathSegment("download").addPathSegment(id)
        // Names may include folders. addPathSegment escapes spaces, # and ? in each part.
        .apply { name.split('/').forEach { addPathSegment(it) } }
        .build().toString()

/** Accepts seconds ("152.51") and clock times ("03:51", "1:02:03"). */
internal fun parseDuration(text: String?): Long {
    val parts = text?.split(':')?.map { it.trim().toDoubleOrNull() ?: return 0 } ?: return 0
    return (parts.fold(0.0) { total, part -> total * 60 + part } * 1000).toLong()
}

internal fun titleFromFileName(name: String): String = name.substringAfterLast('/')
    .substringBeforeLast('.').replace('_', ' ').replace(Regex("\\s+"), " ").trim()

/** "http://creativecommons.org/licenses/by-nc-sa/2.0/" becomes "CC BY-NC-SA 2.0". */
fun licenseName(url: String): String {
    val parts = url.trimEnd('/').split('/')
    if ("publicdomain" in parts) return "public domain"
    val at = parts.indexOf("licenses")
    if (at < 0 || at + 1 >= parts.size) return "Creative Commons"
    return listOfNotNull("CC", parts[at + 1].uppercase(), parts.getOrNull(at + 2)).joinToString(" ")
}
