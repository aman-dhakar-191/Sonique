package io.github.amandhakar.sonique.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import io.github.amandhakar.sonique.source.CollectionRef
import io.github.amandhakar.sonique.source.Track
import io.github.amandhakar.sonique.source.formatDuration
import io.github.amandhakar.sonique.ui.theme.Motion
import kotlinx.coroutines.delay

/** Opens the sheet of things to do with a song. [playlistId] is set when the song is shown inside that playlist. */
data class SongMenu(val track: Track, val playlistId: String? = null)

internal val LocalSongMenu = staticCompositionLocalOf<(SongMenu) -> Unit> { {} }

internal fun songCount(count: Int) = if (count == 1) "1 song" else "$count songs"

/** A unique, stable key for each song of a list that may hold the same song twice. */
internal fun List<Track>.listKeys(): List<String> {
    val seen = HashMap<String, Int>()
    return map { t ->
        val n = seen.getOrDefault(t.id, 0)
        seen[t.id] = n + 1
        "${t.id}#$n"
    }
}

/** Success. */
internal fun View.confirmHaptic() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) performHapticFeedback(HapticFeedbackConstants.CONFIRM)
}

/** Failure. */
internal fun View.rejectHaptic() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) performHapticFeedback(HapticFeedbackConstants.REJECT)
}

/** Cards and tiles shrink a little while pressed, and a long press can open their menu. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.pressable(onClick: () -> Unit, onLongClick: (() -> Unit)? = null): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, Motion.fast(), label = "press")
    val view = LocalView.current
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }.combinedClickable(
        interactionSource = source,
        indication = LocalIndication.current,
        onClick = onClick,
        onLongClickLabel = if (onLongClick != null) "Song options" else null,
        onLongClick =
            onLongClick?.let { open ->
                {
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    open()
                }
            },
    )
}

@Composable
internal fun Cover(url: String?, size: Dp, modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(12.dp)) {
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier =
            modifier
                .size(size)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    )
}

/** Like and unlike, with a small pop when a song becomes liked. */
@Composable
internal fun LikeButton(liked: Boolean, title: String, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val scale = remember { Animatable(1f) }
    var wasLiked by remember(title) { mutableStateOf(liked) }
    LaunchedEffect(liked) {
        if (liked && !wasLiked) {
            scale.snapTo(0.6f)
            scale.animateTo(1f, Motion.fast())
        }
        wasLiked = liked
    }
    val view = LocalView.current
    IconButton(
        onClick = {
            if (!liked) view.confirmHaptic()
            onToggle()
        },
        modifier = modifier,
    ) {
        Icon(
            if (liked) Symbols.FavoriteFilled else Symbols.Favorite,
            contentDescription = if (liked) "Unlike $title" else "Like $title",
            tint = if (liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier =
                Modifier.graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                },
        )
    }
}

/** One song in a list: one item for TalkBack, one button on the right, long press for the same menu. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TrackRow(
    track: Track,
    playing: Boolean,
    liked: Boolean,
    onClick: () -> Unit,
    onToggleLike: () -> Unit,
    modifier: Modifier = Modifier,
    playlistId: String? = null,
) {
    val openMenu = LocalSongMenu.current
    val view = LocalView.current
    val menu = SongMenu(track, playlistId)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .combinedClickable(
                onClick = onClick,
                onLongClickLabel = "Song options",
                onLongClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    openMenu(menu)
                },
            ).semantics {
                if (playing) stateDescription = "Now playing"
                customActions =
                    listOf(
                        CustomAccessibilityAction(if (liked) "Unlike" else "Like") {
                            onToggleLike()
                            true
                        },
                        CustomAccessibilityAction("Song options") {
                            openMenu(menu)
                            true
                        },
                    )
            }.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(track.artworkUrl, 52.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                track.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium,
                color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                // Playing and liked show as icons too, never by colour alone.
                if (playing) Icon(Symbols.MusicNote, contentDescription = null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                if (liked) Icon(Symbols.FavoriteFilled, contentDescription = "Liked", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                Text(
                    listOfNotNull(track.artist, track.durationMs?.let(::formatDuration)).joinToString(" · "),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(onClick = { openMenu(menu) }) {
            Icon(Symbols.MoreVert, contentDescription = "Options for ${track.title}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** An artist, album or playlist in a list. */
@Composable
internal fun CollectionRow(ref: CollectionRef, onClick: () -> Unit, subtitle: String? = ref.subtitle, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .pressable(onClick)
            .heightIn(min = 68.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(ref.artworkUrl, 52.dp, shape = if (ref.kind == CollectionRef.Kind.ARTIST) CircleShape else RoundedCornerShape(12.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(ref.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            subtitle?.let {
                Text(
                    it,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun SectionHeader(title: String, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 24.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        action()
    }
}

/** Grey rows shaped like songs. Nothing shows for the first 0.3 s, so quick loads don't flash. */
@Composable
internal fun LoadingSkeleton(modifier: Modifier = Modifier, rows: Int = 6) {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(300)
        show = true
    }
    if (!show) return
    val pulse by rememberInfiniteTransition(label = "skeleton")
        .animateFloat(0.45f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulse")
    val color = MaterialTheme.colorScheme.surfaceContainerHigh
    Column(
        modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = pulse }
            .semantics { stateDescription = "Loading" },
    ) {
        repeat(rows) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(color))
                Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.width(200.dp).height(14.dp).clip(CircleShape).background(color))
                    Box(Modifier.width(120.dp).height(12.dp).clip(CircleShape).background(color))
                }
            }
        }
    }
}

/** Nothing to show, or something went wrong: an icon, one line, one button. */
@Composable
internal fun EmptyState(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    button: String? = null,
    onClick: () -> Unit = {},
) {
    Column(
        modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        if (button != null) FilledTonalButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) { Text(button) }
    }
}

/** A slim bar above content that stays on screen: offline, or a refresh that failed. */
@Composable
internal fun Banner(text: String, modifier: Modifier = Modifier, button: String? = null, onClick: () -> Unit = {}) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(start = 12.dp, end = 4.dp)
            .heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Symbols.CloudOff, contentDescription = null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
        if (button != null) TextButton(onClick = onClick) { Text(button) }
    }
}
