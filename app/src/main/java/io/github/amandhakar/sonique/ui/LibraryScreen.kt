package io.github.amandhakar.sonique.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import io.github.amandhakar.sonique.clips.Clip
import io.github.amandhakar.sonique.clips.Ringtones
import io.github.amandhakar.sonique.clips.SoundUse
import io.github.amandhakar.sonique.library.Playlist
import io.github.amandhakar.sonique.source.CollectionRef
import io.github.amandhakar.sonique.source.LOCAL_PLAYLISTS
import io.github.amandhakar.sonique.source.Track

/** The Library tab: your playlists, then liked songs. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryScreen(
    vm: MainViewModel,
    clipVm: ClipViewModel,
    playlists: List<Playlist>,
    liked: List<Track>,
    currentId: String?,
    onFindSongs: () -> Unit,
) {
    var creating by remember { mutableStateOf(false) }
    if (creating) {
        NameDialog(
            title = "New playlist",
            confirm = "Create",
            taken = playlists.map { it.name },
            onConfirm = {
                vm.createPlaylist(it)
                creating = false
            },
            onDismiss = { creating = false },
        )
    }
    val scroll = rememberTitleScroll()
    val clips by clipVm.clips.collectAsState()
    var deleting by remember { mutableStateOf<Clip?>(null) }
    deleting?.let { clip ->
        DeleteClipDialog(
            clip.name,
            onDelete = {
                clipVm.delete(clip)
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }

    Column(Modifier.fillMaxSize().nestedScroll(scroll.nestedScrollConnection)) {
        ScreenTopBar("Library", scroll)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "clips") { SectionHeader("Clips") }
            items(clips, key = { "c/${it.id}" }) { clip ->
                ClipRow(clip, onClick = { clipVm.openClip(clip) }, onDelete = { deleting = clip }, Modifier.animateItem())
            }
            item(key = "new-clip") {
                Button(
                    onClick = clipVm::newClip,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).heightIn(min = 48.dp),
                ) {
                    Icon(Symbols.Add, contentDescription = null)
                    Text("New clip")
                }
            }
            item(key = "playlists") {
                SectionHeader("Playlists") {
                    if (playlists.isNotEmpty()) {
                        TextButton(onClick = { creating = true }) {
                            Icon(Symbols.Add, contentDescription = null)
                            Text("New playlist")
                        }
                    }
                }
            }
            if (playlists.isEmpty()) {
                item(key = "no-playlists") {
                    EmptyState(Symbols.QueueMusic, "No playlists yet", button = "New playlist") { creating = true }
                }
            }
            itemsIndexed(playlists, key = { _, p -> "p/${p.id}" }) { _, p ->
                CollectionRow(
                    CollectionRef(
                        LOCAL_PLAYLISTS,
                        CollectionRef.Kind.PLAYLIST,
                        p.id,
                        p.name,
                        artworkUrl = p.tracks.firstOrNull()?.artworkUrl,
                    ),
                    onClick = { vm.openPlaylist(p) },
                    subtitle = songCount(p.tracks.size),
                    modifier = Modifier.animateItem(),
                )
            }
            item(key = "liked") {
                SectionHeader("Liked songs") {
                    if (liked.isNotEmpty()) {
                        Button(onClick = { vm.playLiked(0) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Icon(Symbols.PlayArrowFilled, contentDescription = null)
                            Text("Play all")
                        }
                    }
                }
            }
            if (liked.isEmpty()) {
                item(key = "no-liked") {
                    EmptyState(Symbols.Favorite, "No liked songs yet", button = "Find songs", onClick = onFindSongs)
                }
            }
            val keys = liked.listKeys()
            itemsIndexed(liked, key = { i, _ -> "l/${keys[i]}" }) { index, track ->
                TrackRow(
                    track = track,
                    playing = track.id == currentId,
                    liked = true,
                    onClick = { vm.playLiked(index) },
                    onToggleLike = { vm.toggleLike(track) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

/** A saved clip: a tap opens it, the menu deletes it. */
@Composable
private fun ClipRow(clip: Clip, onClick: () -> Unit, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val used = SoundUse.entries.firstOrNull { Ringtones.isCurrent(context, clip, it) }
    Row(
        modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 68.dp)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SoundTile()
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(clip.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            Text(
                listOfNotNull(clipSummary(clip), used?.let { "your ${it.label}" }).joinToString(" · "),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Symbols.MoreVert, contentDescription = "Options for ${clip.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Delete") }, onClick = {
                    menu = false
                    onDelete()
                })
            }
        }
    }
}

@Composable
private fun DeleteClipDialog(name: String, onDelete: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete \"$name\"?") },
        text = { Text("The clip goes away for good. A sound you already set from it keeps working.") },
        confirmButton = {
            Button(
                onClick = onDelete,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
            ) { Text("Delete clip") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
