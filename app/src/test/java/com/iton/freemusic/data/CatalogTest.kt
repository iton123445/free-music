package com.iton.freemusic.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogTest {
    private val album = CatalogAlbum("item1", "The Album", "The Artist")

    private fun parse(files: String) = parseAlbum(
        album,
        JSONObject("""{"metadata":{"licenseurl":"http://creativecommons.org/licenses/by/4.0/"},"files":[$files]}"""),
    ).songs

    @Test fun `search reads lists and fills in missing fields`() {
        val found = parseSearch(
            JSONObject(
                """{"response":{"docs":[
                {"identifier":"a","title":"A","creator":["First","Second"]},
                {"identifier":"b"},
                {"title":"no id"}]}}""",
            ),
        )
        assertEquals(
            listOf(CatalogAlbum("a", "A", "First"), CatalogAlbum("b", "b", "Unknown artist")),
            found,
        )
    }

    @Test fun `typed text cannot act as a search operator`() {
        val q = searchUrl("AC/DC) OR (title:x", null, 1).queryParameter("q")!!
        assertTrue(q, q.endsWith(" AND (ac dc or title x)"))
        assertTrue(q.contains("creativecommons"))
    }

    @Test fun `symbols only means no search words`() {
        val q = searchUrl("!!!", null, 1).queryParameter("q")!!
        assertFalse(q, q.contains("AND ("))
    }

    @Test fun `keeps one version of each song, preferring the original`() {
        val songs = parse(
            """{"name":"one.mp3","source":"original","format":"VBR MP3","track":"1/2","title":"One","length":"152.51"},
            {"name":"one_64kb.mp3","source":"derivative","original":"one.mp3","format":"64Kbps MP3"},
            {"name":"two.wav","source":"original","format":"WAVE"},
            {"name":"two.mp3","source":"derivative","original":"two.wav","format":"VBR MP3","track":"02"},
            {"name":"two_64kb.mp3","source":"derivative","original":"two.wav","format":"64Kbps MP3","track":"02"}""",
        )
        assertEquals(listOf("ia:item1/one.mp3", "ia:item1/two.mp3"), songs.map { it.id })
        assertEquals(152_510, songs[0].durationMs)
        assertEquals("two", songs[1].title)
        assertEquals("The Artist", songs[1].artist)
    }

    @Test fun `skips private files`() {
        assertEquals(0, parse("""{"name":"x.mp3","format":"VBR MP3","private":"true"}""").size)
    }

    @Test fun `download address escapes awkward names`() {
        assertEquals(
            "https://archive.org/download/item1/CD%201/%231%20What%3F.mp3",
            downloadUrl("item1", "CD 1/#1 What?.mp3"),
        )
    }

    @Test fun durations() {
        assertEquals(231_000, parseDuration("03:51"))
        assertEquals(3_723_000, parseDuration("1:02:03"))
        assertEquals(0, parseDuration("unknown"))
        assertEquals(0, parseDuration(null))
    }

    @Test fun licenses() {
        assertEquals("CC BY-NC-SA 2.0", licenseName("http://creativecommons.org/licenses/by-nc-sa/2.0/"))
        assertEquals("Creative Commons", licenseName("https://creativecommons.org/"))
    }
}
