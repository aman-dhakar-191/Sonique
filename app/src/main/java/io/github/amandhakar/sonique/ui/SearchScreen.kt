package io.github.amandhakar.sonique.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

private enum class Filter(val label: String) { All("All"), Songs("Songs"), Artists("Artists"), Albums("Albums") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SearchScreen(vm: MainViewModel, likedIds: Set<String>, currentId: String?) {
    val state = vm.search
    val online by vm.online.collectAsState()
    val recent by vm.recentSearches.collectAsState()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var filter by rememberSaveable { mutableStateOf(Filter.All) }

    fun run(text: String) {
        // Hide the keyboard so the results can be seen.
        keyboard?.hide()
        focus.clearFocus()
        vm.search(text)
    }

    Column(Modifier.fillMaxSize().nestedScroll(scroll.nestedScrollConnection)) {
        ScreenTopBar("Search", scroll)
        if (!online) Banner("You're offline")
        OutlinedTextField(
            value = vm.query,
            onValueChange = { vm.query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            placeholder = { Text("Songs, artists, albums") },
            leadingIcon = { Icon(Symbols.Search, contentDescription = null) },
            trailingIcon = {
                if (vm.query.isNotEmpty()) {
                    IconButton(onClick = vm::clearSearch) { Icon(Symbols.Close, contentDescription = "Clear search") }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { run(vm.query) }),
            shape = MaterialTheme.shapes.small,
        )
        val query = state.searched
        val nothing = state.songs.isEmpty() && state.artists.isEmpty() && state.albums.isEmpty()
        when {
            state.loading -> LoadingSkeleton()
            state.error != null ->
                EmptyState(Symbols.CloudOff, state.error, button = "Try again") { run(query.orEmpty()) }
            query == null && recent.isEmpty() ->
                EmptyState(Symbols.Search, "Search YouTube Music to start listening.")
            query == null ->
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    item { SectionHeader("Recent searches") }
                    itemsIndexed(recent, key = { _, it -> it }) { _, text ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .animateItem()
                                .clickable { run(text) }
                                .heightIn(min = 56.dp)
                                .padding(start = 16.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Symbols.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(text, Modifier.weight(1f).padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyLarge)
                            IconButton(onClick = { vm.removeRecentSearch(text) }) {
                                Icon(Symbols.Close, contentDescription = "Remove $text from recent searches")
                            }
                        }
                    }
                }
            nothing ->
                EmptyState(Symbols.Search, "Nothing found for “$query”.", button = "Clear search", onClick = vm::clearSearch)
            else -> {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(Filter.entries) { _, f -> Chip(f.label, selected = filter == f) { filter = f } }
                }
                val all = filter == Filter.All
                // "All" is the best artist, a few songs, then albums; each section's "More" shows the rest.
                val artists = if (all) state.artists.take(1) else if (filter == Filter.Artists) state.artists else emptyList()
                val albums = if (all) state.albums.take(3) else if (filter == Filter.Albums) state.albums else emptyList()
                val songs = if (all) state.songs.take(5) else if (filter == Filter.Songs) state.songs else emptyList()
                if (artists.isEmpty() && albums.isEmpty() && songs.isEmpty()) {
                    EmptyState(Symbols.Search, "No ${filter.label.lowercase()} for “$query”.", button = "Show all") { filter = Filter.All }
                } else {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                        fun header(title: String, more: Filter) {
                            if (all) {
                                item(key = title) {
                                    SectionHeader(title) { TextButton(onClick = { filter = more }) { Text("More") } }
                                }
                            }
                        }
                        if (artists.isNotEmpty()) {
                            header("Artist", Filter.Artists)
                            itemsIndexed(artists, key = { i, a -> "a$i/${a.id}" }) { _, artist ->
                                CollectionRow(artist, onClick = { vm.openCollection(artist) })
                            }
                        }
                        if (songs.isNotEmpty()) {
                            header("Songs", Filter.Songs)
                            val keys = songs.listKeys()
                            itemsIndexed(songs, key = { i, _ -> keys[i] }) { _, track ->
                                TrackRow(
                                    track = track,
                                    playing = track.id == currentId,
                                    liked = track.id in likedIds,
                                    onClick = { vm.playWithRadio(track) },
                                    onToggleLike = { vm.toggleLike(track) },
                                )
                            }
                        }
                        if (albums.isNotEmpty()) {
                            header("Albums", Filter.Albums)
                            itemsIndexed(albums, key = { i, a -> "b$i/${a.id}" }) { _, album ->
                                CollectionRow(album, onClick = { vm.openCollection(album) })
                            }
                        }
                    }
                }
            }
        }
    }
}
