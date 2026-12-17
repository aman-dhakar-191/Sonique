package io.github.amandhakar.sonique.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.amandhakar.sonique.library.Playlist
import io.github.amandhakar.sonique.playback.PlayerConnection
import io.github.amandhakar.sonique.source.Track

/** What a song's menu needs to offer "Add to playlist". */
internal class PlaylistActions(
    val playlists: List<Playlist>,
    val add: (playlistId: String, track: Track) -> Unit,
    val create: (name: String, track: Track) -> Unit,
)

internal val LocalPlaylistActions = compositionLocalOf<PlaylistActions?> { null }

@Composable
internal fun AddToPlaylistDialog(track: Track, actions: PlaylistActions, onDismiss: () -> Unit) {
    var naming by remember { mutableStateOf(actions.playlists.isEmpty()) }
    if (naming) {
        NewPlaylistDialog(onCreate = { actions.create(it, track); onDismiss() }, onDismiss = onDismiss)
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to playlist") },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                item {
                    Row(
                        Modifier.fillMaxWidth().clickable { naming = true }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Text("New playlist", modifier = Modifier.padding(start = 12.dp))
                    }
                }
                items(actions.playlists, key = { it.id }) { p ->
                    val already = p.tracks.any { it.id == track.id }
                    Text(
                        if (already) "${p.name} (already in it)" else p.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (already) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        modifier =
                            Modifier.fillMaxWidth().clickable(enabled = !already) {
                                actions.add(p.id, track)
                                onDismiss()
                            }.padding(vertical = 12.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
internal fun NewPlaylistDialog(onCreate: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New playlist") },
        text = { OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onCreate(name) }, enabled = name.isNotBlank()) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
internal fun DeletePlaylistDialog(name: String, onDelete: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete \"$name\"?") },
        text = { Text("The playlist goes away for good. The songs stay in your liked songs if you liked them.") },
        confirmButton = { TextButton(onClick = onDelete) { Text("Delete") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** The Library tab: your playlists, then liked songs. */
@Composable
internal fun LibraryScreen(
    playlists: List<Playlist>,
    liked: List<Track>,
    currentId: String?,
    onOpenPlaylist: (Playlist) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onPlayLiked: (Int) -> Unit,
    onToggleLike: (Track) -> Unit,
    player: PlayerConnection,
) {
    var creating by remember { mutableStateOf(false) }
    if (creating) NewPlaylistDialog(onCreate = { onCreatePlaylist(it); creating = false }, onDismiss = { creating = false })

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Playlists", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = { creating = true }) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Text("New", modifier = Modifier.padding(start = 4.dp))
                }
            }
        }
        if (playlists.isEmpty()) {
            item {
                Text(
                    "No playlists yet. Make one here, or add a song from its menu.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
        items(playlists, key = { "p/${it.id}" }) { p ->
            Row(
                Modifier.fillMaxWidth().clickable { onOpenPlaylist(p) }.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover(p.tracks.firstOrNull()?.artworkUrl, 52)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                    Text("${p.tracks.size} songs", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item { HorizontalDivider(Modifier.padding(top = 8.dp)) }
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Liked songs", style = MaterialTheme.typography.headlineSmall)
                    Text("${liked.size} songs", style = MaterialTheme.typography.bodyMedium)
                }
                if (liked.isNotEmpty()) {
                    FilledIconButton(onClick = { onPlayLiked(0) }) { Icon(Icons.Default.PlayArrow, contentDescription = "Play all") }
                }
            }
        }
        if (liked.isEmpty()) item { Message("Songs you like show up here. Tap the heart on any song.") }
        itemsIndexed(liked, key = { i, t -> "l/$i/${t.id}" }) { index, track ->
            TrackRow(
                track = track,
                playing = track.id == currentId,
                liked = true,
                onClick = { onPlayLiked(index) },
                onToggleLike = { onToggleLike(track) },
                player = player,
            )
        }
    }
}
