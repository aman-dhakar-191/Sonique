package io.github.amandhakar.sonique.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.amandhakar.sonique.source.Artwork
import io.github.amandhakar.sonique.source.CollectionRef
import io.github.amandhakar.sonique.source.LOCAL_PLAYLISTS

/** A playlist, album or artist. [playlistId] is set for a playlist kept on the phone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CollectionScreen(
    state: CollectionUiState,
    vm: MainViewModel,
    likedIds: Set<String>,
    currentId: String?,
    playlistId: String? = null,
    takenNames: List<String> = emptyList(),
    onRetry: () -> Unit = {},
) {
    var confirmDelete by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    val ref = state.ref
    if (confirmDelete && playlistId != null) {
        DeletePlaylistDialog(
            ref.title,
            onDelete = {
                confirmDelete = false
                vm.deletePlaylist(playlistId)
            },
            onDismiss = { confirmDelete = false },
        )
    }
    if (renaming && playlistId != null) {
        NameDialog(
            title = "Rename playlist",
            confirm = "Rename",
            taken = takenNames,
            initial = ref.title,
            onConfirm = {
                renaming = false
                vm.renamePlaylist(playlistId, it)
            },
            onDismiss = { renaming = false },
        )
    }
    val tracks = state.page?.tracks.orEmpty()
    val list = rememberLazyListState()
    // The name moves into the bar once the header has scrolled away.
    val pastTitle = with(LocalDensity.current) { 240.dp.toPx() }
    val titleInBar by remember(pastTitle) {
        derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > pastTitle }
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { if (titleInBar) Text(ref.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = {
                IconButton(onClick = vm::closeCollection) { Icon(Symbols.ArrowBack, contentDescription = "Back") }
            },
            actions = {
                if (playlistId != null) {
                    IconButton(onClick = { renaming = true }) { Icon(Symbols.Edit, contentDescription = "Rename playlist") }
                }
            },
            colors =
                TopAppBarDefaults.topAppBarColors(
                    containerColor =
                        if (titleInBar) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.background,
                ),
        )
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "header") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Cover(
                        Artwork.large(ref.artworkUrl),
                        200.dp,
                        shape = if (ref.kind == CollectionRef.Kind.ARTIST) CircleShape else RoundedCornerShape(16.dp),
                    )
                    Text(
                        ref.title,
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                    ref.subtitle?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    state.page?.description?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    if (tracks.isNotEmpty()) {
                        Row(Modifier.padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = { vm.playTracks(tracks) }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Icon(Symbols.PlayArrowFilled, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Play")
                            }
                            FilledTonalButton(
                                onClick = { vm.playTracks(tracks, shuffle = true) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Icon(Symbols.Shuffle, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Shuffle")
                            }
                        }
                    }
                }
            }
            when {
                state.loading -> item(key = "loading") { LoadingSkeleton() }
                state.error != null ->
                    item(key = "error") {
                        if (ref.sourceId == LOCAL_PLAYLISTS) {
                            EmptyState(Symbols.Error, state.error, button = "Back", onClick = vm::closeCollection)
                        } else {
                            EmptyState(Symbols.CloudOff, state.error, button = "Try again", onClick = onRetry)
                        }
                    }
                else -> {
                    if (tracks.isEmpty() && state.page?.shelves.orEmpty().isEmpty()) {
                        item(key = "empty") {
                            EmptyState(Symbols.MusicNote, "No songs here yet", button = "Back", onClick = vm::closeCollection)
                        }
                    }
                    val keys = tracks.listKeys()
                    itemsIndexed(tracks, key = { i, _ -> keys[i] }) { index, track ->
                        TrackRow(
                            track = track,
                            playing = track.id == currentId,
                            liked = track.id in likedIds,
                            onClick = { vm.playTracks(tracks, index) },
                            onToggleLike = { vm.toggleLike(track) },
                            playlistId = playlistId,
                            modifier = Modifier.animateItem(),
                        )
                    }
                    itemsIndexed(state.page?.shelves.orEmpty()) { _, shelf ->
                        ShelfRow(shelf, onItem = { vm.onShelfItem(shelf, it) })
                    }
                }
            }
            // The one destructive act sits alone at the bottom, in red, and asks first.
            if (playlistId != null) {
                item(key = "delete") {
                    Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        TextButton(
                            onClick = { confirmDelete = true },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) { Text("Delete playlist") }
                    }
                }
            }
        }
    }
}
