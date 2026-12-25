package io.github.amandhakar.sonique.clips

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Plays a part of a file in the clip screens, with the fades as they will sound. It takes audio focus, so music
 * playing in Sonique or elsewhere pauses. Use it from the main thread.
 */
@OptIn(UnstableApi::class)
class PreviewPlayer(private val context: Context, private val scope: CoroutineScope, private val onFailed: () -> Unit) {
    private var player: ExoPlayer? = null
    private var ticker: Job? = null
    private val _position = MutableStateFlow<Long?>(null)

    /** Where playback is, in the file's own time; null when nothing is playing. */
    val position: StateFlow<Long?> = _position.asStateFlow()

    /** [endMs] null plays to the end of the file. */
    fun play(uri: Uri, startMs: Long = 0, endMs: Long? = null, fadeInMs: Long = 0, fadeOutMs: Long = 0) {
        stop()
        // Exact seeking, so a preview starts where the saved clip will.
        val extractors = DefaultExtractorsFactory().setMp3ExtractorFlags(Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING)
        val exo =
            ExoPlayer.Builder(context)
                .setMediaSourceFactory(DefaultMediaSourceFactory(context, extractors))
                .setAudioAttributes(
                    AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                    true,
                ).setHandleAudioBecomingNoisy(true)
                .build()
        player = exo
        val clipping = MediaItem.ClippingConfiguration.Builder().setStartPositionMs(startMs)
        if (endMs != null) clipping.setEndPositionMs(endMs)
        exo.setMediaItem(MediaItem.Builder().setUri(uri).setClippingConfiguration(clipping.build()).build())
        exo.addListener(
            object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) stop()
                }

                // A call or another app took over.
                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    if (!playWhenReady) stop()
                }

                override fun onPlayerError(error: PlaybackException) {
                    stop()
                    onFailed()
                }
            },
        )
        exo.volume = if (fadeInMs > 0) 0f else 1f
        exo.prepare()
        exo.play()
        _position.value = startMs
        ticker =
            scope.launch {
                while (isActive) {
                    val at = exo.currentPosition
                    if (endMs != null) exo.volume = ClipMath.fadeGain(at, endMs - startMs, fadeInMs, fadeOutMs)
                    _position.value = startMs + at
                    delay(30)
                }
            }
    }

    fun stop() {
        ticker?.cancel()
        ticker = null
        player?.release()
        player = null
        _position.value = null
    }
}
