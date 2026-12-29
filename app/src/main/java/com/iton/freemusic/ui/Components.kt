package com.iton.freemusic.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

/** Room for the status bar above and the floating dock below. */
@Composable
fun screenPadding(): PaddingValues {
    val safe = WindowInsets.safeDrawing.asPaddingValues()
    return PaddingValues(
        start = 20.dp, end = 20.dp,
        top = safe.calculateTopPadding() + 20.dp,
        bottom = safe.calculateBottomPadding() + 190.dp,
    )
}

@Composable
fun ScreenTitle(text: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            Spacer(Modifier.width(4.dp))
        }
        Text(
            text,
            style = if (onBack == null) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.headlineSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        actions()
    }
}

@Composable
fun Cover(art: Any?, size: Dp, modifier: Modifier = Modifier, corner: Dp = 12.dp) {
    Cover(art, modifier.size(size), corner)
}

@Composable
fun Cover(art: Any?, modifier: Modifier, corner: Dp = 12.dp) {
    Box(
        modifier.clip(RoundedCornerShape(corner)).background(Color.White.copy(alpha = 0.10f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.MusicNote, null, tint = Color.White.copy(alpha = 0.45f))
        AsyncImage(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

/** One line in a list: cover, two lines of text and whatever goes at the end. */
@Composable
fun MediaRow(
    title: String,
    subtitle: String,
    art: Any?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    end: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (active) Color.White.copy(alpha = 0.10f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Cover(art, 52.dp)
        Column(Modifier.weight(1f)) {
            Text(
                title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium,
                color = if (active) Apricot else Color.White,
            )
            Text(
                subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium, color = Quiet,
            )
        }
        end()
    }
}

@Composable
fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = CircleShape
    Box(
        Modifier
            .then(if (selected) Modifier.clip(shape).background(Color.White) else Modifier.glass(shape))
            .clickable(role = Role.Tab, onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (selected) Night else Color.White)
    }
}

/** The main action is solid white, everything else is glass. */
@Composable
fun GlassButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(18.dp)
    val color = when {
        !enabled -> Color.White.copy(alpha = 0.4f)
        primary -> Night
        else -> Color.White
    }
    Row(
        modifier
            .then(if (primary && enabled) Modifier.clip(shape).background(Color.White) else Modifier.glass(shape))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

@Composable
fun SearchField(
    value: String,
    hint: String,
    onChange: (String) -> Unit,
    onSearch: () -> Unit = {},
    icon: ImageVector = Icons.Rounded.Search,
    clearLabel: String = "Clear search",
    keyboard: KeyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    onClear: () -> Unit,
) {
    val focus = LocalFocusManager.current
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White),
        cursorBrush = SolidColor(Apricot),
        keyboardOptions = keyboard,
        keyboardActions = KeyboardActions { focus.clearFocus(); onSearch() },
        modifier = Modifier.fillMaxWidth(),
    ) { field ->
        Row(
            Modifier.glass(RoundedCornerShape(18.dp)).heightIn(min = 54.dp).padding(start = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = Quiet)
            Box(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                if (value.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = Quiet)
                field()
            }
            if (value.isNotEmpty()) {
                IconButton({ focus.clearFocus(); onClear() }) { Icon(Icons.Rounded.Close, clearLabel) }
            }
        }
    }
}

/** Shown in place of a list that is empty or did not load. */
@Composable
fun Notice(title: String, text: String, button: @Composable () -> Unit = {}) {
    Column(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(28.dp)).padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(text, style = MaterialTheme.typography.bodyLarge, color = Quiet, textAlign = TextAlign.Center)
        button()
    }
}
