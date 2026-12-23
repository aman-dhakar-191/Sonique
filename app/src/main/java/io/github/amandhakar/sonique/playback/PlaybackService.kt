package io.github.amandhakar.sonique.playback

import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import coil.imageLoader
import coil.request.ImageRequest
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.amandhakar.sonique.PlaybackFailure
import io.github.amandhakar.sonique.R
import io.github.amandhakar.sonique.SoniqueApplication
import io.github.amandhakar.sonique.source.Artwork
import io.github.amandhakar.sonique.ui.MainActivity
import io.github.amandhakar.sonique.widget.NowPlayingWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Plays in the background, with the media notification and lock-screen controls Media3 provides. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private val scope = MainScope()

    // One write at a time, in order, so an older queue never overwrites a newer one.
    @kotlin.OptIn(ExperimentalCoroutinesApi::class)
    private val writes = Dispatchers.IO.limitedParallelism(1)
    private var saveJob: Job? = null
    private var widgetJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        val graph = (application as SoniqueApplication).graph
        val player =
            ExoPlayer.Builder(this)
                .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(graph.dataSourceFactory))
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                    true,
                ).setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .build()
        // Put back the queue from last time, paused. Nothing is fetched until it is played.
        graph.queue.load()?.let { saved ->
            player.setMediaItems(saved.tracks.map { it.toMediaItem().withPlaybackUri() }, saved.index, saved.positionMs)
            player.repeatMode = saved.repeatMode
        }
        val broken =
            SkipBrokenSongs(player, online = { graph.network.online.value }) { item, noConnection ->
                graph.playbackFailures.tryEmit(
                    PlaybackFailure(item.mediaId, item.mediaMetadata.title?.toString().orEmpty(), noConnection),
                )
            }
        player.addListener(broken)
        // When the connection comes back, carry on with the song that was waiting for it.
        scope.launch { graph.network.online.collect { if (it) broken.onConnectionBack() } }
        player.addListener(Remember(player))

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().also { it.setSmallIcon(R.drawable.ic_stat_sonique) },
        )

        val openPlayer =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(MainActivity.EXTRA_OPEN_PLAYER, true),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        session =
            MediaSession.Builder(this, player)
                .setSessionActivity(openPlayer)
                .setCallback(Callback(graph.queue))
                .build()
        updateWidget(player)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        session?.run {
            (application as SoniqueApplication).graph.queue.save(snapshot(player))
            NowPlayingWidget.update(this@PlaybackService, player.currentMediaItem?.toTrack(), isPlaying = false, cover = null)
            player.release()
            release()
        }
        session = null
        scope.cancel()
        super.onDestroy()
    }

    private fun snapshot(player: Player): SavedQueue? {
        if (player.mediaItemCount == 0) return null
        return SavedQueue(
            tracks = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).toTrack() },
            index = player.currentMediaItemIndex,
            positionMs = player.currentPosition.coerceAtLeast(0),
            repeatMode = player.repeatMode,
        )
    }

    private fun save(player: Player) {
        val store = (application as SoniqueApplication).graph.queue
        val queue = snapshot(player)
        scope.launch(writes) { store.save(queue) }
    }

    private fun updateWidget(player: Player) {
        val track = player.currentMediaItem?.toTrack()
        val playing = player.isPlaying
        widgetJob?.cancel()
        widgetJob =
            scope.launch {
                NowPlayingWidget.update(this@PlaybackService, track, playing, cover = null)
                val cover = track?.artworkUrl?.let { loadCover(it) } ?: return@launch
                NowPlayingWidget.update(this@PlaybackService, track, playing, cover)
            }
    }

    private suspend fun loadCover(url: String): Bitmap? {
        val request = ImageRequest.Builder(this).data(Artwork.large(url, 224)).size(224).allowHardware(false).build()
        return (imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap
    }

    /** Saves the queue as it changes (and every few seconds while playing) and keeps the widget current. */
    private inner class Remember(private val player: Player) : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED,
                    Player.EVENT_POSITION_DISCONTINUITY,
                )
            ) {
                save(player)
            }
            if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_TIMELINE_CHANGED)) {
                updateWidget(player)
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            saveJob?.cancel()
            if (isPlaying) {
                saveJob =
                    scope.launch {
                        while (isActive) {
                            delay(SAVE_EVERY_MS)
                            save(this@Remember.player)
                        }
                    }
            }
        }
    }

    private class Callback(private val queue: QueueStore) : MediaSession.Callback {
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(mediaItems.map { it.withPlaybackUri() }.toMutableList())

        /** Play pressed on earbuds or the system's media card while there is no queue yet. */
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val saved = queue.load() ?: return Futures.immediateFailedFuture(UnsupportedOperationException())
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(
                    saved.tracks.map { it.toMediaItem().withPlaybackUri() },
                    saved.index,
                    saved.positionMs,
                ),
            )
        }
    }

    /**
     * When one song can't be played, say so, and move on to the next instead of stopping the queue. Without a
     * connection, stay on the song: skipping would only run through the queue.
     */
    private class SkipBrokenSongs(
        private val player: ExoPlayer,
        private val online: () -> Boolean,
        private val onFailed: (MediaItem, noConnection: Boolean) -> Unit,
    ) : Player.Listener {
        private var skipsInARow = 0

        /** The song waiting for the connection, and when it started waiting. */
        private var waitingFor: String? = null
        private var waitingSince = 0L

        override fun onPlayerError(error: PlaybackException) {
            val item = player.currentMediaItem ?: return
            val noConnection = !online() || SkipPolicy.isConnectionError(error)
            onFailed(item, noConnection)
            if (noConnection) {
                waitingFor = item.mediaId
                waitingSince = SystemClock.elapsedRealtime()
                return
            }
            if (!SkipPolicy.shouldSkip(noConnection, skipsInARow, player.hasNextMediaItem())) return
            skipsInARow++
            player.seekToNextMediaItem()
            player.prepare()
            player.play()
        }

        fun onConnectionBack() {
            val id = waitingFor ?: return
            waitingFor = null
            // Only if nothing else happened since, and not so late that music starting would be a surprise.
            if (player.currentMediaItem?.mediaId == id &&
                player.playbackState == Player.STATE_IDLE &&
                player.playWhenReady &&
                SystemClock.elapsedRealtime() - waitingSince < RESUME_WITHIN_MS
            ) {
                player.prepare()
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                skipsInARow = 0
                waitingFor = null
            }
        }

        private companion object {
            const val RESUME_WITHIN_MS = 5 * 60_000L
        }
    }

    private companion object {
        const val SAVE_EVERY_MS = 10_000L
    }
}
