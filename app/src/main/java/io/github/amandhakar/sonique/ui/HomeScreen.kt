package io.github.amandhakar.sonique.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.amandhakar.sonique.source.CollectionRef
import io.github.amandhakar.sonique.source.Shelf
import io.github.amandhakar.sonique.source.ShelfItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeScreen(vm: MainViewModel, onSettings: () -> Unit) {
    val state = vm.home
    val online by vm.online.collectAsState()
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Sonique", scroll, titleColor = MaterialTheme.colorScheme.primary) {
            IconButton(onClick = { vm.loadHome() }) { Icon(Symbols.Refresh, contentDescription = "Refresh") }
            IconButton(onClick = onSettings) { Icon(Symbols.Settings, contentDescription = "Settings") }
        }
        if (!online) Banner("You're offline")
        PullToRefreshBox(
            isRefreshing = state.loading && state.feed != null,
            onRefresh = { vm.loadHome() },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                Modifier.fillMaxSize().nestedScroll(scroll.nestedScrollConnection),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                if (state.chips.isNotEmpty()) {
                    item(key = "chips") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            itemsIndexed(state.chips) { _, chip ->
                                Chip(chip.title, selected = state.chip == chip) { vm.selectChip(chip) }
                            }
                        }
                    }
                }
                val feed = state.feed
                when {
                    feed == null && state.loading -> item(key = "loading") { LoadingSkeleton() }
                    feed == null && state.error != null ->
                        item(key = "error") {
                            EmptyState(Symbols.CloudOff, state.error, button = "Try again") { vm.loadHome() }
                        }
                    else -> {
                        // A refresh that failed keeps what was there and says so above it.
                        state.error?.let { error ->
                            item(key = "banner") { Banner(error, button = "Try again") { vm.loadHome() } }
                        }
                        val shelves = feed?.shelves.orEmpty()
                        if (shelves.isEmpty() && !state.loading) {
                            item(key = "empty") {
                                EmptyState(Symbols.MusicNote, "Nothing here right now.", button = "Try again") { vm.loadHome(null) }
                            }
                        }
                        itemsIndexed(shelves) { _, shelf -> ShelfRow(shelf, onItem = { vm.onShelfItem(shelf, it) }) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        shape = CircleShape,
        colors =
            FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primary,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            ),
    )
}

/** A titled row of cards. Shelves of many songs show as a list you scroll sideways, like Quick picks. */
@Composable
internal fun ShelfRow(shelf: Shelf, onItem: (ShelfItem) -> Unit) {
    val openMenu = LocalSongMenu.current
    Column {
        shelf.title?.let { SectionHeader(it) }
        val allSongs = shelf.items.all { it is ShelfItem.Song }
        if (allSongs && shelf.items.size >= 6) {
            val rows = 4
            // Rows grow with the system font size, so large text is never cut off.
            val rowHeight = 64.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            LazyHorizontalGrid(
                rows = GridCells.Fixed(rows),
                modifier = Modifier.fillMaxWidth().height(rowHeight * rows),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(shelf.items) { _, item ->
                    val track = (item as ShelfItem.Song).track
                    Row(
                        Modifier
                            .width(300.dp)
                            .height(rowHeight)
                            .pressable(onClick = { onItem(item) }, onLongClick = { openMenu(SongMenu(track)) }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Cover(track.artworkUrl, 52.dp)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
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
    val openMenu = LocalSongMenu.current
    val title: String
    val subtitle: String?
    val artwork: String?
    var round = false
    var onLongClick: (() -> Unit)? = null
    when (item) {
        is ShelfItem.Song -> {
            title = item.track.title
            subtitle = item.track.artist
            artwork = item.track.artworkUrl
            onLongClick = { openMenu(SongMenu(item.track)) }
        }
        is ShelfItem.Collection -> {
            title = item.ref.title
            subtitle = item.ref.subtitle
            artwork = item.ref.artworkUrl
            round = item.ref.kind == CollectionRef.Kind.ARTIST
        }
    }
    Column(Modifier.width(148.dp).pressable(onClick, onLongClick)) {
        Cover(artwork, 148.dp, shape = if (round) CircleShape else RoundedCornerShape(16.dp))
        Text(
            title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(top = 8.dp),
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
