package com.iton.freemusic.ui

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun ImportScreen(model: MainViewModel) {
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
        ScreenTitle("Import")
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
                Modifier.fillMaxWidth(), primary = true, enabled = importing == null,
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
