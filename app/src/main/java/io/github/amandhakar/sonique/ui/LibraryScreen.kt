package io.github.amandhakar.sonique.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import io.github.amandhakar.sonique.library.Playlist
import io.github.amandhakar.sonique.source.CollectionRef
import io.github.amandhakar.sonique.source.LOCAL_PLAYLISTS
import io.github.amandhakar.sonique.source.Track

/** The Library tab: your playlists, then liked songs. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryScreen(
    vm: MainViewModel,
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
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Column(Modifier.fillMaxSize().nestedScroll(scroll.nestedScrollConnection)) {
        ScreenTopBar("Library", scroll)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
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
