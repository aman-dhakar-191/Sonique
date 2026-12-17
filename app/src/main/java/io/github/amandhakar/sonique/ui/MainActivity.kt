package io.github.amandhakar.sonique.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import io.github.amandhakar.sonique.source.CollectionPage
import io.github.amandhakar.sonique.source.LOCAL_PLAYLISTS
import io.github.amandhakar.sonique.playback.PlayerConnection
import io.github.amandhakar.sonique.playback.PlayerUiState
import io.github.amandhakar.sonique.source.Artwork
import io.github.amandhakar.sonique.source.Track
import io.github.amandhakar.sonique.source.formatDuration
import io.github.amandhakar.sonique.ui.theme.SoniqueTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { SoniqueTheme { SoniqueApp() } }
    }
}

private enum class Tab(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Default.Home),
    Search("Search", Icons.Default.Search),
    Library("Library", Icons.Default.Favorite),
}

@Composable
private fun SoniqueApp(vm: MainViewModel = viewModel()) {
    val playerState by vm.player.state.collectAsState()
    val liked by vm.liked.collectAsState()
    val likedIds = remember(liked) { liked.mapTo(HashSet()) { it.id } }
    val playlists by vm.playlists.collectAsState()
    val playlistActions =
        remember(playlists) {
            PlaylistActions(
                playlists = playlists,
                add = { id, track -> vm.addToPlaylist(id, track) },
                create = { name, track -> vm.createPlaylist(name, listOf(track)) },
            )
        }
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    AskForNotifications()

    LaunchedEffect(playerState.error) {
        val error = playerState.error ?: return@LaunchedEffect
        snackbar.showSnackbar(error)
        vm.player.dismissError()
    }

    CompositionLocalProvider(LocalPlaylistActions provides playlistActions) {
    Box(Modifier.fillMaxSize()) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                Column {
                    playerState.current?.let { current ->
                        MiniPlayer(playerState, current, vm.player, onOpen = { playerOpen = true })
                    }
                    NavigationBar {
                        Tab.entries.forEach { t ->
                            NavigationBarItem(
                                selected = tab == t,
                                onClick = {
                                    tab = t
                                    settingsOpen = false
                                    vm.closeAllCollections()
                                },
                                icon = { Icon(t.icon, contentDescription = null) },
                                label = { Text(t.label) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                val openCollection = vm.collections.lastOrNull()
                if (settingsOpen) {
                    if (!playerOpen) BackHandler { settingsOpen = false }
                    SettingsScreen(onBack = { settingsOpen = false })
                } else if (openCollection != null && openCollection.ref.sourceId == LOCAL_PLAYLISTS) {
                    if (!playerOpen) BackHandler { vm.closeCollection() }
                    val playlist = playlists.firstOrNull { it.id == openCollection.ref.id }
                    val ref = openCollection.ref.copy(title = playlist?.name ?: openCollection.ref.title, artworkUrl = playlist?.tracks?.firstOrNull()?.artworkUrl)
                    CollectionScreen(
                        state =
                            CollectionUiState(
                                ref = ref,
                                loading = false,
                                page = playlist?.let { CollectionPage(ref, "${it.tracks.size} songs, on this phone", it.tracks, emptyList()) },
                                error = if (playlist == null) "This playlist was deleted." else null,
                            ),
                        vm = vm,
                        likedIds = likedIds,
                        currentId = playerState.current?.id,
                        onDelete = playlist?.let { p -> { vm.deletePlaylist(p.id) } },
                        onRemove = playlist?.let { p -> { track: Track -> vm.removeFromPlaylist(p.id, track) } },
                    )
                } else if (openCollection != null) {
                    if (!playerOpen) BackHandler { vm.closeCollection() }
                    CollectionScreen(
                        state = openCollection,
                        vm = vm,
                        likedIds = likedIds,
                        currentId = playerState.current?.id,
                    )
                } else when (tab) {
                    Tab.Home -> HomeScreen(vm = vm, onSearch = { tab = Tab.Search }, onSettings = { settingsOpen = true })
                    Tab.Search ->
                        SearchScreen(
                            vm = vm,
                            likedIds = likedIds,
                            currentId = playerState.current?.id,
                        )
                    Tab.Library ->
                        LibraryScreen(
                            playlists = playlists,
                            liked = liked,
                            currentId = playerState.current?.id,
                            onOpenPlaylist = vm::openPlaylist,
                            onCreatePlaylist = { vm.createPlaylist(it) },
                            onPlayLiked = vm::playLiked,
                            onToggleLike = vm::toggleLike,
                            player = vm.player,
                        )
                }
            }
        }

        val current = playerState.current
        if (playerOpen && current != null) {
            BackHandler { playerOpen = false }
            FullPlayer(
                state = playerState,
                current = current,
                liked = current.id in likedIds,
                player = vm.player,
                onToggleLike = { vm.toggleLike(current) },
                onClose = { playerOpen = false },
            )
        }
    }
    }
}

@Composable
private fun AskForNotifications() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
}

@Composable
private fun SearchScreen(vm: MainViewModel, likedIds: Set<String>, currentId: String?) {
    val state = vm.search
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = vm.query,
            onValueChange = { vm.query = it },
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            placeholder = { Text("Songs, artists, albums") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (vm.query.isNotEmpty()) {
                    IconButton(onClick = { vm.query = "" }) { Icon(Icons.Default.Clear, contentDescription = "Clear") }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { vm.search() }),
            shape = RoundedCornerShape(28.dp),
        )
        when {
            state.loading -> Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { CircularProgressIndicator() }
            state.error != null -> Message(state.error)
            state.searched && state.results.isEmpty() -> Message("No songs found.")
            !state.searched -> Message("Search YouTube Music to start listening.")
            else ->
                LazyColumn(Modifier.fillMaxSize()) {
                    itemsIndexed(state.results, key = { i, t -> "$i/${t.id}" }) { _, track ->
                        TrackRow(
                            track = track,
                            playing = track.id == currentId,
                            liked = track.id in likedIds,
                            onClick = { vm.playWithRadio(track) },
                            onToggleLike = { vm.toggleLike(track) },
                            player = vm.player,
                        )
                    }
                }
        }
    }
}

@Composable
internal fun Message(text: String) {
    Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
internal fun Cover(url: String?, size: Int, modifier: Modifier = Modifier) {
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier =
            modifier
                .size(size.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
    )
}

@Composable
internal fun TrackRow(
    track: Track,
    playing: Boolean,
    liked: Boolean,
    onClick: () -> Unit,
    onToggleLike: () -> Unit,
    player: PlayerConnection,
    onRemove: (() -> Unit)? = null,
) {
    var menu by remember { mutableStateOf(false) }
    var addingToPlaylist by remember { mutableStateOf(false) }
    val playlistActions = LocalPlaylistActions.current
    if (addingToPlaylist && playlistActions != null) {
        AddToPlaylistDialog(track, playlistActions, onDismiss = { addingToPlaylist = false })
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(track.artworkUrl, 52)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                track.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (playing) FontWeight.Bold else FontWeight.Normal,
                color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                listOfNotNull(track.artist, track.durationMs?.let(::formatDuration)).joinToString(" · "),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        IconButton(onClick = onToggleLike) {
            Icon(
                if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                contentDescription = if (liked) "Unlike" else "Like",
                tint = if (liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "More") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Play next") }, onClick = {
                    player.playNext(track)
                    menu = false
                })
                DropdownMenuItem(text = { Text("Add to queue") }, onClick = {
                    player.addToQueue(track)
                    menu = false
                })
                if (playlistActions != null) {
                    DropdownMenuItem(text = { Text("Add to playlist") }, onClick = {
                        addingToPlaylist = true
                        menu = false
                    })
                }
                if (onRemove != null) {
                    DropdownMenuItem(text = { Text("Remove from playlist") }, onClick = {
                        onRemove()
                        menu = false
                    })
                }
            }
        }
    }
}

@Composable
private fun PlayPauseIcon(state: PlayerUiState) =
    Icon(
        if (state.isPlaying) PlayerIcons.Pause else Icons.Default.PlayArrow,
        contentDescription = if (state.isPlaying) "Pause" else "Play",
    )

@Composable
private fun MiniPlayer(state: PlayerUiState, current: Track, player: PlayerConnection, onOpen: () -> Unit) {
    val duration = state.durationMs ?: current.durationMs
    Surface(tonalElevation = 3.dp) {
        Column {
            if (state.isLoading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(
                    progress = { if (duration != null && duration > 0) (state.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover(current.artworkUrl, 44)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(current.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                    Text(current.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = player::togglePlay) { PlayPauseIcon(state) }
                IconButton(onClick = player::next) { Icon(PlayerIcons.SkipNext, contentDescription = "Next") }
            }
        }
    }
}

@Composable
private fun FullPlayer(
    state: PlayerUiState,
    current: Track,
    liked: Boolean,
    player: PlayerConnection,
    onToggleLike: () -> Unit,
    onClose: () -> Unit,
) {
    val duration = state.durationMs ?: current.durationMs ?: 0L
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    var showQueue by rememberSaveable { mutableStateOf(false) }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Close player") }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { showQueue = !showQueue }) { Text(if (showQueue) "Now playing" else "Up next") }
            }
            if (showQueue) {
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    itemsIndexed(state.queue) { index, track ->
                        Row(
                            Modifier.fillMaxWidth().clickable { player.skipTo(index) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Cover(track.artworkUrl, 44)
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(
                                    track.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = if (index == state.currentIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = if (index == state.currentIndex) FontWeight.Bold else FontWeight.Normal,
                                )
                                Text(track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        HorizontalDivider()
                    }
                }
            } else {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    AsyncImage(
                        model = Artwork.large(current.artworkUrl),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(current.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(current.artist, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = onToggleLike) {
                    Icon(
                        if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = if (liked) "Unlike" else "Like",
                        tint = if (liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Slider(
                value = if (dragging) dragValue else if (duration > 0) (state.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                onValueChange = {
                    dragging = true
                    dragValue = it
                },
                onValueChangeFinished = {
                    if (duration > 0) player.seekTo((dragValue * duration).toLong())
                    dragging = false
                },
                enabled = duration > 0,
            )
            Row(Modifier.fillMaxWidth()) {
                Text(formatDuration(if (dragging) (dragValue * duration).toLong() else state.positionMs), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.weight(1f))
                Text(formatDuration(duration.takeIf { it > 0 }), style = MaterialTheme.typography.bodySmall)
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 24.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = player::previous, modifier = Modifier.size(56.dp)) {
                    Icon(PlayerIcons.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(36.dp))
                }
                FilledIconButton(onClick = player::togglePlay, modifier = Modifier.size(72.dp)) {
                    if (state.isLoading) {
                        CircularProgressIndicator(Modifier.size(32.dp), color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Icon(
                            if (state.isPlaying) PlayerIcons.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (state.isPlaying) "Pause" else "Play",
                            modifier = Modifier.size(40.dp),
                        )
                    }
                }
                IconButton(onClick = player::next, modifier = Modifier.size(56.dp)) {
                    Icon(PlayerIcons.SkipNext, contentDescription = "Next", modifier = Modifier.size(36.dp))
                }
            }
            Spacer(Modifier.width(0.dp))
        }
    }
}
