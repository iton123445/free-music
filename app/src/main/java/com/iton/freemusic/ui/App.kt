package com.iton.freemusic.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.iton.freemusic.playback.PlayerState
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

enum class Tab(val label: String, val icon: ImageVector) {
    Discover("Discover", Icons.Rounded.Explore),
    Library("Library", Icons.Rounded.LibraryMusic),
    Import("Add", Icons.Rounded.Add),
}

@Composable
fun App(model: MainViewModel = viewModel()) {
    var tab by rememberSaveable { mutableStateOf(Tab.Discover) }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    val player by model.player.state.collectAsStateWithLifecycle()
    val behindDock = remember { HazeState() }
    val snackbar = remember { SnackbarHostState() }
    val screens = rememberSaveableStateHolder()

    LaunchedEffect(Unit) { model.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(Unit) {
        model.shared.collect {
            playerOpen = false
            tab = Tab.Import
        }
    }
    LaunchedEffect(player.current == null) { if (player.current == null) playerOpen = false }

    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().hazeSource(behindDock)) {
                Backdrop(player.current?.art)
                Crossfade(tab, label = "tab") { shown ->
                    screens.SaveableStateProvider(shown.name) {
                        when (shown) {
                            Tab.Discover -> DiscoverScreen(model, active = !playerOpen)
                            Tab.Library -> LibraryScreen(model, active = !playerOpen) { tab = it }
                            Tab.Import -> ImportScreen(model, active = !playerOpen)
                        }
                    }
                }
            }
            Dock(
                tab, player, behindDock,
                onTab = {
                    if (it == Tab.Discover && tab == Tab.Discover) model.closeAlbum()
                    if (it == Tab.Import && tab == Tab.Import) model.closeLink()
                    tab = it
                },
                onOpen = { playerOpen = true },
                onToggle = model.player::toggle,
                onNext = model.player::next,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
            AnimatedVisibility(
                playerOpen && player.current != null,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                BackHandler { playerOpen = false }
                PlayerScreen(model, player) { playerOpen = false }
            }
            SnackbarHost(
                snackbar,
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
                    .padding(bottom = if (playerOpen) 16.dp else 160.dp),
            )
        }
    }
}

/** The mini player and the tabs, floating on one sheet of frosted glass. */
@Composable
private fun Dock(
    tab: Tab,
    player: PlayerState,
    behind: HazeState,
    onTab: (Tab) -> Unit,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.navigationBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp)
            .widthIn(max = 520.dp).fillMaxWidth()
            .frosted(behind, RoundedCornerShape(30.dp))
            .padding(8.dp),
    ) {
        AnimatedVisibility(
            player.current != null,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            // Keeps the last song on show while the row slides away.
            val last = remember { mutableStateOf(player.current) }
            player.current?.let { last.value = it }
            val song = last.value ?: return@AnimatedVisibility
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                    .clickable(onClickLabel = "Open player", onClick = onOpen).padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover(song.art, 46.dp, corner = 16.dp)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(song.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(song.artist, style = MaterialTheme.typography.bodyMedium, color = Quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onToggle) {
                    Icon(
                        if (player.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        if (player.playing) "Pause" else "Play",
                    )
                }
                IconButton(onNext) { Icon(Icons.Rounded.SkipNext, "Next song") }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Tab.entries.forEach { item ->
                val color = if (item == tab) Apricot else Color.White.copy(alpha = 0.78f)
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(22.dp))
                        .selectable(item == tab, role = Role.Tab) { onTab(item) }
                        .heightIn(min = 54.dp).padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(item.icon, null, tint = color)
                    Text(item.label, style = MaterialTheme.typography.labelMedium, color = color)
                }
            }
        }
    }
}
