package io.github.amandhakar.sonique.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import io.github.amandhakar.sonique.clips.PhoneSong
import io.github.amandhakar.sonique.library.Playlist
import io.github.amandhakar.sonique.source.Track
import kotlinx.coroutines.launch

internal class SongSheetActions(
    val toggleLike: (Track) -> Unit,
    val playNext: (Track) -> Unit,
    val addToQueue: (Track) -> Unit,
    val addToPlaylist: (Playlist, Track) -> Unit,
    val newPlaylist: (String, Track) -> Unit,
    val removeFromPlaylist: (String, Track) -> Unit,
    val goToArtist: (Track) -> Unit,
    val goToAlbum: (Track) -> Unit,
    val makeClip: (PhoneSong) -> Unit,
)

/** Everything you can do with a song, in one sheet within thumb reach. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SongSheet(
    menu: SongMenu,
    liked: Boolean,
    playlists: List<Playlist>,
    actions: SongSheetActions,
    /** The same song as a file on the phone; only that can be clipped. */
    file: PhoneSong?,
    onDismiss: () -> Unit,
) {
    val track = menu.track
    var picking by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val view = LocalView.current

    fun close(then: () -> Unit = {}) {
        scope.launch {
            sheet.hide()
            onDismiss()
            then()
        }
    }

    if (naming) {
        NameDialog(
            title = "New playlist",
            confirm = "Create",
            taken = playlists.map { it.name },
            onConfirm = { name ->
                naming = false
                view.confirmHaptic()
                close { actions.newPlaylist(name, track) }
            },
            onDismiss = { naming = false },
        )
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(track.artworkUrl, 52.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                Text(
                    track.artist,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalDivider()
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding()) {
            if (picking) {
                item { SheetItem(Symbols.Add, "New playlist") { naming = true } }
                items(playlists, key = { it.id }) { playlist ->
                    val already = playlist.tracks.any { it.id == track.id }
                    SheetItem(
                        Symbols.QueueMusic,
                        if (already) "${playlist.name} (already in it)" else playlist.name,
                        enabled = !already,
                    ) {
                        view.confirmHaptic()
                        close { actions.addToPlaylist(playlist, track) }
                    }
                }
            } else {
                item {
                    SheetItem(
                        if (liked) Symbols.FavoriteFilled else Symbols.Favorite,
                        if (liked) "Remove from liked songs" else "Like",
                    ) {
                        if (!liked) view.confirmHaptic()
                        close { actions.toggleLike(track) }
                    }
                }
                item { SheetItem(Symbols.PlaylistPlay, "Play next") { close { actions.playNext(track) } } }
                item { SheetItem(Symbols.AddToQueue, "Add to queue") { close { actions.addToQueue(track) } } }
                item { SheetItem(Symbols.PlaylistAdd, "Add to playlist") { picking = true } }
                item {
                    SheetItem(
                        Symbols.MusicNote,
                        "Make a clip",
                        enabled = file != null,
                        note = if (file != null) "Uses the file on your phone" else "YouTube Music songs can't be clipped",
                    ) {
                        file?.let { close { actions.makeClip(it) } }
                    }
                }
                menu.playlistId?.let { playlistId ->
                    item {
                        SheetItem(Symbols.PlaylistRemove, "Remove from this playlist") {
                            close { actions.removeFromPlaylist(playlistId, track) }
                        }
                    }
                }
                if (track.artistId != null) {
                    item { SheetItem(Symbols.Artist, "Go to artist") { close { actions.goToArtist(track) } } }
                }
                if (track.albumId != null) {
                    item { SheetItem(Symbols.Album, "Go to album") { close { actions.goToAlbum(track) } } }
                }
            }
        }
    }
}

@Composable
private fun SheetItem(icon: ImageVector, label: String, enabled: Boolean = true, note: String? = null, onClick: () -> Unit) {
    val color = MaterialTheme.colorScheme.onSurface.let { if (enabled) it else it.copy(alpha = 0.38f) }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = color)
        Column(Modifier.padding(start = 16.dp)) {
            Text(label, color = color, style = MaterialTheme.typography.bodyLarge)
            note?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

/** Names a playlist. The keyboard opens with it. */
@Composable
internal fun NameDialog(
    title: String,
    confirm: String,
    taken: List<String>,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    initial: String = "",
) {
    var name by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    val focus = remember { FocusRequester() }
    val trimmed = name.text.trim()
    val duplicate = !trimmed.equals(initial.trim(), ignoreCase = true) && taken.any { it.trim().equals(trimmed, ignoreCase = true) }
    val valid = trimmed.isNotEmpty() && !duplicate
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Name") },
                singleLine = true,
                isError = duplicate,
                supportingText = if (duplicate) ({ Text("A playlist with this name already exists.") }) else null,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (valid) onConfirm(trimmed) }),
                modifier = Modifier.focusRequester(focus),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(trimmed) }, enabled = valid) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
internal fun DeletePlaylistDialog(name: String, onDelete: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete \"$name\"?") },
        text = { Text("The playlist goes away for good. The songs stay in your liked songs if you liked them.") },
        confirmButton = {
            Button(
                onClick = onDelete,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
            ) { Text("Delete playlist") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
