package com.iton.freemusic

import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.iton.freemusic.data.Song
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Real links, pasted and shared the way a person would. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class LinkTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.musicApp

    @Before fun startWithAnEmptyLibrary() = app.store.library.value.songs.forEach(app.store::delete)

    @Test fun pasteAnAudioFile() {
        paste("https://www.soundhelix.com/examples/mp3/SoundHelix-Song-1.mp3")
        rule.waitUntilAtLeastOneExists(hasContentDescription("Back"), 40_000)
        // Nothing else to tap: a single song downloads by itself.
        val song = waitForSong { it.id.startsWith("link:") }
        assertEquals(8_945_229L, app.store.musicFile(song)!!.length())
        assertTrue("${song.durationMs}", song.durationMs > 300_000)
        rule.waitUntilAtLeastOneExists(hasContentDescription("Downloaded"), 10_000)
        shot("6-audio-file")
    }

    @Test fun pasteAnArchiveAlbum() {
        paste("https://archive.org/details/12rec.017")
        rule.waitUntilAtLeastOneExists(hasContentDescription("Download 8,917"), 40_000)
        shot("7-archive-link")
        rule.onNodeWithContentDescription("Download 8,917").performClick()
        waitForSong { it.title == "8,917" }
    }

    @Test fun pasteAPodcast() {
        paste("https://www.nasa.gov/feeds/podcasts/curious-universe")
        rule.waitUntilAtLeastOneExists(hasContentDescription("Download ", substring = true), 60_000)
        rule.onNode(hasText("NASA's Curious Universe") and isHeading()).assertExists()
        SystemClock.sleep(3_000)
        shot("8-podcast")
        rule.onAllNodes(hasContentDescription("Download ", substring = true)).onFirst().performClick()
        val episode = waitForSong { it.id.startsWith("podcast:") }
        assertEquals("NASA's Curious Universe", episode.album)
        assertTrue(app.store.musicFile(episode)!!.length() > 1_000_000)
    }

    @Test fun shareAYouTubeLink() {
        val before = app.store.library.value.songs
        rule.activityRule.scenario.onActivity {
            it.startActivity(
                Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(it.packageName)
                    .putExtra(Intent.EXTRA_TEXT, "Watch this https://youtu.be/dQw4w9WgXcQ"),
            )
        }
        rule.waitUntilAtLeastOneExists(hasText("Open in YouTube") and hasClickAction(), 15_000)
        SystemClock.sleep(1_000)
        shot("9-youtube")
        assertEquals(before, app.store.library.value.songs)
    }

    private fun paste(link: String) {
        val tab = hasText("Add") and hasClickAction()
        rule.waitUntilAtLeastOneExists(tab, 10_000)
        rule.onNode(tab).performClick()
        rule.waitUntilAtLeastOneExists(hasText("Save music from a link"), 10_000)
        // The Discover search box can still be fading out.
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).performTextInput(link)
        rule.onNode(hasSetTextAction()).performImeAction()
    }

    private fun waitForSong(match: (Song) -> Boolean): Song {
        rule.waitUntil(150_000) { app.store.library.value.songs.any(match) }
        return app.store.library.value.songs.first(match)
    }

    private fun isHeading() = SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Heading)

    private fun shot(name: String) {
        rule.waitForIdle()
        val image = instrumentation.uiAutomation.takeScreenshot() ?: return
        File(app.getExternalFilesDir(null), "$name.png").outputStream()
            .use { image.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }
}
