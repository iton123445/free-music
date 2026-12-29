package com.iton.freemusic.data

import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.BufferedSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private class Page(val type: String, val body: String = "", val landed: String? = null, val length: Long? = null)

class LinksTest {
    @get:Rule val folder = TemporaryFolder()

    private val asked = mutableListOf<String>()

    /** A stand-in for the internet: only [pages] exist, and every request is noted in [asked]. */
    private fun web(vararg pages: Pair<String, Page>) = OkHttpClient.Builder().addInterceptor(
        Interceptor { chain ->
            val url = chain.request().url.toString()
            asked += url
            val page = pages.toMap()[url] ?: throw IOException("no such page $url")
            Response.Builder().protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .request(Request.Builder().url(page.landed ?: url).build())
                .header("Content-Type", page.type)
                .body(page.length?.let { sized(page.body, it) } ?: page.body.toResponseBody(null))
                .build()
        },
    ).build()

    private fun sized(text: String, length: Long) = object : ResponseBody() {
        override fun contentType() = "audio/mpeg".toMediaType()
        override fun contentLength() = length
        override fun source(): BufferedSource = Buffer().writeUtf8(text)
    }

    private fun resolve(text: String, vararg pages: Pair<String, Page>): LinkResult = runBlocking {
        val http = web(*pages)
        LinkResolver(http, ArchiveCatalog(http)).resolveOrExplain(text)
    }

    private fun item(license: String) = Page(
        "application/json",
        """{"metadata":{"title":"The Album","creator":"The Artist","licenseurl":"$license"},"files":[
        {"name":"one.mp3","source":"original","format":"VBR MP3","track":"1"},
        {"name":"two.mp3","source":"original","format":"VBR MP3","track":"2"}]}""",
    )

    private val meta = "https://archive.org/metadata/item1"
    private val cc = "http://creativecommons.org/licenses/by/4.0/"

    @Test fun `streaming services are handed over without a single request`() {
        val links = mapOf(
            "https://www.youtube.com/watch?v=abc" to "YouTube",
            "https://youtu.be/abc?si=1" to "YouTube",
            "https://music.youtube.com/watch?v=abc" to "YouTube",
            "youtube.com/shorts/abc" to "YouTube",
            "HTTPS://M.YOUTUBE.COM/watch?v=abc" to "YouTube",
            "https://rr3---sn-4g5e.googlevideo.com/videoplayback?mime=audio" to "YouTube",
            "https://open.spotify.com/track/1" to "Spotify",
            "https://vm.tiktok.com/x/" to "TikTok",
        )
        for ((link, app) in links) assertEquals(link, app, (resolve(link) as LinkResult.OpenIn).app)
        assertEquals(emptyList<String>(), asked)
    }

    @Test fun `similar names are not mistaken for a streaming service`() {
        assertNull(streamingApp("notyoutube.com"))
        assertNull(streamingApp("youtube.com.example.org"))
        // Megaphone podcasts, NASA's among them, are served from here.
        assertNull(streamingApp("megaphone.spotifycdn.com"))
    }

    @Test fun `a short link that leads to a streaming service is handed over`() {
        val page = Page("audio/mpeg", "x", landed = "https://www.youtube.com/watch?v=abc")
        assertTrue(resolve("https://sho.rt/a", "https://sho.rt/a" to page) is LinkResult.OpenIn)
    }

    @Test fun `a download that is forwarded to a streaming service is dropped`() {
        val target = File(folder.root, "x.mp3")
        val url = "https://sho.rt/a.mp3"
        val http = web(url to Page("audio/mpeg", "x", landed = "https://a.googlevideo.com/videoplayback"))
        assertThrows(GoneException::class.java) { runBlocking { http.downloadTo(url, target) {} } }
        assertFalse(target.exists())
    }

    @Test fun `finds the link in shared text`() {
        assertEquals("https://a.org/x", findLink("Listen to this: https://a.org/x. Nice")?.toString())
        assertEquals("https://a.org/x.mp3", findLink("  http://a.org/x.mp3\n")?.toString())
        assertEquals("https://a.org/", findLink("a.org")?.toString())
        for (bad in listOf("", "hello", "two words", "file:///sdcard/a.mp3", "https://")) assertNull(bad, findLink(bad))
    }

    @Test fun `archive addresses`() {
        fun read(url: String) = archiveLink(url.toHttpUrl())
        assertEquals(ArchiveLink("item1", null), read("https://archive.org/details/item1/"))
        assertEquals(ArchiveLink("item1", "CD 1/a b.mp3"), read("https://archive.org/download/item1/CD%201/a%20b.mp3"))
        assertEquals(ArchiveLink("item1", "a.mp3"), read("https://ia800.us.archive.org/12/items/item1/a.mp3"))
        assertNull(read("https://archive.org/search?query=details"))
        assertNull(read("https://archive.org/"))
    }

    @Test fun `a free archive album lists its songs`() {
        val found = resolve("https://archive.org/details/item1", meta to item(cc)) as LinkResult.Found
        assertEquals(listOf("one", "two"), found.songs.map { it.title })
        assertEquals("The Album", found.title)
        assertFalse(found.single)
    }

    @Test fun `an archive link to one file gives that song`() {
        val found = resolve("https://archive.org/download/item1/two.mp3", meta to item(cc)) as LinkResult.Found
        assertEquals(listOf("two"), found.songs.map { it.title })
        assertTrue(found.single)
    }

    @Test fun `archive items without a free license are refused by every address`() {
        for (license in listOf("", "https://example.com/creativecommons.org")) {
            for (link in listOf(
                "https://archive.org/details/item1",
                "https://archive.org/download/item1/one.mp3",
                "https://ia800.us.archive.org/1/items/item1/one.mp3",
            )) assertTrue(link, resolve(link, meta to item(license)) is LinkResult.Refused)
        }
    }

    @Test fun `a missing archive item is explained`() {
        val answer = resolve("https://archive.org/details/item1", meta to Page("application/json", "{}"))
        assertTrue((answer as LinkResult.Refused).reason.contains("nothing at this link"))
    }

    @Test fun `an audio file is one song`() {
        val url = "https://a.org/music/My_Song%201.mp3"
        val found = resolve(url, url to Page("audio/mpeg", "x")) as LinkResult.Found
        assertTrue(found.single)
        assertEquals("My Song 1", found.songs.single().title)
        assertEquals(url, found.songs.single().streamUrl)
    }

    @Test fun `live radio is refused`() {
        val url = "https://radio.org/live"
        assertTrue(resolve(url, url to Page("audio/mpeg", "x", length = -1)) is LinkResult.Refused)
        assertTrue(resolve(url, url to Page("application/vnd.apple.mpegurl", "x")) is LinkResult.Refused)
    }

    private val feed = """<?xml version="1.0" encoding="UTF-8"?>
        <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd"><channel>
        <title>The &amp; Show</title><itunes:author>Host</itunes:author><itunes:image href="http://a.org/art.jpg"/>
        <image><title>Not this</title><url>https://a.org/small.jpg</url></image>
        <item><title>Two</title><itunes:title>Not this</itunes:title><itunes:image href="https://a.org/two.jpg"/>
          <itunes:duration>1:02:03</itunes:duration><enclosure url="http://a.org/2.mp3" type="audio/mpeg" length="1"/></item>
        <item><title>Film</title><enclosure url="https://a.org/f.mp4" type="video/mp4"/></item>
        <item><title>News only</title></item>
        <item><enclosure url="https://a.org/1.mp3?x=1&amp;y=2" type="audio/mpeg"/></item>
        </channel></rss>"""

    @Test fun `a podcast feed lists its episodes`() {
        val url = "https://a.org/feed"
        val found = resolve(url, url to Page("application/xml; charset=utf-8", feed)) as LinkResult.Found
        assertTrue(found.podcast)
        assertEquals("The & Show", found.title)
        assertEquals("https://a.org/art.jpg", found.artUrl)
        assertEquals(listOf("Two", "Untitled episode"), found.songs.map { it.title })
        assertEquals(listOf("https://a.org/2.mp3", "https://a.org/1.mp3?x=1&y=2"), found.songs.map { it.streamUrl })
        assertEquals(3_723_000, found.songs[0].durationMs)
        assertEquals("Host", found.songs[0].artist)
    }

    @Test fun `a podcast page leads to its feed`() {
        val html = """<!DOCTYPE html><html><head><link rel="alternate" type="application/rss+xml" href="/feed?a=1&amp;b=2">"""
        val found = resolve(
            "https://a.org/show",
            "https://a.org/show" to Page("text/html", html),
            "https://a.org/feed?a=1&b=2" to Page("text/xml", feed),
        )
        assertTrue((found as LinkResult.Found).podcast)
    }

    @Test fun `ordinary pages, broken feeds and dead links are explained`() {
        val url = "https://a.org/x"
        for (page in listOf(
            Page("text/html", "<html><p>Hi<br></html>"),
            Page("text/xml", feed.take(700)),
            Page("text/xml", "<rss><channel><title>Empty</title></channel></rss>"),
            Page("video/mp4", "x"),
        )) assertTrue(page.body, resolve(url, url to page) is LinkResult.Refused)
        assertTrue((resolve(url) as LinkResult.Refused).reason.startsWith("Can't open"))
        assertTrue((resolve("hello") as LinkResult.Refused).reason.contains("isn't a web link"))
    }

    @Test fun `feeds cannot read other files`() {
        val secret = File(folder.root, "secret.txt").apply { writeText("SECRET") }
        val bad = """<!DOCTYPE rss [<!ENTITY s SYSTEM "${secret.toURI()}">]><rss><channel><title>T&s;</title>
            <item><enclosure url="https://a.org/1.mp3" type="audio/mpeg"/></item></channel></rss>"""
        val title = parseFeed(bad.toByteArray())?.title.orEmpty()
        assertFalse(title, title.contains("SECRET"))
    }

    @Test fun `file endings`() {
        assertEquals("flac", audioExtension("https://a.org/x.FLAC?y=1"))
        assertNull(audioExtension("https://a.org/x.php"))
        assertEquals("public domain", licenseName("https://creativecommons.org/publicdomain/zero/1.0/"))
    }
}
