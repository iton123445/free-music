package com.iton.freemusic.data

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.StringReader
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler

private const val MAX_TEXT = 300

/** Reads a podcast feed. Null when [bytes] is not a feed, or has no audio in it. */
internal fun parseFeed(bytes: ByteArray): LinkResult.Found? {
    val handler = FeedHandler()
    try {
        SAXParserFactory.newInstance().newSAXParser().parse(ByteArrayInputStream(bytes), handler)
    } catch (_: SAXException) {
        // Not XML, or damaged part way through.
        return null
    } catch (_: IOException) {
        // Text the reader can't decode.
        return null
    }
    if (!handler.isFeed) return null
    val show = handler.title.ifEmpty { "Podcast" }
    val author = handler.author.ifEmpty { show }
    val songs = handler.episodes.distinctBy { it.url }.map { episode ->
        Song(
            id = PODCAST + fileNameFor(episode.url, "audio"),
            title = episode.title.ifEmpty { "Untitled episode" },
            artist = author,
            album = show,
            durationMs = parseDuration(episode.duration),
            streamUrl = episode.url,
            artUrl = handler.art,
        )
    }
    if (songs.isEmpty()) return null
    val count = if (songs.size == 1) "1 episode" else "${songs.size} episodes"
    return LinkResult.Found(show, author, handler.art, "Podcast, $count", songs, podcast = true)
}

private class Episode(val url: String, val title: String, val duration: String)

private class FeedHandler : DefaultHandler() {
    var isFeed = false
    var title = ""
    var author = ""
    var art: String? = null
    val episodes = mutableListOf<Episode>()

    private val path = ArrayDeque<String>()
    private val text = StringBuilder()
    private var itemTitle = ""
    private var itemDuration = ""
    private var itemUrl: String? = null

    override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
        val name = nameOf(localName, qName)
        path.addLast(name)
        text.setLength(0)
        when (name) {
            "rss" -> if (path.size == 1) isFeed = true
            "item" -> {
                itemTitle = ""
                itemDuration = ""
                itemUrl = null
            }
            "enclosure" -> if (itemUrl == null) {
                val address = attributes.getValue("url").orEmpty()
                val type = attributes.getValue("type").orEmpty()
                if (type.startsWith("audio/") || (type.isEmpty() && audioExtension(address) != null)) {
                    itemUrl = secureUrl(address)
                }
            }
            "itunes:image" -> if ("item" !in path) secureUrl(attributes.getValue("href"))?.let { art = it }
        }
    }

    override fun characters(ch: CharArray, start: Int, length: Int) {
        text.append(ch, start, length)
    }

    override fun endElement(uri: String?, localName: String?, qName: String?) {
        val value = text.toString().trim().take(MAX_TEXT)
        when (path.joinToString("/")) {
            "rss/channel/title" -> title = value
            "rss/channel/itunes:author" -> author = value
            "rss/channel/image/url" -> if (art == null) art = secureUrl(value)
            "rss/channel/item/title" -> itemTitle = value
            "rss/channel/item/itunes:duration" -> itemDuration = value
            "rss/channel/item" -> itemUrl?.let { episodes += Episode(it, itemTitle, itemDuration) }
        }
        path.removeLastOrNull()
        text.setLength(0)
    }

    private fun nameOf(localName: String?, qName: String?) = qName.orEmpty().ifEmpty { localName.orEmpty() }

    /** Feeds are never allowed to pull in other files. */
    override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(StringReader(""))
}
