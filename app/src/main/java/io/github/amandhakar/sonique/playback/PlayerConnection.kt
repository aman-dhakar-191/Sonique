package io.github.amandhakar.sonique.playback

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import io.github.amandhakar.sonique.source.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class PlayerUiState(
    val current: Track? = null,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long? = null,
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val error: String? = null,
)

/** The UI's handle on [PlaybackService], through a Media3 MediaController. Use from the main thread. */
class PlayerConnection(private val context: Context) {
    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private var controller: MediaController? = null
    private var pending: ((MediaController) -> Unit)? = null
    private var ticker: Job? = null
    private val connected = MutableStateFlow(false)

    private val listener =
        object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = refresh()

            override fun onPlayerError(error: PlaybackException) {
                _state.update { it.copy(error = error.cause?.message ?: error.message ?: "Couldn't play this song") }
            }
        }

    fun connect(scope: CoroutineScope) {
        if (controller != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener(
            {
                val built = runCatching { future.get() }.getOrNull() ?: return@addListener
                controller = built
                built.addListener(listener)
                // Read the player's state before saying we're connected, so a caller that was waiting for the
                // connection never sees the empty starting state while music is already playing.
                refresh()
                connected.value = true
                pending?.invoke(built)
                pending = null
            },
            ContextCompat.getMainExecutor(context),
        )
        ticker =
            scope.launch {
                while (isActive) {
                    delay(500)
                    controller?.let { c -> _state.update { it.copy(positionMs = c.currentPosition.coerceAtLeast(0)) } }
                }
            }
    }

    fun release() {
        ticker?.cancel()
        controller?.release()
        controller = null
        connected.value = false
    }

    /** Waits until the player service is connected. False if it didn't connect within [timeoutMs]. */
    suspend fun awaitConnected(timeoutMs: Long = 5_000): Boolean =
        withTimeoutOrNull(timeoutMs) { connected.first { it } } ?: false

    private fun withController(action: (MediaController) -> Unit) {
        controller?.let(action) ?: run { pending = action }
    }

    fun play(tracks: List<Track>, startIndex: Int) =
        withController {
            dismissError()
            it.setMediaItems(tracks.map(Track::toMediaItem), startIndex, 0L)
            it.prepare()
            it.play()
        }

    /** Adds [tracks] after the current song, as long as [whilePlayingId] is still the current one. */
    fun appendIfCurrent(whilePlayingId: String, tracks: List<Track>) =
        withController { c ->
            if (c.currentMediaItem?.mediaId == whilePlayingId && tracks.isNotEmpty()) {
                c.addMediaItems(tracks.map(Track::toMediaItem))
            }
        }

    fun playNext(track: Track) =
        withController { c ->
            if (c.mediaItemCount == 0) {
                play(listOf(track), 0)
            } else {
                c.addMediaItem(c.currentMediaItemIndex + 1, track.toMediaItem())
            }
        }

    fun addToQueue(track: Track) =
        withController { c ->
            if (c.mediaItemCount == 0) play(listOf(track), 0) else c.addMediaItem(track.toMediaItem())
        }

    /** Takes out one queued copy of [mediaId], the one at [index] if it is still there, to undo an add. */
    fun removeQueued(mediaId: String, index: Int) =
        withController { c ->
            val at =
                if (index in 0 until c.mediaItemCount && c.getMediaItemAt(index).mediaId == mediaId) {
                    index
                } else {
                    (c.mediaItemCount - 1 downTo 0).firstOrNull { c.getMediaItemAt(it).mediaId == mediaId } ?: return@withController
                }
            c.removeMediaItem(at)
        }

    fun insertInQueue(index: Int, track: Track) =
        withController { c -> c.addMediaItem(index.coerceIn(0, c.mediaItemCount), track.toMediaItem()) }

    fun moveInQueue(from: Int, to: Int) =
        withController { c ->
            if (from in 0 until c.mediaItemCount && to in 0 until c.mediaItemCount && from != to) c.moveMediaItem(from, to)
        }

    /** Replaces everything after the current song, which keeps playing. */
    fun setUpcoming(tracks: List<Track>) =
        withController { c ->
            val from = c.currentMediaItemIndex + 1
            if (from <= c.mediaItemCount) c.replaceMediaItems(from, c.mediaItemCount, tracks.map(Track::toMediaItem))
        }

    fun cycleRepeat() =
        withController { c ->
            c.repeatMode =
                when (c.repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
        }

    /** Goes back to a song that failed and tries it again. */
    fun retry(mediaId: String) =
        withController { c ->
            dismissError()
            val index = (0 until c.mediaItemCount).firstOrNull { c.getMediaItemAt(it).mediaId == mediaId }
            if (index != null) c.seekTo(index, 0L)
            c.prepare()
            c.play()
        }

    fun togglePlay() =
        withController {
            if (it.isPlaying) {
                it.pause()
            } else {
                if (it.playbackState == Player.STATE_IDLE) it.prepare()
                it.play()
            }
        }

    fun pause() = withController { it.pause() }

    fun resume() =
        withController {
            dismissError()
            if (it.playbackState == Player.STATE_IDLE) it.prepare()
            it.play()
        }

    fun next() =
        withController {
            dismissError()
            if (it.playbackState == Player.STATE_IDLE) it.prepare()
            it.seekToNextMediaItem()
            it.play()
        }

    fun previous() =
        withController {
            dismissError()
            if (it.playbackState == Player.STATE_IDLE) it.prepare()
            it.seekToPrevious()
            it.play()
        }

    fun seekTo(positionMs: Long) = withController { it.seekTo(positionMs) }

    fun skipTo(index: Int) =
        withController {
            it.seekTo(index, 0L)
            it.play()
        }

    /** The player's state read fresh from the service now, not the last copy kept in [state]. */
    suspend fun snapshot(): PlayerUiState =
        withContext(Dispatchers.Main.immediate) {
            refresh()
            _state.value
        }

    fun dismissError() = _state.update { it.copy(error = null) }

    private fun refresh() {
        val c = controller ?: return
        val queue = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).toTrackSafe() }
        _state.update {
            it.copy(
                current = c.currentMediaItem?.toTrackSafe(),
                isPlaying = c.isPlaying,
                isLoading = c.playbackState == Player.STATE_BUFFERING,
                positionMs = c.currentPosition.coerceAtLeast(0),
                durationMs = c.duration.takeIf { d -> d > 0 },
                queue = queue,
                currentIndex = c.currentMediaItemIndex,
                repeatMode = c.repeatMode,
            )
        }
    }

    private fun MediaItem.toTrackSafe(): Track = toTrack()
}
