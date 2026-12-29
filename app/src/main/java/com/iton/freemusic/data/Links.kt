package com.iton.freemusic.data

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** What a pasted link turned out to be. */
sealed interface LinkResult {
    data class Found(
        val title: String,
        val artist: String,
        val artUrl: String?,
        val note: String,
        val songs: List<Song>,
        /** The link named one song, so there is nothing to choose. */
        val single: Boolean = false,
        /** A podcast can hold hundreds of hours, so it has no "Download all". */
        val podcast: Boolean = false,
    ) : LinkResult

    /** Music from a service that does not allow downloads. */
    data class OpenIn(val app: String, val url: String) : LinkResult

    data class Refused(val reason: String) : LinkResult
}

/** Songs with this id are plain files. Their names come from the tags inside, once downloaded. */
const val FILE_LINK = "link:"
const val PODCAST = "podcast:"

private const val MAX_PAGE_BYTES = 20L * 1024 * 1024
private const val MAX_URL_LENGTH = 2000

private val streamingHosts = listOf(
    "YouTube" to listOf("youtube.com", "youtu.be", "youtube-nocookie.com", "googlevideo.com"),
    // Not spotifycdn.com: it also serves ordinary podcast feeds.
    "Spotify" to listOf("spotify.com", "spotify.link", "scdn.co"),
    "TikTok" to listOf("tiktok.com", "tiktokcdn.com"),
    "SoundCloud" to listOf("soundcloud.com", "sndcdn.com"),
    "Bandcamp" to listOf("bandcamp.com", "bcbits.com"),
    "Apple Music" to listOf("music.apple.com"),
    "Amazon Music" to listOf("music.amazon.com"),
    "Deezer" to listOf("deezer.com", "dzcdn.net"),
    "Tidal" to listOf("tidal.com"),
    "Instagram" to listOf("instagram.com", "cdninstagram.com"),
    "Facebook" to listOf("facebook.com", "fb.watch", "fbcdn.net"),
)

private fun String.isOn(domain: String) = this == domain || endsWith(".$domain")

/** The service a link belongs to, when that service does not allow downloads. */
internal fun streamingApp(host: String): String? =
    streamingHosts.firstOrNull { (_, domains) -> domains.any(host::isOn) }?.first

/** Finds the first web address in pasted or shared text. */
internal fun findLink(text: String): HttpUrl? {
    val clean = text.trim()
    val address = Regex("https?://\\S+", RegexOption.IGNORE_CASE).find(clean)?.value
        ?: clean.takeIf { it.matches(Regex("[\\w-]+(\\.[\\w-]+)+(/\\S*)?")) }?.let { "https://$it" }
        ?: return null
    return secureUrl(address.trimEnd('.', ',', ';', '!', '"', '\'', '>'))?.toHttpUrlOrNull()
}

/** Android blocks unencrypted connections, and most old http addresses also answer on https. */
internal fun secureUrl(address: String?): String? {
    val url = address?.trim()?.toHttpUrlOrNull() ?: return null
    val secure = if (url.isHttps) url else url.newBuilder().scheme("https").build()
    return secure.toString().takeIf { it.length <= MAX_URL_LENGTH }
}

internal data class ArchiveLink(val id: String, val file: String?)

internal fun isArchive(host: String) = host.isOn("archive.org")

/** Reads item pages, download links and the archive's own file servers. */
internal fun archiveLink(url: HttpUrl): ArchiveLink? {
    val parts = url.pathSegments.filter { it.isNotEmpty() }
    val at = parts.indexOfFirst { it in setOf("details", "download", "embed", "items", "metadata") }
    // File servers use /<disk>/items/<id>/. Everything else starts with the word itself.
    if (at < 0 || at > 1 || (at == 1 && parts[1] != "items")) return null
    val id = parts.getOrNull(at + 1) ?: return null
    return ArchiveLink(id, parts.drop(at + 2).joinToString("/").ifEmpty { null })
}

internal fun isFreeLicense(url: String): Boolean =
    url.trim().toHttpUrlOrNull()?.host?.isOn("creativecommons.org") == true

private val audioExtensions = setOf("mp3", "m4a", "m4b", "aac", "flac", "ogg", "oga", "opus", "wav")

internal fun audioExtension(url: String): String? =
    url.toHttpUrlOrNull()?.pathSegments?.lastOrNull()?.substringAfterLast('.', "")?.lowercase()
        ?.takeIf { it in audioExtensions }

/** Works out what a link holds. Only sources that allow downloads give songs. */
class LinkResolver(private val http: OkHttpClient, private val catalog: ArchiveCatalog) {
    suspend fun resolve(text: String): LinkResult {
        val url = findLink(text)
            ?: return LinkResult.Refused("That isn't a web link. Copy the full address and paste it here.")
        return known(url) ?: open(url, followPage = true)
    }

    /** Sites that are recognised by their address alone. */
    private suspend fun known(url: HttpUrl): LinkResult? {
        streamingApp(url.host)?.let { return LinkResult.OpenIn(it, url.toString()) }
        if (!isArchive(url.host)) return null
        val link = archiveLink(url)
            ?: return LinkResult.Refused("Open one album on the Internet Archive and paste its link.")
        return archive(link)
    }

    private suspend fun archive(link: ArchiveLink): LinkResult {
        val detail = catalog.album(link.id)
            ?: return LinkResult.Refused("The Internet Archive has nothing at this link.")
        if (!isFreeLicense(detail.license)) {
            return LinkResult.Refused("\"${detail.album.title}\" has no free license, so it can't be downloaded here.")
        }
        val named = detail.songs.filter { it.id == "ia:${link.id}/${link.file}" }
        val songs = named.ifEmpty { detail.songs }
        if (songs.isEmpty()) return LinkResult.Refused("\"${detail.album.title}\" has no MP3 files.")
        return LinkResult.Found(
            detail.album.title, detail.album.artist, detail.album.artUrl,
            "Free to download, ${licenseName(detail.license)}", songs, single = named.isNotEmpty(),
        )
    }

    private suspend fun open(url: HttpUrl, followPage: Boolean): LinkResult {
        var landed = url
        var next: HttpUrl? = null
        val result = withContext<LinkResult?>(Dispatchers.IO) {
            http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                landed = response.request.url
                // A short link can lead to a site that has its own rules.
                if (streamingApp(landed.host) != null || isArchive(landed.host)) return@use null
                if (!response.isSuccessful) {
                    return@use LinkResult.Refused("The site answered with an error (${response.code}).")
                }
                val type = response.header("Content-Type").orEmpty().substringBefore(';').trim().lowercase()
                when {
                    type.endsWith("mpegurl") || type == "audio/x-scpls" -> liveStream
                    type.startsWith("audio/") || type == "application/ogg" -> file(url, landed, response)
                    type.startsWith("video/") || type.startsWith("image/") -> noAudio
                    type in setOf("", "application/octet-stream", "binary/octet-stream") &&
                        audioExtension(landed.toString()) != null -> file(url, landed, response)
                    else -> {
                        val body = response.body.source()
                        if (body.request(MAX_PAGE_BYTES + 1)) return@use noAudio
                        val bytes = body.readByteArray()
                        val feed = parseFeed(bytes)
                        if (feed == null && followPage) next = feedOn(landed, bytes.decodeToString())
                        feed ?: noAudio
                    }
                }
            }
        }
        next?.let { return known(it) ?: open(it, followPage = false) }
        return result ?: known(landed) ?: noAudio
    }

    private fun file(url: HttpUrl, landed: HttpUrl, response: Response): LinkResult {
        // Radio stations never end, and never say how long they are.
        if (response.body.contentLength() <= 0) return liveStream
        val name = landed.pathSegments.lastOrNull { it.isNotEmpty() }.orEmpty()
        val song = Song(
            id = FILE_LINK + fileNameFor(url.toString(), "audio"),
            title = titleFromFileName(name).ifEmpty { landed.host },
            artist = landed.host,
            album = landed.host,
            streamUrl = url.toString(),
        )
        return LinkResult.Found(
            song.title, landed.host, null, "Audio file. Only save music you're allowed to download.",
            listOf(song), single = true,
        )
    }
}

private val noAudio = LinkResult.Refused(
    "No downloadable audio at this link. Try the address of the audio file or podcast feed itself.",
)
private val liveStream = LinkResult.Refused("This looks like a live stream, which can't be saved.")

/** Podcast pages name their feed in the page header. */
internal fun feedOn(page: HttpUrl, html: String): HttpUrl? =
    Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(html).map { it.value }
        .filter { it.contains("application/rss+xml", ignoreCase = true) }
        .firstNotNullOfOrNull { tag ->
            Regex("href\\s*=\\s*[\"']([^\"']+)", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(1)
        }
        ?.let { page.resolve(it.replace("&amp;", "&")) }
        ?.let { secureUrl(it.toString())?.toHttpUrlOrNull() }

/** Turns a failed check into something to show, instead of an exception. */
suspend fun LinkResolver.resolveOrExplain(text: String): LinkResult = try {
    resolve(text)
} catch (_: IOException) {
    LinkResult.Refused("Can't open this link. Check the address and your connection.")
}
