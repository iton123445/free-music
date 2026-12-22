package com.iton.freemusic.data

import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LibraryTest {
    @get:Rule val folder = TemporaryFolder()

    private fun store() = LibraryStore(folder.root)

    private fun LibraryStore.save(id: String, art: String? = null): Song {
        File(musicDir, "$id.mp3").writeText("audio")
        art?.let { File(artDir, it).writeText("cover") }
        return Song(id, "Title $id", "Artist", "Album", file = "$id.mp3", artFile = art).also(::add)
    }

    @Test fun `songs and playlists survive a restart`() {
        val first = store()
        val song = first.save("a")
        first.createPlaylist(" Road trip ", song)
        val again = store().library.value
        assertEquals(listOf(song), again.songs)
        assertEquals("Road trip", again.playlists.single().name)
        assertEquals(listOf(song), again.songsIn(again.playlists.single()))
    }

    @Test fun `songs whose file is gone are dropped`() {
        val s = store()
        s.save("a")
        s.save("b")
        File(s.musicDir, "a.mp3").delete()
        assertEquals(listOf("b"), store().library.value.songs.map { it.id })
    }

    @Test fun `a damaged library file is kept aside`() {
        File(folder.root, "library.json").writeText("{ not json")
        assertEquals(Library(), store().library.value)
        assertTrue(File(folder.root, "library.json.damaged").exists())
    }

    @Test fun `a shared cover goes only with the last song using it`() {
        val s = store()
        val a = s.save("a", "cover.jpg")
        val b = s.save("b", "cover.jpg")
        s.createPlaylist("Mix", a)
        s.delete(a)
        assertFalse(File(s.musicDir, "a.mp3").exists())
        assertTrue(File(s.artDir, "cover.jpg").exists())
        assertEquals(emptyList<String>(), s.library.value.playlists.single().songIds)
        s.delete(b)
        assertFalse(File(s.artDir, "cover.jpg").exists())
    }

    @Test fun `adding to a playlist twice keeps one`() {
        val s = store()
        val a = s.save("a")
        s.createPlaylist("Mix")
        val id = s.library.value.playlists.single().id
        s.addToPlaylist(id, a.id)
        s.addToPlaylist(id, a.id)
        assertEquals(listOf("a"), s.library.value.playlists.single().songIds)
    }

    @Test fun `albums, artists and search`() {
        val songs = listOf(
            Song("1", "Zebra", "Ann", "Zoo", track = 1),
            Song("2", "apple", "Ben", "zoo", track = 2),
            Song("3", "Moon", "Ann", "Sky"),
        )
        assertEquals(listOf("Sky", "Zoo"), songs.albums().map { it.name })
        assertEquals("Various artists", songs.albums()[1].subtitle)
        assertEquals(listOf("2 songs", "1 song"), songs.artists().map { it.subtitle })
        assertEquals(listOf("2", "3", "1"), songs.byTitle().map { it.id })
        assertEquals(listOf("3"), songs.matching(" ann  MOON ").map { it.id })
        assertEquals("1:02:03", formatTime(3_723_999))
        assertEquals("0:05", formatTime(5_000))
    }

    @Test fun `import message`() {
        assertEquals("Added 2 songs, 1 song already in your library", ImportResult(2, 1, 0).message)
        assertEquals("Couldn't read 1 file", ImportResult(0, 0, 1).message)
        assertEquals("No audio files found", ImportResult(0, 0, 0).message)
    }

    private fun download(response: MockResponse, target: File) = MockWebServer().use { server ->
        server.enqueue(response)
        server.start()
        runBlocking { OkHttpClient().downloadTo(server.url("/x").toString(), target) {} }
    }

    @Test fun `download saves the whole file`() {
        val target = File(folder.root, "x.mp3")
        download(MockResponse(body = "hello"), target)
        assertArrayEquals("hello".toByteArray(), target.readBytes())
        assertFalse(File(target.path + ".part").exists())
    }

    @Test fun `a download that is cut off leaves nothing behind`() {
        val target = File(folder.root, "x.mp3")
        val short = MockResponse.Builder().body("hello").setHeader("Content-Length", "50")
            .addHeader("Connection", "close").onResponseEnd(mockwebserver3.SocketEffect.ShutdownConnection).build()
        assertThrows(IOException::class.java) { download(short, target) }
        assertFalse(target.exists())
        assertFalse(File(target.path + ".part").exists())
    }

    @Test fun `a missing file is not retried`() {
        assertThrows(GoneException::class.java) {
            download(MockResponse(code = 404), File(folder.root, "x.mp3"))
        }
    }
}
