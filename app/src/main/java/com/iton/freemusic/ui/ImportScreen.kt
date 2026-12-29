package com.iton.freemusic.ui

import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iton.freemusic.data.LinkResult

@Composable
fun ImportScreen(model: MainViewModel, active: Boolean) {
    val link by model.link.collectAsStateWithLifecycle()
    val found = link.result as? LinkResult.Found
    if (found == null) {
        AddMusic(model, link)
    } else {
        BackHandler(active) { model.closeLink() }
        SongPage(
            model, found.title, found.artist, found.artUrl, found.note, found.songs,
            onBack = model::closeLink, podcast = found.podcast,
        )
    }
}

@Composable
private fun AddMusic(model: MainViewModel, link: LinkState) {
    val importing by model.importing.collectAsStateWithLifecycle()
    val wifiOnly by model.wifiOnly.collectAsStateWithLifecycle()
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        if (it.isNotEmpty()) model.importFiles(it)
    }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
        if (it != null) model.importFolder(it)
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(screenPadding()),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        ScreenTitle("Add music")
        LinkCard(model, link)
        Column(
            Modifier.fillMaxWidth().glass(RoundedCornerShape(28.dp)).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Add music you already have", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Songs are copied into the app, so they keep playing if you move the originals.",
                style = MaterialTheme.typography.bodyLarge, color = Quiet,
            )
            GlassButton(
                "Choose files", Icons.Rounded.AudioFile, { files.launch(arrayOf("audio/*")) },
                Modifier.fillMaxWidth(), enabled = importing == null,
            )
            GlassButton(
                "Choose a folder", Icons.Rounded.Folder, { folder.launch(null) },
                Modifier.fillMaxWidth(), enabled = importing == null,
            )
            importing?.let {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(it, style = MaterialTheme.typography.bodyMedium, color = Quiet)
            }
        }
        Row(
            Modifier.fillMaxWidth().glass(RoundedCornerShape(28.dp))
                .toggleable(wifiOnly, role = Role.Switch, onValueChange = model::setWifiOnly)
                .padding(22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Download on Wi-Fi only", style = MaterialTheme.typography.titleMedium)
                Text(
                    "New downloads wait until you're on Wi-Fi.",
                    style = MaterialTheme.typography.bodyMedium, color = Quiet,
                )
            }
            Switch(wifiOnly, null)
        }
    }
}

@Composable
private fun LinkCard(model: MainViewModel, link: LinkState) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    Column(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(28.dp)).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Save music from a link", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Works with free Internet Archive albums, audio files and podcast feeds.",
            style = MaterialTheme.typography.bodyLarge, color = Quiet,
        )
        SearchField(
            link.text, "Paste a link",
            onChange = model::setLink,
            onSearch = { model.openLink(link.text) },
            icon = Icons.Rounded.Link,
            clearLabel = "Clear link",
            keyboard = KeyboardOptions(
                autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go,
            ),
            onClear = model::closeLink,
        )
        if (link.text.isBlank()) {
            GlassButton(
                "Paste", Icons.Rounded.ContentPaste, { model.openLink(clipboardText(context)) },
                Modifier.fillMaxWidth(), primary = true,
            )
        } else {
            GlassButton(
                "Get music", Icons.Rounded.Download,
                {
                    focus.clearFocus()
                    model.openLink(link.text)
                },
                Modifier.fillMaxWidth(), primary = true, enabled = !link.checking,
            )
        }
        if (link.checking) LinearProgressIndicator(Modifier.fillMaxWidth())
        when (val result = link.result) {
            is LinkResult.Refused -> LinkMessage(result.reason)
            is LinkResult.OpenIn -> {
                LinkMessage("${result.app} doesn't allow downloads here. You can listen to it there instead.")
                GlassButton(
                    "Open in ${result.app}", Icons.AutoMirrored.Rounded.OpenInNew,
                    {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, result.url.toUri()))
                        } catch (_: ActivityNotFoundException) {
                            model.say("No app on this phone can open that link.")
                        }
                    },
                    Modifier.fillMaxWidth(),
                )
            }
            is LinkResult.Found, null -> Unit
        }
    }
}

@Composable
private fun LinkMessage(text: String) = Text(
    text, style = MaterialTheme.typography.bodyLarge,
    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
)

private fun clipboardText(context: Context): String =
    context.getSystemService(ClipboardManager::class.java).primaryClip
        ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
