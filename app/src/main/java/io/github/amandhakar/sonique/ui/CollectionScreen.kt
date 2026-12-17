package io.github.amandhakar.sonique.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import io.github.amandhakar.sonique.source.Artwork
import io.github.amandhakar.sonique.source.CollectionRef
import io.github.amandhakar.sonique.source.LOCAL_PLAYLISTS
import io.github.amandhakar.sonique.source.Track

@Composable
internal fun CollectionScreen(
    state: CollectionUiState,
    vm: MainViewModel,
    likedIds: Set<String>,
    currentId: String?,
    onDelete: (() -> Unit)? = null,
    onRemove: ((Track) -> Unit)? = null,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete && onDelete != null) {
        DeletePlaylistDialog(state.ref.title, onDelete = { confirmDelete = false; onDelete() }, onDismiss = { confirmDelete = false })
    }
    val ref = state.ref
    val tracks = state.page?.tracks.orEmpty()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            IconButton(onClick = vm::closeCollection, modifier = Modifier.padding(4.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                AsyncImage(
                    model = Artwork.large(ref.artworkUrl),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier =
                        Modifier
                            .size(200.dp)
                            .clip(if (ref.kind == CollectionRef.Kind.ARTIST) CircleShape else RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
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
                        Button(onClick = { vm.playTracks(tracks) }) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Play")
                        }
                        OutlinedButton(onClick = { vm.playTracks(tracks, shuffle = true) }) { Text("Shuffle") }
                    }
                }
                if (onDelete != null) {
                    TextButton(onClick = { confirmDelete = true }) { Text("Delete playlist") }
                }
            }
        }
        when {
            state.loading ->
                item { Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { CircularProgressIndicator() } }
            state.error != null ->
                item {
                    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(state.error, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                        if (ref.sourceId != LOCAL_PLAYLISTS) TextButton(onClick = {
                            vm.closeCollection()
                            vm.openCollection(ref)
                        }) { Text("Try again") }
                    }
                }
            else -> {
                if (tracks.isEmpty()) item { Message("No songs here.") }
                itemsIndexed(tracks, key = { i, t -> "$i/${t.id}" }) { index, track ->
                    TrackRow(
                        track = track,
                        playing = track.id == currentId,
                        liked = track.id in likedIds,
                        onClick = { vm.playTracks(tracks, index) },
                        onToggleLike = { vm.toggleLike(track) },
                        player = vm.player,
                        onRemove = onRemove?.let { remove -> { remove(track) } },
                    )
                }
                itemsIndexed(state.page?.shelves.orEmpty()) { _, shelf ->
                    ShelfRow(shelf, onItem = { vm.onShelfItem(shelf, it) })
                }
            }
        }
    }
}
