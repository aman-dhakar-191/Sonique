package io.github.amandhakar.sonique.ui

import android.view.View
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.amandhakar.sonique.clips.PhoneSong
import io.github.amandhakar.sonique.source.CollectionPage
import io.github.amandhakar.sonique.source.LOCAL_PLAYLISTS
import io.github.amandhakar.sonique.ui.theme.Motion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collectLatest

private enum class Tab(val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    Home("Home", Symbols.Home, Symbols.HomeFilled),
    Search("Search", Symbols.Search, Symbols.SearchFilled),
    Library("Library", Symbols.LibraryMusic, Symbols.LibraryMusicFilled),
}

/** What fills the area above the player bar. [key] also keeps each screen's scroll position apart. */
private sealed class Screen(val key: String, val depth: Int) {
    data class Root(val tab: Tab) : Screen("tab:${tab.name}", 0)

    data class Open(val index: Int, val state: CollectionUiState) :
        Screen("open:$index:${state.ref.sourceId}:${state.ref.id}", index + 1)

    data object Settings : Screen("settings", 100)
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun SoniqueApp(openPlayerRequested: Boolean, onPlayerOpened: () -> Unit, vm: MainViewModel = viewModel()) {
    val clipVm: ClipViewModel = viewModel()
    val clipsOpen = clipVm.step != null
    val playerState by vm.player.state.collectAsState()
    val liked by vm.liked.collectAsState()
    val likedIds = remember(liked) { liked.mapTo(HashSet()) { it.id } }
    val playlists by vm.playlists.collectAsState()
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var songMenu by remember { mutableStateOf<SongMenu?>(null) }
    var backProgress by remember { mutableFloatStateOf(0f) }
    var backKey by remember { mutableStateOf("") }
    val snackbar = remember { SnackbarHostState() }
    val screens = rememberSaveableStateHolder()
    val focus = LocalFocusManager.current
    val view: View = LocalView.current

    val current = playerState.current
    val playerShown = playerOpen && current != null

    LaunchedEffect(openPlayerRequested, current != null) {
        if (openPlayerRequested && current != null) {
            playerOpen = true
            onPlayerOpened()
        }
    }
    LaunchedEffect(Unit) {
        // The newest message replaces the one showing.
        vm.notices.collectLatest { notice ->
            if (notice.failed) view.rejectHaptic()
            val result =
                snackbar.showSnackbar(
                    message = notice.text,
                    actionLabel = notice.actionLabel,
                    duration = if (notice.failed) SnackbarDuration.Long else SnackbarDuration.Short,
                )
            if (result == SnackbarResult.ActionPerformed) notice.action()
        }
    }

    LaunchedEffect(Unit) {
        clipVm.messages.collect { vm.say(it.text, it.failed) }
    }

    val top: Screen =
        when {
            settingsOpen -> Screen.Settings
            vm.collections.isNotEmpty() -> Screen.Open(vm.collections.lastIndex, vm.collections.last())
            else -> Screen.Root(tab)
        }
    // A closed screen forgets where it was scrolled, so opening it again starts at the top.
    var lastTop by remember { mutableStateOf(top.key to top.depth) }
    LaunchedEffect(top.key) {
        val (key, depth) = lastTop
        if (depth > top.depth && key != top.key) screens.removeState(key)
        if (backKey == top.key) backProgress = 0f
        lastTop = top.key to top.depth
        focus.clearFocus()
    }

    fun goBack() {
        when {
            settingsOpen -> settingsOpen = false
            vm.collections.isNotEmpty() -> vm.closeCollection()
            else -> tab = Tab.Home
        }
    }

    // Back from Search or Library goes to Home first.
    BackHandler(enabled = !playerShown && !clipsOpen && top is Screen.Root && tab != Tab.Home) { tab = Tab.Home }
    PredictiveBackHandler(enabled = !playerShown && !clipsOpen && top !is Screen.Root) { progress ->
        val key = top.key
        try {
            progress.collect {
                backKey = key
                backProgress = it.progress
            }
            goBack()
        } catch (e: CancellationException) {
            backProgress = 0f
            throw e
        }
    }

    fun select(t: Tab) {
        tab = t
        settingsOpen = false
        vm.closeAllCollections()
    }

    CompositionLocalProvider(LocalSongMenu provides { menu: SongMenu -> songMenu = menu }) {
        SharedTransitionLayout(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            val transition = this
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val wide = maxWidth >= 600.dp
                var bottomBar by remember { mutableStateOf(0.dp) }
                val density = LocalDensity.current

                // While Now Playing covers the app, TalkBack must not reach what is behind it.
                Row(Modifier.fillMaxSize().then(if (playerShown || clipsOpen) Modifier.clearAndSetSemantics {} else Modifier)) {
                    if (wide) {
                        NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                            Tab.entries.forEach { t ->
                                NavigationRailItem(
                                    selected = tab == t,
                                    onClick = { select(t) },
                                    icon = { Icon(if (tab == t) t.selectedIcon else t.icon, contentDescription = null) },
                                    label = { Text(t.label) },
                                )
                            }
                        }
                    }
                    Scaffold(
                        modifier = Modifier.weight(1f),
                        containerColor = MaterialTheme.colorScheme.background,
                        // Each screen's top bar handles the status bar itself.
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        bottomBar = {
                            Column(
                                Modifier
                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                    .then(if (wide) Modifier.navigationBarsPadding() else Modifier),
                            ) {
                                if (current != null) {
                                    with(transition) {
                                        MiniPlayer(
                                            state = playerState,
                                            current = current,
                                            coverVisible = !playerShown,
                                            onOpen = { playerOpen = true },
                                            onTogglePlay = { vm.player.togglePlay() },
                                            onNext = { vm.player.next() },
                                        )
                                    }
                                }
                                if (!wide) {
                                    NavigationBar {
                                        Tab.entries.forEach { t ->
                                            NavigationBarItem(
                                                selected = tab == t,
                                                onClick = { select(t) },
                                                icon = { Icon(if (tab == t) t.selectedIcon else t.icon, contentDescription = null) },
                                                label = { Text(t.label) },
                                            )
                                        }
                                    }
                                }
                            }
                        },
                    ) { padding ->
                        bottomBar = padding.calculateBottomPadding()
                        AnimatedContent(
                            targetState = top,
                            modifier =
                                Modifier
                                    .padding(padding)
                                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                                    .fillMaxSize(),
                            transitionSpec = {
                                when {
                                    targetState.depth > initialState.depth -> Motion.open()
                                    targetState.depth < initialState.depth -> Motion.back()
                                    else -> Motion.tabs()
                                }
                            },
                            contentKey = { it.key },
                            label = "screen",
                        ) { screen ->
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        if (screen.key == backKey) {
                                            val scale = 1f - 0.1f * backProgress
                                            scaleX = scale
                                            scaleY = scale
                                        }
                                    }.background(MaterialTheme.colorScheme.background),
                            ) {
                                screens.SaveableStateProvider(screen.key) {
                                    when (screen) {
                                        Screen.Settings ->
                                            SettingsScreen(onBack = { settingsOpen = false })
                                        is Screen.Open -> OpenScreen(screen, vm, playlists, likedIds, current?.id)
                                        is Screen.Root ->
                                            when (screen.tab) {
                                                Tab.Home -> HomeScreen(vm = vm, onSettings = { settingsOpen = true })
                                                Tab.Search -> SearchScreen(vm = vm, likedIds = likedIds, currentId = current?.id)
                                                Tab.Library ->
                                                    LibraryScreen(
                                                        vm = vm,
                                                        clipVm = clipVm,
                                                        playlists = playlists,
                                                        liked = liked,
                                                        currentId = current?.id,
                                                        onFindSongs = { select(Tab.Search) },
                                                    )
                                            }
                                    }
                                }
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = clipsOpen,
                    enter = slideInVertically(Motion.slow()) { it / 3 } + fadeIn(tween(Motion.MEDIUM)),
                    exit = slideOutVertically(tween(Motion.MEDIUM, easing = Motion.Exit)) { it / 3 } + fadeOut(tween(Motion.MEDIUM)),
                ) {
                    ClipFlow(clipVm)
                }

                AnimatedVisibility(
                    visible = playerShown,
                    enter = slideInVertically(Motion.slow()) { it / 3 } + fadeIn(tween(Motion.MEDIUM)),
                    exit = slideOutVertically(tween(Motion.MEDIUM, easing = Motion.Exit)) { it / 3 } + fadeOut(tween(Motion.MEDIUM)),
                ) {
                    // Held on to so the screen can still draw while it leaves.
                    var shown by remember { mutableStateOf(current) }
                    if (current != null) shown = current
                    shown?.let { track ->
                        with(transition) {
                            NowPlaying(
                                state = playerState,
                                current = track,
                                liked = track.id in likedIds,
                                actions =
                                    PlayerActions(
                                        togglePlay = { vm.player.togglePlay() },
                                        next = { vm.player.next() },
                                        previous = { vm.player.previous() },
                                        seekTo = { vm.player.seekTo(it) },
                                        skipTo = { vm.player.skipTo(it) },
                                        toggleLike = vm::toggleLike,
                                        shuffle = vm::shuffleUpcoming,
                                        cycleRepeat = { vm.player.cycleRepeat() },
                                        move = { from, to -> vm.player.moveInQueue(from, to) },
                                        remove = vm::removeFromQueue,
                                    ),
                                visibility = this@AnimatedVisibility,
                                handleBack = playerShown,
                                onClose = { playerOpen = false },
                            )
                        }
                    }
                }

                // Messages sit above everything, the full player included.
                SnackbarHost(
                    snackbar,
                    Modifier
                        .align(Alignment.BottomCenter)
                        .then(
                            if (playerShown || clipsOpen) Modifier.navigationBarsPadding() else Modifier.padding(bottom = with(density) { bottomBar }),
                        ),
                )
            }
        }

        songMenu?.let { menu ->
            val file by produceState<PhoneSong?>(null, menu.track.id) { value = clipVm.fileFor(menu.track) }
            SongSheet(
                menu = menu,
                liked = menu.track.id in likedIds,
                playlists = playlists,
                actions =
                    SongSheetActions(
                        toggleLike = vm::toggleLike,
                        playNext = vm::playNext,
                        addToQueue = vm::addToQueue,
                        addToPlaylist = vm::addToPlaylist,
                        newPlaylist = vm::createPlaylist,
                        removeFromPlaylist = vm::removeFromPlaylist,
                        goToArtist = {
                            playerOpen = false
                            settingsOpen = false
                            vm.openArtist(it)
                        },
                        goToAlbum = {
                            playerOpen = false
                            settingsOpen = false
                            vm.openAlbum(it)
                        },
                        makeClip = {
                            playerOpen = false
                            clipVm.edit(it, fromPicker = false)
                        },
                    ),
                file = file,
                onDismiss = { songMenu = null },
            )
        }
    }
}

@Composable
private fun OpenScreen(
    screen: Screen.Open,
    vm: MainViewModel,
    playlists: List<io.github.amandhakar.sonique.library.Playlist>,
    likedIds: Set<String>,
    currentId: String?,
) {
    val state = screen.state
    if (state.ref.sourceId != LOCAL_PLAYLISTS) {
        CollectionScreen(
            state = state,
            vm = vm,
            likedIds = likedIds,
            currentId = currentId,
            onRetry = { vm.reload(screen.index) },
        )
        return
    }
    val playlist = playlists.firstOrNull { it.id == state.ref.id }
    val ref =
        state.ref.copy(
            title = playlist?.name ?: state.ref.title,
            subtitle = playlist?.let { "${songCount(it.tracks.size)}, on this phone" },
            artworkUrl = playlist?.tracks?.firstOrNull()?.artworkUrl,
        )
    CollectionScreen(
        state =
            CollectionUiState(
                ref = ref,
                loading = false,
                page = playlist?.let { CollectionPage(ref, null, it.tracks, emptyList()) },
                error = if (playlist == null) "This playlist was deleted." else null,
            ),
        vm = vm,
        likedIds = likedIds,
        currentId = currentId,
        playlistId = playlist?.id,
        takenNames = playlists.map { it.name },
    )
}
