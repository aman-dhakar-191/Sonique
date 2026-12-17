package io.github.amandhakar.sonique.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import io.github.amandhakar.sonique.source.CollectionRef
import io.github.amandhakar.sonique.source.Shelf
import io.github.amandhakar.sonique.source.ShelfItem

@Composable
internal fun HomeScreen(vm: MainViewModel, onSearch: () -> Unit, onSettings: () -> Unit) {
    val state = vm.home
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Sonique",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onSearch) { Icon(Icons.Default.Search, contentDescription = "Search") }
                IconButton(onClick = { vm.loadHome() }) { Icon(Icons.Default.Refresh, contentDescription = "Refresh") }
                IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, contentDescription = "Settings") }
            }
        }
        if (state.chips.isNotEmpty()) {
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(state.chips) { _, chip ->
                        FilterChip(
                            selected = state.chip == chip,
                            onClick = { vm.selectChip(chip) },
                            label = { Text(chip.title) },
                        )
                    }
                }
            }
        }
        when {
            state.loading && state.feed == null ->
                item { Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { CircularProgressIndicator() } }
            state.error != null ->
                item {
                    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(state.error, style = MaterialTheme.typography.bodyLarge)
                        TextButton(onClick = { vm.loadHome() }) { Text("Try again") }
                    }
                }
            else -> {
                if (state.loading) {
                    item { Box(Modifier.fillMaxWidth().padding(8.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp)) } }
                }
                val shelves = state.feed?.shelves.orEmpty()
                if (shelves.isEmpty() && !state.loading) item { Message("Nothing here right now. Try a mood above or search.") }
                itemsIndexed(shelves) { _, shelf -> ShelfRow(shelf, onItem = { vm.onShelfItem(shelf, it) }) }
            }
        }
    }
}

/** A titled row of cards. Shelves of many songs show as a list you scroll sideways, like Quick picks. */
@Composable
internal fun ShelfRow(shelf: Shelf, onItem: (ShelfItem) -> Unit) {
    Column(Modifier.padding(top = 20.dp)) {
        shelf.title?.let {
            Text(
                it,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        val allSongs = shelf.items.all { it is ShelfItem.Song }
        if (allSongs && shelf.items.size >= 6) {
            val rows = 4
            LazyHorizontalGrid(
                rows = GridCells.Fixed(rows),
                modifier = Modifier.fillMaxWidth().height((rows * 64).dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(shelf.items) { _, item ->
                    val track = (item as ShelfItem.Song).track
                    Row(
                        Modifier.width(300.dp).height(64.dp).clickable { onItem(item) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Cover(track.artworkUrl, 52)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                track.artist,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(shelf.items) { _, item -> ShelfCard(item, onClick = { onItem(item) }) }
            }
        }
    }
}

@Composable
private fun ShelfCard(item: ShelfItem, onClick: () -> Unit) {
    val title: String
    val subtitle: String?
    val artwork: String?
    var round = false
    when (item) {
        is ShelfItem.Song -> {
            title = item.track.title
            subtitle = item.track.artist
            artwork = item.track.artworkUrl
        }
        is ShelfItem.Collection -> {
            title = item.ref.title
            subtitle = item.ref.subtitle
            artwork = item.ref.artworkUrl
            round = item.ref.kind == CollectionRef.Kind.ARTIST
        }
    }
    Column(Modifier.width(148.dp).clickable(onClick = onClick)) {
        AsyncImage(
            model = artwork,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier =
                Modifier
                    .size(148.dp)
                    .clip(if (round) CircleShape else RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Text(
            title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(top = 6.dp),
        )
        subtitle?.let {
            Text(
                it,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
