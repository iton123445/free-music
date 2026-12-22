package com.iton.freemusic

import android.graphics.Bitmap
import android.os.PowerManager
import android.os.SystemClock
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The whole point of the app, against the real catalog: find, download, play, screen off. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class JourneyTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.musicApp

    @Test fun findDownloadAndPlayWithTheScreenOff() {
        rule.waitUntilExactlyOneExists(hasText("Discover") and hasClickAction(), 10_000)
        SystemClock.sleep(6_000)
        shot("1-discover")

        rule.onNode(hasSetTextAction()).performTextInput("tupolev ep")
        rule.onNode(hasSetTextAction()).performImeAction()
        val result = hasText("Tupolev EP", substring = true) and hasClickAction()
        rule.waitUntilAtLeastOneExists(result, 40_000)
        rule.onAllNodes(result).onFirst().performClick()

        rule.waitUntilAtLeastOneExists(hasContentDescription("Download 8,917"), 40_000)
        shot("2-album")
        rule.onNodeWithContentDescription("Download 8,917").performClick()
        rule.waitUntil(120_000) { app.store.library.value.songs.isNotEmpty() }
        val song = app.store.library.value.songs.single()
        assertTrue(app.store.musicFile(song)!!.length() > 3_000_000)

        rule.onNodeWithText("Library").performClick()
        rule.waitUntilAtLeastOneExists(hasText("8,917") and hasClickAction(), 10_000)
        rule.onAllNodesWithText("8,917").onFirst().performClick()
        rule.waitUntil(20_000) { position() > 1_000 }
        // Animations only move when the test advances its own clock.
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
        SystemClock.sleep(500)
        shot("3-library")

        rule.onNode(hasText("Tupolev") and hasText("8,917") and hasClickLabel("Open player")).performClick()
        rule.waitUntilAtLeastOneExists(hasContentDescription("Close player"), 10_000)
        SystemClock.sleep(1_500)
        shot("4-player")

        shell("input keyevent KEYCODE_SLEEP")
        SystemClock.sleep(3_000)
        val power = app.getSystemService(PowerManager::class.java)
        assertFalse("screen should be off", power.isInteractive)
        val before = position()
        SystemClock.sleep(15_000)
        val played = position() - before
        shell("input keyevent KEYCODE_WAKEUP")
        assertTrue("played $played ms in 15 s with the screen off", played in 12_000..18_000)
    }

    private fun position(): Long {
        var ms = 0L
        instrumentation.runOnMainSync { ms = app.player.positionMs }
        return ms
    }

    private fun hasClickAction() = androidx.compose.ui.test.hasClickAction()

    private fun hasClickLabel(label: String) =
        androidx.compose.ui.test.SemanticsMatcher("click label is $label") {
            it.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsActions.OnClick) { null }?.label == label
        }

    private fun shell(command: String) {
        instrumentation.uiAutomation.executeShellCommand(command).close()
    }

    private fun shot(name: String) {
        val file = File(app.getExternalFilesDir(null), "$name.png")
        val image = instrumentation.uiAutomation.takeScreenshot() ?: return
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }
}
