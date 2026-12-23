package io.github.amandhakar.sonique.ui

import android.view.HapticFeedbackConstants
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.min
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import coil.compose.AsyncImage
import io.github.amandhakar.sonique.playback.PlayerUiState
import io.github.amandhakar.sonique.source.Artwork
import io.github.amandhakar.sonique.source.Track
import io.github.amandhakar.sonique.source.formatDuration
import io.github.amandhakar.sonique.ui.theme.Motion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val COVER = "cover"

@OptIn(ExperimentalSharedTransitionApi::class)
private val coverBounds = BoundsTransform { _, _ -> Motion.slow() }

/** Play turns into pause and back. */
@Composable
internal fun PlayPauseIcon(playing: Boolean, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = playing,
        transitionSpec = { (scaleIn(tween(200), 0.6f) + fadeIn(tween(200))) togetherWith (scaleOut(tween(200), 0.6f) + fadeOut(tween(100))) },
        label = "play",
    ) { on ->
        Icon(
            if (on) Symbols.PauseFilled else Symbols.PlayArrowFilled,
            contentDescription = if (on) "Pause" else "Play",
            modifier = modifier,
        )
    }
}

/** The bar above the tabs. Its cover grows into the Now Playing screen. */
@OptIn(ExperimentalSharedTransitionApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun SharedTransitionScope.MiniPlayer(
    state: PlayerUiState,
    current: Track,
    coverVisible: Boolean,
    onOpen: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
) {
    val duration = state.durationMs ?: current.durationMs
    val openMenu = LocalSongMenu.current
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column {
            if (state.isLoading) {
                LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
            } else {
                LinearProgressIndicator(
                    progress = { if (duration != null && duration > 0) (state.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                )
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .pressable(onClick = onOpen, onLongClick = { openMenu(SongMenu(current)) })
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover(
                    current.artworkUrl,
                    44.dp,
                    Modifier.sharedElementWithCallerManagedVisibility(rememberSharedContentState(COVER), coverVisible, boundsTransform = coverBounds),
                )
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(current.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                    Text(
                        current.artist,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onTogglePlay) { PlayPauseIcon(state.isPlaying) }
                IconButton(onClick = onNext) { Icon(Symbols.SkipNextFilled, contentDescription = "Next") }
            }
        }
    }
}

/** What the Now Playing screen can do. */
internal class PlayerActions(
    val togglePlay: () -> Unit,
    val next: () -> Unit,
    val previous: () -> Unit,
    val seekTo: (Long) -> Unit,
    val skipTo: (Int) -> Unit,
    val toggleLike: (Track) -> Unit,
    val shuffle: () -> Unit,
    val cycleRepeat: () -> Unit,
    val move: (Int, Int) -> Unit,
    val remove: (Int) -> Unit,
)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun SharedTransitionScope.NowPlaying(
    state: PlayerUiState,
    current: Track,
    liked: Boolean,
    actions: PlayerActions,
    visibility: AnimatedVisibilityScope,
    handleBack: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showQueue by rememberSaveable { mutableStateOf(false) }
    var backProgress by remember { mutableFloatStateOf(0f) }
    val drag = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val dismissAt = with(LocalDensity.current) { 120.dp.toPx() }
    val openMenu = LocalSongMenu.current

    // Back shows where it is going: the player shrinks as you swipe.
    PredictiveBackHandler(enabled = handleBack) { progress ->
        try {
            progress.collect { backProgress = it.progress }
            if (showQueue) {
                showQueue = false
                backProgress = 0f
            } else {
                onClose()
            }
        } catch (e: CancellationException) {
            backProgress = 0f
            throw e
        }
    }

    // Swipe down on the cover or the header closes the player; the close button does the same.
    val swipeDown =
        Modifier.draggable(
            orientation = Orientation.Vertical,
            state = rememberDraggableState { delta -> scope.launch { drag.snapTo((drag.value + delta).coerceAtLeast(0f)) } },
            onDragStopped = { velocity ->
                if (drag.value > dismissAt || velocity > 2000f) {
                    onClose()
                } else {
                    drag.animateTo(0f, Motion.default())
                }
            },
        )

    Surface(
        modifier
            .fillMaxSize()
            .offset { IntOffset(0, drag.value.roundToInt()) }
            .graphicsLayer {
                val scale = 1f - 0.1f * backProgress
                scaleX = scale
                scaleY = scale
                clip = backProgress > 0f
                shape = RoundedCornerShape(28.dp)
            },
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().then(swipeDown).padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) { Icon(Symbols.KeyboardArrowDown, contentDescription = "Close player") }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { showQueue = !showQueue }) { Text(if (showQueue) "Now playing" else "Up next") }
                IconButton(onClick = { openMenu(SongMenu(current)) }) {
                    Icon(Symbols.MoreVert, contentDescription = "Options for ${current.title}")
                }
            }

            val art: @Composable (Modifier) -> Unit = { m ->
                if (showQueue) {
                    Queue(state, actions, m)
                } else {
                    BoxWithConstraints(m.then(swipeDown).padding(horizontal = 24.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                        AsyncImage(
                            model = Artwork.large(current.artworkUrl),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier =
                                Modifier
                                    .sharedElement(rememberSharedContentState(COVER), visibility, boundsTransform = coverBounds)
                                    .size(min(maxWidth, maxHeight))
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        )
                    }
                }
            }
            val controls: @Composable (Modifier) -> Unit = { m ->
                Controls(state, current, liked, actions, m.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp))
            }

            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val height = maxHeight
                if (maxWidth > maxHeight) {
                    // Landscape and tablets on their side: cover on the left, controls on the right.
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        art(Modifier.weight(1f).height(height))
                        controls(Modifier.weight(1f))
                    }
                } else {
                    // The cover takes what the controls leave; with very large text the controls scroll.
                    Column(Modifier.fillMaxSize()) {
                        art(Modifier.weight(1f).fillMaxWidth())
                        controls(Modifier.fillMaxWidth().heightIn(max = height * 0.65f))
                    }
                }
            }
        }
    }
}

@Composable
private fun Controls(
    state: PlayerUiState,
    current: Track,
    liked: Boolean,
    actions: PlayerActions,
    modifier: Modifier,
) {
    val duration = state.durationMs ?: current.durationMs ?: 0L
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val position = if (dragging) (dragValue * duration).toLong() else state.positionMs

    Column(modifier) {
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(current.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    current.artist,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            LikeButton(liked, current.title, onToggle = { actions.toggleLike(current) })
        }
        Slider(
            value = if (dragging) dragValue else if (duration > 0) (state.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f,
            onValueChange = {
                dragging = true
                dragValue = it
            },
            onValueChangeFinished = {
                if (duration > 0) actions.seekTo((dragValue * duration).toLong())
                dragging = false
            },
            enabled = duration > 0,
            modifier =
                Modifier.semantics {
                    contentDescription = "Position in song"
                    stateDescription = "${formatDuration(position)} of ${formatDuration(duration.takeIf { it > 0 })}"
                },
        )
        Row(Modifier.fillMaxWidth()) {
            Text(formatDuration(position), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.weight(1f))
            Text(formatDuration(duration.takeIf { it > 0 }), style = MaterialTheme.typography.bodySmall)
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = actions.shuffle, enabled = state.queue.size - state.currentIndex > 2) {
                Icon(Symbols.Shuffle, contentDescription = "Shuffle what's next")
            }
            IconButton(onClick = actions.previous, modifier = Modifier.size(56.dp)) {
                Icon(Symbols.SkipPreviousFilled, contentDescription = "Previous", modifier = Modifier.size(36.dp))
            }
            FilledIconButton(onClick = actions.togglePlay, modifier = Modifier.size(72.dp)) {
                if (state.isLoading) {
                    CircularProgressIndicator(Modifier.size(32.dp), color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    PlayPauseIcon(state.isPlaying, Modifier.size(40.dp))
                }
            }
            IconButton(onClick = actions.next, modifier = Modifier.size(56.dp)) {
                Icon(Symbols.SkipNextFilled, contentDescription = "Next", modifier = Modifier.size(36.dp))
            }
            RepeatButton(state.repeatMode, actions.cycleRepeat)
        }
    }
}

@Composable
private fun RepeatButton(mode: Int, onClick: () -> Unit) {
    val (icon: ImageVector, label: String) =
        when (mode) {
            Player.REPEAT_MODE_ONE -> Symbols.RepeatOne to "Repeating this song"
            Player.REPEAT_MODE_ALL -> Symbols.Repeat to "Repeating the queue"
            else -> Symbols.Repeat to "Repeat is off"
        }
    val on = mode != Player.REPEAT_MODE_OFF
    IconButton(onClick = onClick, modifier = Modifier.semantics { stateDescription = label }) {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (on) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = "Repeat")
        }
    }
}

/** Up next: opens at the song playing. Drag the handle to reorder, swipe a row away, or use the handle's menu. */
@Composable
private fun Queue(state: PlayerUiState, actions: PlayerActions, modifier: Modifier) {
    val items = remember(state.queue) { mutableStateListOf<Track>().apply { addAll(state.queue) } }
    val keys = items.listKeys()
    val list = rememberLazyListState(initialFirstVisibleItemIndex = state.currentIndex.coerceAtLeast(0))
    var dragKey by remember { mutableStateOf<String?>(null) }
    var dragFrom by remember { mutableStateOf(-1) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var rowHeight by remember { mutableFloatStateOf(1f) }
    val view = LocalView.current
    // While a song is being dragged the playing song may shift with it, so look it up in the list on screen.
    val playingId = state.queue.getOrNull(state.currentIndex)?.id
    val playingIndex = if (dragKey == null) state.currentIndex else items.indexOfFirst { it.id == playingId }

    LazyColumn(modifier, state = list) {
        itemsIndexed(items, key = { i, _ -> keys[i] }) { index, track ->
            val key = keys[index]
            val dragged = key == dragKey
            QueueRow(
                track = track,
                playing = index == playingIndex,
                canMoveUp = index > 0,
                canMoveDown = index < items.lastIndex,
                onClick = { actions.skipTo(index) },
                onRemove = { actions.remove(index) },
                onMove = { by -> actions.move(index, index + by) },
                onDragStart = {
                    dragKey = key
                    dragFrom = index
                    dragOffset = 0f
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                },
                onDrag = { delta ->
                    dragOffset += delta
                    var at = items.listKeys().indexOf(dragKey)
                    while (at >= 0 && dragOffset > rowHeight / 2 && at < items.lastIndex) {
                        items.add(at + 1, items.removeAt(at))
                        at++
                        dragOffset -= rowHeight
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                    while (at > 0 && dragOffset < -rowHeight / 2) {
                        items.add(at - 1, items.removeAt(at))
                        at--
                        dragOffset += rowHeight
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                },
                onDragEnd = {
                    val to = items.listKeys().indexOf(dragKey)
                    if (to >= 0 && to != dragFrom) actions.move(dragFrom, to)
                    dragKey = null
                    dragOffset = 0f
                },
                modifier =
                    Modifier
                        .onSizeChanged { rowHeight = it.height.toFloat().coerceAtLeast(1f) }
                        .graphicsLayer { translationY = if (dragged) dragOffset else 0f }
                        .then(if (dragged) Modifier else Modifier.animateItem()),
            )
        }
    }
}

@Composable
private fun QueueRow(
    track: Track,
    playing: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    onMove: (Int) -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menu by remember { mutableStateOf(false) }
    var swipe by remember { mutableFloatStateOf(0f) }
    var width by remember { mutableFloatStateOf(1f) }
    var armed by remember { mutableStateOf(false) }
    val view = LocalView.current
    val dragStart by rememberUpdatedState(onDragStart)
    val dragBy by rememberUpdatedState(onDrag)
    val dragEnd by rememberUpdatedState(onDragEnd)

    Box(modifier.fillMaxWidth().onSizeChanged { width = it.width.toFloat() }) {
        if (swipe < 0f) {
            Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.error), contentAlignment = Alignment.CenterEnd) {
                Row(Modifier.padding(end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Symbols.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.onError)
                    Text(" Remove", color = MaterialTheme.colorScheme.onError, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        Row(
            Modifier
                .offset { IntOffset(swipe.roundToInt(), 0) }
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .draggable(
                    orientation = Orientation.Horizontal,
                    // The playing song stays: swiping it away would skip it.
                    enabled = !playing,
                    state =
                        rememberDraggableState { delta ->
                            swipe = (swipe + delta).coerceAtMost(0f)
                            val past = swipe < -width * 0.35f
                            if (past && !armed) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            armed = past
                        },
                    onDragStopped = {
                        if (armed) onRemove()
                        armed = false
                        swipe = 0f
                    },
                ).clickable(onClick = onClick)
                .semantics {
                    if (playing) stateDescription = "Now playing"
                    customActions =
                        if (playing) {
                            emptyList()
                        } else {
                            listOf(
                                CustomAccessibilityAction("Remove from queue") {
                                    onRemove()
                                    true
                                },
                            )
                        }
                }.heightIn(min = 60.dp)
                .padding(start = 24.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(track.artworkUrl, 44.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(
                    track.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    if (playing) "Now playing · ${track.artist}" else track.artist,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton(
                    onClick = { menu = true },
                    modifier =
                        Modifier.pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragStart = { dragStart() },
                                onDragEnd = { dragEnd() },
                                onDragCancel = { dragEnd() },
                            ) { change, amount ->
                                change.consume()
                                dragBy(amount)
                            }
                        },
                ) {
                    Icon(Symbols.DragHandle, contentDescription = "Move or remove ${track.title}")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (canMoveUp) {
                        DropdownMenuItem(text = { Text("Move up") }, onClick = {
                            menu = false
                            onMove(-1)
                        })
                    }
                    if (canMoveDown) {
                        DropdownMenuItem(text = { Text("Move down") }, onClick = {
                            menu = false
                            onMove(1)
                        })
                    }
                    if (!playing) {
                        DropdownMenuItem(text = { Text("Remove from queue") }, onClick = {
                            menu = false
                            onRemove()
                        })
                    }
                }
            }
        }
    }
}
